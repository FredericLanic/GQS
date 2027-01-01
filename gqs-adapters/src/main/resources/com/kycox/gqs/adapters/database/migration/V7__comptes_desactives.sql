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

-- La gestion des comptes (W4f). Un compte désactivé ne se connecte plus ; session_version change alors, ce qui ferme
-- ses sessions ouvertes. activated_at est la première activation du TOTP : elle reste, même si le TOTP change.
ALTER TABLE account ADD COLUMN disabled_at TEXT;
ALTER TABLE account ADD COLUMN session_version BIGINT NOT NULL DEFAULT 1;
ALTER TABLE account ADD COLUMN activated_at TEXT;

UPDATE account SET activated_at = created_at WHERE id IN (SELECT account_id FROM totp WHERE active);
