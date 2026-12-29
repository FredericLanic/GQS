/*
  Copyright (C) 2026  Frédéric Lanic

  This program is free software: you can redistribute it and/or modify
  it under the terms of the GNU Affero General Public License as published
  by the Free Software Foundation, either version 3 of the License, or
  any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
  GNU Affero General Public License for more details.

  You should have received a copy of the GNU Affero General Public License
  along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.kycox.gqs.adapters.git;

import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryExtractionException;
import com.kycox.gqs.core.RepositoryFetchException;
import com.kycox.gqs.core.RepositoryNotFoundException;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.SourceRepository;
import com.kycox.gqs.core.UnknownRefException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ResetCommand.ResetType;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.dircache.InvalidPathException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.NoRemoteRepositoryException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;

/**
 * Récupère un dépôt avec JGit. Le dépôt vient d'un inconnu : pas de sous-modules, pas de lien
 * symbolique sur le disque, fichiers écrits tels qu'ils sont commités, une durée, des tailles et des nombres maximaux.
 */
public final class JGitSourceRepository implements SourceRepository {

  private final Function<RepositoryUrl, URI> location;
  private final CloneLimits limits;
  private final Duration pauseBetweenMeasures;

  public JGitSourceRepository(CloneLimits limits) {
    this(RepositoryUrl::cloneUri, limits, DownloadMonitor.PAUSE_BETWEEN_MEASURES);
  }

  /** Pour les tests : le dépôt est pris ailleurs que sur GitHub, et la taille reçue mesurée plus souvent. */
  JGitSourceRepository(Function<RepositoryUrl, URI> location, CloneLimits limits,
      Duration pauseBetweenMeasures) {
    this.location = location;
    this.limits = limits;
    this.pauseBetweenMeasures = pauseBetweenMeasures;
  }

  @Override
  public ClonedRepository fetch(RepositoryUrl url, GitRef ref, Path directory) {
    Deadline deadline = new Deadline(limits.duration());
    DownloadMonitor download = new DownloadMonitor(deadline,
        directory.resolve(Constants.DOT_GIT).resolve(Constants.OBJECTS), limits, pauseBetweenMeasures);
    try (Git git = cloneWithoutFiles(url, directory, deadline.networkTimeoutSeconds(), download)) {
      download.ensureFinalSizeAccepted(url);
      deadline.ensureNotExceeded(url);
      keepFilesAsCommitted(git.getRepository());
      ObjectId commit = findCommit(git.getRepository(), ref).orElseThrow(() -> new UnknownRefException(url, ref));
      new CommitContent(git.getRepository(), commit).ensureWithin(limits, url);
      extract(git, commit, url, deadline);
      deadline.ensureNotExceeded(url);
      return new ClonedRepository(url, new CommitSha(commit.name()), directory);
    } catch (GitAPIException | JGitInternalException | IOException | UncheckedIOException e) {
      download.ensureNotTooLarge(url, e);
      deadline.ensureNotExceeded(url, e);
      throw translate(url, e);
    }
  }

  private Git cloneWithoutFiles(RepositoryUrl url, Path directory, int networkTimeoutSeconds,
      DownloadMonitor download) throws GitAPIException {
    return Git.cloneRepository()
        .setURI(location.apply(url).toString())
        .setDirectory(directory.toFile())
        .setNoCheckout(true)
        .setCloneSubmodules(false)
        .setTimeout(networkTimeoutSeconds)
        .setProgressMonitor(download)
        .call();
  }

  /**
   * Le réseau n'est plus en cause : si les fichiers ne peuvent pas être écrits, c'est le dépôt qui l'est (nom interdit ou
   * trop long), sauf si le temps ou la place manque. Un « reset » et non un « checkout » : le clone n'a encore
   * aucun fichier, et JGit prend alors pour un conflit tout fichier qui diffère de la branche par défaut.
   */
  private void extract(Git git, ObjectId commit, RepositoryUrl url, Deadline deadline) throws IOException {
    try {
      detachHead(git.getRepository(), commit);
      git.reset().setMode(ResetType.HARD).setRef(commit.name()).setProgressMonitor(deadline).call();
    } catch (GitAPIException | JGitInternalException | InvalidPathException e) {
      deadline.ensureNotExceeded(url, e);
      if (Files.getFileStore(git.getRepository().getDirectory().toPath()).getUsableSpace() < limits.extractedBytes()) {
        throw new RepositoryFetchException("Place insuffisante sur le disque pour extraire " + url, e);
      }
      throw new RepositoryExtractionException(url, e);
    }
  }

  /** Sans cela, le « reset » déplacerait la branche par défaut : un clone gardé se dirait sur elle. */
  private static void detachHead(Repository repository, ObjectId commit) throws IOException {
    RefUpdate head = repository.updateRef(Constants.HEAD, true);
    head.setNewObjectId(commit);
    head.forceUpdate();
  }

  private static void keepFilesAsCommitted(Repository repository) throws IOException {
    StoredConfig config = repository.getConfig();
    config.setBoolean("core", null, "symlinks", false);
    config.setBoolean("core", null, "autocrlf", false);
    config.save();
  }

  private static Optional<ObjectId> findCommit(Repository repository, GitRef ref) throws IOException {
    for (String candidate : candidates(ref)) {
      ObjectId id = repository.resolve(candidate);
      if (id != null && repository.getObjectDatabase().has(id)) {
        return commitDesignatedBy(repository, candidate);
      }
    }
    return Optional.empty();
  }

  /** Vide si l'étiquette désigne autre chose qu'un commit. */
  private static Optional<ObjectId> commitDesignatedBy(Repository repository, String reference) throws IOException {
    try {
      return Optional.ofNullable(repository.resolve(reference + "^{commit}"));
    } catch (IncorrectObjectTypeException e) {
      return Optional.empty();
    }
  }

  /** Les écritures possibles d'une référence, la branche avant l'étiquette, puis le commit lui-même. */
  private static List<String> candidates(GitRef ref) {
    if (GitRef.DEFAULT_BRANCH.equals(ref)) {
      return List.of(ref.name());
    }
    String name = ref.name();
    List<String> branchOrTag = List.of("refs/remotes/origin/" + name, "refs/tags/" + name);
    return name.matches("[0-9a-f]{40}") ? List.of(name) : branchOrTag;
  }

  private static RepositoryFetchException translate(RepositoryUrl url, Exception error) {
    if (isRefusedByTheServer(error)) {
      return new RepositoryNotFoundException(url, error);
    }
    return new RepositoryFetchException("Clone impossible du dépôt " + url + " : " + error.getMessage(), error);
  }

  /** Dépôt absent, ou privé : le serveur répond alors qu'il faut s'identifier. */
  private static boolean isRefusedByTheServer(Throwable error) {
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      String message = String.valueOf(cause.getMessage());
      if (cause instanceof NoRemoteRepositoryException
          || message.contains("Authentication is required")) {
        return true;
      }
    }
    return false;
  }
}
