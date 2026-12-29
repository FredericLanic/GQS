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
package com.kycox.gqs.web;

/** La commande qui lance le worker, depuis le dossier de GQS : {@code gqs} n'est pas une commande installée (D66). */
final class WorkerCommand {

  private static final String WINDOWS =
      "& \"$env:JAVA_HOME\\bin\\java.exe\" -jar gqs-cli\\target\\gqs.jar process --watch";
  private static final String UNIX = "\"$JAVA_HOME/bin/java\" -jar gqs-cli/target/gqs.jar process --watch";

  private WorkerCommand() {
  }

  /** Pour ce poste : les pages ne servent que lui, et le worker y tourne aussi. */
  static String forThisComputer() {
    return forSystem(System.getProperty("os.name"));
  }

  static String forSystem(String name) {
    return name.startsWith("Windows") ? WINDOWS : UNIX;
  }
}
