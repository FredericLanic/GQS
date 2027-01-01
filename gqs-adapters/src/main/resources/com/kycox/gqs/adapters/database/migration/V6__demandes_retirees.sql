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

-- Une demande supprimée après avoir été prise par le worker compte encore dans les ajouts de son compte (D81).
CREATE TABLE removed_request (
  account_id BIGINT NOT NULL REFERENCES account (id),
  added_at   TEXT NOT NULL
);

CREATE INDEX removed_request_account ON removed_request (account_id);
