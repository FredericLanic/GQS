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

import java.io.Console;
import java.util.Optional;
import java.util.function.Function;

/** Demande un mot de passe sans l'afficher. Il ne passe jamais par les arguments de la commande, que d'autres lisent. */
interface PasswordPrompt {

  /** Ce qui est saisi ; vide s'il n'y a pas de terminal, ou si la saisie est abandonnée. */
  Optional<char[]> read(String label);

  /** La saisie sur le terminal de ce programme. */
  static PasswordPrompt onTerminal() {
    Console console = System.console();
    boolean terminal = console != null && console.isTerminal();
    return asking(terminal, label -> console.readPassword("%s", label));
  }

  /** Sans terminal, rien n'est lu : une entrée redirigée s'afficherait, ou viendrait d'un fichier. */
  static PasswordPrompt asking(boolean terminal, Function<String, char[]> reader) {
    return label -> terminal ? Optional.ofNullable(reader.apply(label)) : Optional.empty();
  }
}
