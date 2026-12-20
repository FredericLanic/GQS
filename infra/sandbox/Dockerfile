# Copyright (C) 2026  Frédéric Lanic
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as published
# by the Free Software Foundation, either version 3 of the License, or
# any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.

# Image des étapes de build d'un projet Maven. Construction : docker build -t gqs-maven:21 infra/sandbox
FROM maven:3.9-eclipse-temurin-21@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320

# libatomic1 : demandée par le Node que certains projets téléchargent pendant leur build.
RUN apt-get update \
  && apt-get install -y --no-install-recommends libatomic1 \
  && rm -rf /var/lib/apt/lists/*

# Maven ne lit pas HTTP_PROXY : le proxy du bac à sable lui est donné par ce fichier.
COPY settings.xml /usr/share/gqs/settings.xml

# Tout ce que le build écrit va dans le volume de l'analyse.
ENV MAVEN_CONFIG=/work/home/.m2 \
    MAVEN_OPTS=-Duser.home=/work/home \
    npm_config_cache=/work/home/.npm
