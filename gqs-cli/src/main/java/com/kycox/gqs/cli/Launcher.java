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
package com.kycox.gqs.cli;

import java.io.PrintStream;

/**
 * Point d'entrée du jar : vérifie la version de Java avant de lancer {@link GqsCommand}.
 * Cette classe est compilée pour Java 8 (voir le pom.xml) : un Java ancien peut donc la charger
 * et expliquer le problème, au lieu d'afficher {@code UnsupportedClassVersionError}.
 * Elle doit rester en syntaxe Java 8 et n'utiliser que l'API de Java 8.
 */
public final class Launcher {

  /** Version de Java demandée par GQS ; égale à {@code maven.compiler.release} du pom parent, un test le vérifie. */
  static final int REQUIRED_JAVA = 25;

  private Launcher() {
  }

  public static void main(String[] args) {
    if (!launch(System.getProperty("java.specification.version"), System.err, () -> GqsCommand.main(args))) {
      System.exit(1);
    }
  }

  /**
   * Lance {@code start} si Java est assez récent ; sinon écrit l'explication sur {@code err}.
   *
   * @param specVersion valeur de {@code java.specification.version} (« 1.8 », « 17 », « 25 »…)
   * @return vrai si GQS a été lancé
   */
  static boolean launch(String specVersion, PrintStream err, Runnable start) {
    int major = majorVersion(specVersion);
    if (major >= 0 && major < REQUIRED_JAVA) {
      err.println("GQS demande Java " + REQUIRED_JAVA + " ou plus recent ; ce Java est en version "
          + major + ". Lancez GQS avec un Java " + REQUIRED_JAVA + ".");
      return false;
    }
    start.run();
    return true;
  }

  /** Numéro principal de la version (« 1.8 » donne 8) ; -1 si on ne sait pas le lire. */
  static int majorVersion(String specVersion) {
    if (specVersion == null) {
      return -1;
    }
    String digits = specVersion.startsWith("1.") ? specVersion.substring(2) : specVersion;
    int end = digits.indexOf('.');
    String major = end < 0 ? digits : digits.substring(0, end);
    try {
      return Integer.parseInt(major);
    } catch (NumberFormatException unreadable) {
      return -1;
    }
  }
}
