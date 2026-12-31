-- Copyright (C) 2026  Frédéric Lanic
--
-- This program is free software: you can redistribute it and/or modify
-- it under the terms of the GNU Affero General Public License as published
-- by the Free Software Foundation, either version 3 of the License, or
-- any later version.
--
-- This program is distributed in the hope that it will be useful,
-- but WITHOUT ANY WARRANTY; without even the implied warranty of
-- MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
-- GNU Affero General Public License for more details.
--
-- You should have received a copy of the GNU Affero General Public License
-- along with this program.  If not, see <https://www.gnu.org/licenses/>.

-- Le second facteur des comptes (D10, D73). Le secret TOTP est chiffré : sa clé est hors de la base, dans ~/.gqs.
-- version change à chaque nouveau secret ; last_step est le dernier pas de temps accepté, pour qu'un code ne serve qu'une
-- fois. Des codes de secours, seules les empreintes SHA-256 sont gardées.
CREATE TABLE totp (
  account_id BIGINT PRIMARY KEY REFERENCES account (id) ON DELETE CASCADE,
  secret     BYTEA NOT NULL,
  version    BIGINT NOT NULL DEFAULT 1,
  active     BOOLEAN NOT NULL DEFAULT FALSE,
  last_step  BIGINT CHECK (NOT active OR last_step IS NOT NULL)
);

CREATE TABLE recovery_code (
  account_id BIGINT NOT NULL REFERENCES totp (account_id) ON DELETE CASCADE,
  code_hash  TEXT NOT NULL,
  used_at    TEXT,
  PRIMARY KEY (account_id, code_hash)
);
