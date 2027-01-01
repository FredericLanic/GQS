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

-- Changer de téléphone (W4f). Le nouveau secret, chiffré comme l'ancien, attend ici son premier code : l'ancien reste
-- valable jusque-là. version change à chaque nouveau secret en attente, sans jamais resservir : le code vérifié est
-- bien celui du secret mis en place.
CREATE SEQUENCE totp_replacement_version;

CREATE TABLE totp_replacement (
  account_id BIGINT PRIMARY KEY REFERENCES totp (account_id) ON DELETE CASCADE,
  secret     BYTEA NOT NULL,
  version    BIGINT NOT NULL DEFAULT nextval('totp_replacement_version')
);
