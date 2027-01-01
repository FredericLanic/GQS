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

-- La limite d'essais de connexion (D73). name vaut « * » pour l'ensemble des essais, sinon le facteur essayé et l'empreinte SHA-256 du nom
-- de compte, existant ou non : un mot de passe tapé à la place du nom n'est pas écrit en clair. Les instants sont en millisecondes depuis 1970.
CREATE TABLE login_attempt (
  name          TEXT PRIMARY KEY,
  attempts      INTEGER NOT NULL,
  last_at       BIGINT NOT NULL,
  blocked_until BIGINT NOT NULL
);
