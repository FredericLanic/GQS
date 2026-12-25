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

import com.kycox.gqs.core.RepositoryTooLargeException;
import com.kycox.gqs.core.RepositoryUrl;
import java.io.IOException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;

/**
 * Ce que l'extraction d'un commit écrirait sur le disque, compté avant d'écrire. Un petit dépôt peut décrire des Go de
 * zéros, ou des millions de fichiers en réutilisant les mêmes dossiers : le comptage s'arrête à la première limite.
 */
final class CommitContent {

  private final Repository repository;
  private final ObjectId commit;

  CommitContent(Repository repository, ObjectId commit) {
    this.repository = repository;
    this.commit = commit;
  }

  void ensureWithin(CloneLimits limits, RepositoryUrl url) throws IOException {
    long bytes = 0;
    int entries = 0;
    try (RevWalk commits = new RevWalk(repository); TreeWalk walk = new TreeWalk(repository)) {
      walk.addTree(commits.parseCommit(commit).getTree());
      while (walk.next()) {
        entries++;
        if (entries > limits.entries()) {
          throw new RepositoryTooLargeException(url, "plus de " + limits.entries() + " fichiers et dossiers", null);
        }
        bytes += enterOrMeasure(walk);
        if (bytes > limits.extractedBytes()) {
          throw new RepositoryTooLargeException(url,
              "plus de " + limits.extractedBytes() / CloneLimits.MEGABYTE + " Mo de fichiers", null);
        }
      }
    }
  }

  /** La taille d'un fichier ; zéro pour un dossier, dans lequel on entre, et pour un sous-module, jamais cloné. */
  private static long enterOrMeasure(TreeWalk walk) throws IOException {
    if (walk.isSubtree()) {
      walk.enterSubtree();
      return 0;
    }
    return walk.getFileMode(0) == FileMode.GITLINK
        ? 0 : walk.getObjectReader().getObjectSize(walk.getObjectId(0), Constants.OBJ_BLOB);
  }
}
