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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryFetchException;
import com.kycox.gqs.core.RepositoryNotFoundException;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.UnknownRefException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEditor;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.RefUpdate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JGitSourceRepositoryTest {

  private static final RepositoryUrl URL = RepositoryUrl.parse("https://github.com/owner/repo");
  private static final Duration ONE_MINUTE = Duration.ofMinutes(1);

  @TempDir
  Path temporary;

  private Git origin;
  private String firstCommit;
  private String featureCommit;

  @BeforeEach
  void createOrigin() throws Exception {
    Path directory = temporary.resolve("origin");
    origin = Git.init().setDirectory(directory.toFile()).setInitialBranch("main").call();
    firstCommit = commitFile("readme.txt", "first");
    origin.tag().setName("v1").setAnnotated(true).setSigned(false).setMessage("v1").call();
    origin.checkout().setCreateBranch(true).setName("feature").call();
    featureCommit = commitFile("feature.txt", "feature");
    origin.checkout().setName("main").call();
  }

  @AfterEach
  void closeOrigin() {
    origin.close();
  }

  @Test
  void clonesTheDefaultBranchAndReportsItsCommit() {
    ClonedRepository cloned = fetch(GitRef.DEFAULT_BRANCH);

    assertThat(cloned.commit().value()).isEqualTo(firstCommit);
    assertThat(cloned.directory().resolve("readme.txt")).hasContent("first");
    assertThat(cloned.directory().resolve("feature.txt")).doesNotExist();
  }

  @Test
  void clonesABranch() {
    ClonedRepository cloned = fetch(new GitRef("feature"));

    assertThat(cloned.commit().value()).isEqualTo(featureCommit);
    assertThat(cloned.directory().resolve("feature.txt")).hasContent("feature");
  }

  @ParameterizedTest
  @ValueSource(strings = {"v1", "main"})
  void findsTheCommitOfAnAnnotatedTagOrABranch(String name) {
    assertThat(fetch(new GitRef(name)).commit().value()).isEqualTo(firstCommit);
  }

  @Test
  void clonesAPreciseCommit() {
    assertThat(fetch(new GitRef(featureCommit)).commit().value()).isEqualTo(featureCommit);
  }

  @Test
  void writesASymbolicLinkAsAPlainFile() throws Exception {
    commitSymbolicLink("link", "/etc/passwd");

    Path link = fetch(GitRef.DEFAULT_BRANCH).directory().resolve("link");

    assertThat(Files.isSymbolicLink(link)).isFalse();
    assertThat(link).hasContent("/etc/passwd");
  }

  @ParameterizedTest
  @ValueSource(strings = {"nowhere", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
  void refusesAnUnknownReference(String name) {
    assertThatThrownBy(() -> fetch(new GitRef(name))).isInstanceOf(UnknownRefException.class);
  }

  @Test
  void saysThatAMissingRepositoryIsNotFound() {
    URI missing = temporary.resolve("missing").toUri();

    assertThatThrownBy(() -> fetchFrom(missing, ONE_MINUTE)).isInstanceOf(RepositoryNotFoundException.class);
  }

  @ParameterizedTest
  @ValueSource(ints = {401, 404})
  void saysThatARefusedRepositoryIsNotFound(int status) throws IOException {
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      exchange.getResponseHeaders().add("WWW-Authenticate", "Basic realm=\"GitHub\"");
      exchange.sendResponseHeaders(status, -1);
      exchange.close();
    });
    server.start();
    try {
      URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/repo.git");

      assertThatThrownBy(() -> fetchFrom(uri, ONE_MINUTE)).isInstanceOf(RepositoryNotFoundException.class);
    } finally {
      server.stop(0);
    }
  }

  @Test
  void reportsAnUnreachableServerAsAFailedClone() {
    URI unreachable = URI.create("http://127.0.0.1:1/repo.git");

    assertThatThrownBy(() -> fetchFrom(unreachable, ONE_MINUTE))
        .isExactlyInstanceOf(RepositoryFetchException.class)
        .hasMessageContaining("Clone impossible");
  }

  @Test
  void stopsWhenTheMaximumDurationIsExceeded() {
    URI uri = origin.getRepository().getWorkTree().toURI();

    assertThatThrownBy(() -> fetchFrom(uri, Duration.ZERO))
        .isExactlyInstanceOf(RepositoryFetchException.class)
        .hasMessageContaining("Durée maximale");
  }

  @Test
  void refusesToWriteIntoAFolderThatIsNotEmpty() throws IOException {
    Path target = Files.createDirectories(temporary.resolve("clone"));
    Files.writeString(target.resolve("keep.txt"), "mine");

    assertThatThrownBy(() -> fetch(GitRef.DEFAULT_BRANCH)).isInstanceOf(RepositoryFetchException.class);
    assertThat(target.resolve("keep.txt")).hasContent("mine");
  }

  @Test
  void refusesATagThatDoesNotPointToACommit() throws Exception {
    ObjectId tree = origin.getRepository().resolve("HEAD^{tree}");
    RefUpdate tag = origin.getRepository().updateRef("refs/tags/tree");
    tag.setNewObjectId(tree);
    tag.update();

    assertThatThrownBy(() -> fetch(new GitRef("tree"))).isInstanceOf(UnknownRefException.class);
  }

  private ClonedRepository fetch(GitRef ref) {
    URI uri = origin.getRepository().getWorkTree().toURI();
    return new JGitSourceRepository(url -> uri, ONE_MINUTE).fetch(URL, ref, temporary.resolve("clone"));
  }

  private ClonedRepository fetchFrom(URI uri, Duration timeout) {
    return new JGitSourceRepository(url -> uri, timeout).fetch(URL, GitRef.DEFAULT_BRANCH, temporary.resolve("clone"));
  }

  private String commitFile(String name, String content) throws IOException, GitAPIException {
    Files.writeString(origin.getRepository().getWorkTree().toPath().resolve(name), content);
    origin.add().addFilepattern(name).call();
    return commit();
  }

  private void commitSymbolicLink(String name, String targetPath) throws IOException, GitAPIException {
    ObjectId blob;
    try (ObjectInserter inserter = origin.getRepository().newObjectInserter()) {
      blob = inserter.insert(Constants.OBJ_BLOB, targetPath.getBytes(StandardCharsets.UTF_8));
      inserter.flush();
    }
    DirCache index = origin.getRepository().lockDirCache();
    DirCacheEditor editor = index.editor();
    editor.add(new DirCacheEditor.PathEdit(name) {
      @Override
      public void apply(DirCacheEntry entry) {
        entry.setFileMode(FileMode.SYMLINK);
        entry.setObjectId(blob);
      }
    });
    editor.commit();
    commit();
  }

  private String commit() throws GitAPIException {
    return origin.commit().setMessage("change").setSign(false)
        .setAuthor("Test", "test@example.invalid").setCommitter("Test", "test@example.invalid")
        .call().name();
  }
}
