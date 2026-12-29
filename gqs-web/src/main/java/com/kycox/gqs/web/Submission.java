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

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import java.io.IOException;
import java.io.InputStream;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Le dépôt demandé, lu dans le corps JSON d'un appel ou dans un formulaire : un texte venu de l'extérieur, lu avec méfiance. */
record Submission(RepositoryUrl url, GitRef ref) {

  private static final int MAXIMUM_BYTES = 4096;
  private static final int MAXIMUM_REF_LENGTH = 255;

  /** La taille est comptée à la lecture : la longueur annoncée par l'appelant n'est pas crue. */
  static Submission read(InputStream body, JsonMapper mapper) throws IOException {
    byte[] received = body.readNBytes(MAXIMUM_BYTES + 1);
    if (received.length > MAXIMUM_BYTES) {
      throw new ApiException(ErrorCode.REQUEST_TOO_LARGE);
    }
    JsonNode json = parse(received, mapper);
    JsonNode url = json.path("url");
    return new Submission(RepositoryUrl.parse(url.isString() ? url.stringValue() : null), ref(json.path("ref")));
  }

  /** Les champs d'un formulaire : les espaces d'un copier-coller sont retirés, un champ vide vaut une valeur absente. */
  static Submission ofForm(String url, String ref) {
    return new Submission(RepositoryUrl.parse(url.strip()), ref.isBlank() ? GitRef.DEFAULT_BRANCH : ref(ref.strip()));
  }

  private static JsonNode parse(byte[] received, JsonMapper mapper) {
    try {
      JsonNode json = mapper.readTree(received);
      if (json.isObject()) {
        return json;
      }
    } catch (JacksonException refusal) {
      // Le message de Jackson recopie le texte reçu : il n'est ni renvoyé ni journalisé.
    }
    throw new ApiException(ErrorCode.INVALID_BODY);
  }

  /** Absente ou {@code null} : la branche par défaut. */
  private static GitRef ref(JsonNode ref) {
    if (ref.isMissingNode() || ref.isNull()) {
      return GitRef.DEFAULT_BRANCH;
    }
    if (!ref.isString()) {
      throw new ApiException(ErrorCode.INVALID_REF);
    }
    return ref(ref.stringValue());
  }

  private static GitRef ref(String name) {
    if (name.length() > MAXIMUM_REF_LENGTH) {
      throw new ApiException(ErrorCode.INVALID_REF);
    }
    return new GitRef(name);
  }
}
