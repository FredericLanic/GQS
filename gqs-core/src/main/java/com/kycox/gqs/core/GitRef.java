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
package com.kycox.gqs.core;

/**
 * Branche, étiquette ou commit demandé. Le nom est vérifié : il ne peut pas passer pour une option de Git. La vérification
 * se fait caractère par caractère, sans expression régulière : un nom venu de l'extérieur ne peut pas la ralentir.
 */
public record GitRef(String name) {

  /** La branche par défaut du dépôt. */
  public static final GitRef DEFAULT_BRANCH = new GitRef("HEAD");

  public GitRef {
    if (!isSafe(name)) {
      throw new InvalidGitRefException(name);
    }
  }

  /**
   * Sûr si le nom est fait de lettres ASCII, de chiffres, de {@code _}, {@code .}, {@code /} et {@code -}, commence et
   * finit par une lettre, un chiffre ou {@code _} (donc jamais par {@code -} : ce serait une option) et ne contient pas
   * {@code ..}.
   */
  private static boolean isSafe(String name) {
    if (name == null || name.isEmpty() || name.contains("..")) {
      return false;
    }
    return isEdge(name.charAt(0)) && isEdge(name.charAt(name.length() - 1)) && name.chars().allMatch(GitRef::isAllowed);
  }

  /** Un caractère permis au début et à la fin du nom. */
  private static boolean isEdge(int character) {
    return isAsciiLetter(character) || isAsciiDigit(character) || character == '_';
  }

  private static boolean isAsciiLetter(int character) {
    return (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z');
  }

  private static boolean isAsciiDigit(int character) {
    return character >= '0' && character <= '9';
  }

  /** Un caractère permis au milieu du nom. */
  private static boolean isAllowed(int character) {
    return isEdge(character) || character == '.' || character == '/' || character == '-';
  }
}
