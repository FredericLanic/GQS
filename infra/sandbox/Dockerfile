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

# Images des étapes de build d'un projet Maven, une par Java : gqs-maven:17, gqs-maven:21 et gqs-maven:25.
# Construction (JDK : 17, 21 ou 25) : docker build --build-arg JDK=21 -t gqs-maven:21 infra/sandbox
# Seulement des Java LTS (D26). Pas suivies par Dependabot : empreintes à mettre à jour à la main.
ARG JDK=21

FROM maven:3.9-eclipse-temurin-17@sha256:1a352420f7aba21f5ad08df31bab55f74c013fb491f1ae8ab1dd7ff9ed698584 AS jdk17
FROM maven:3.9-eclipse-temurin-21@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 AS jdk21
FROM maven:3.9-eclipse-temurin-25@sha256:93b8a14ea2f412782e4e842651273b4d903e35cc496284f178fbbe2d67d00976 AS jdk25

FROM jdk${JDK}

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
