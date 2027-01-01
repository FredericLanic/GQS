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

import java.util.Optional;
import java.util.OptionalLong;

/**
 * Qui demande, et donc quelles demandes il peut voir et supprimer (D79). Une demande ajoutée garde son compte ; ce poste
 * n'en a pas.
 */
public sealed interface Requester {

  /** Le compte qui demande ; vide pour ce poste. */
  OptionalLong account();

  /** Faux si seules les demandes de {@link #account} sont permises. */
  boolean seesEveryRequest();

  /** La limite des ajouts ; vide pour qui n'en a pas. */
  default Optional<RequestQuota> quota() {
    return Optional.empty();
  }

  /** La ligne de commande et le jeton local de l'API : le propriétaire du poste, sans compte. */
  record ThisComputer() implements Requester {

    @Override
    public OptionalLong account() {
      return OptionalLong.empty();
    }

    @Override
    public boolean seesEveryRequest() {
      return true;
    }
  }

  /** Un administrateur du site : il voit tout, et ses ajouts portent son compte. */
  record Administrator(long id) implements Requester {

    @Override
    public OptionalLong account() {
      return OptionalLong.of(id);
    }

    @Override
    public boolean seesEveryRequest() {
      return true;
    }
  }

  /** Un utilisateur du site : il ne voit que ses demandes. */
  record Member(long id) implements Requester {

    @Override
    public OptionalLong account() {
      return OptionalLong.of(id);
    }

    @Override
    public boolean seesEveryRequest() {
      return false;
    }

    @Override
    public Optional<RequestQuota> quota() {
      return Optional.of(RequestQuota.MEMBER);
    }
  }
}
