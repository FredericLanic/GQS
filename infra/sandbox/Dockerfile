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
ARG JDK=21

FROM maven:3.10.2-eclipse-temurin-27@sha256:f290c21ed5f807f94c4d9cb4bfd7d73fa2be3b3905ee508130352935eea0e23f AS jdk17
FROM maven:3.10.2-eclipse-temurin-27@sha256:f290c21ed5f807f94c4d9cb4bfd7d73fa2be3b3905ee508130352935eea0e23f AS jdk21
FROM maven:3.10.2-eclipse-temurin-27@sha256:f290c21ed5f807f94c4d9cb4bfd7d73fa2be3b3905ee508130352935eea0e23f AS jdk25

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
