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

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adresse d'un dépôt GitHub public. Seule la forme {@code https://github.com/auteur/depot} est acceptée :
 * ni autre site, ni autre protocole, ni identifiants, pour que GQS ne clone que ce qu'il attend.
 */
public record RepositoryUrl(String owner, String name) {

  private static final Pattern GITHUB_URL = Pattern.compile(
      "(?i:https://github\\.com)/([A-Za-z0-9][A-Za-z0-9-]{0,38})/([A-Za-z0-9._-]{1,100}?)(?:\\.git)?/?");

  public RepositoryUrl {
    if (".".equals(name) || "..".equals(name)) {
      throw new InvalidRepositoryUrlException(owner + "/" + name);
    }
  }

  public static RepositoryUrl parse(String text) {
    Matcher matcher = GITHUB_URL.matcher(text == null ? "" : text);
    if (!matcher.matches()) {
      throw new InvalidRepositoryUrlException(text);
    }
    return new RepositoryUrl(matcher.group(1), matcher.group(2));
  }

  /** Adresse à cloner, reconstruite à partir des seules parties vérifiées. */
  public URI cloneUri() {
    return URI.create("https://github.com/" + owner + "/" + name + ".git");
  }

  @Override
  public String toString() {
    return owner + "/" + name;
  }
}
