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

# Image de SpotBugs et de Find Security Bugs, pour la recherche de failles dans le code Java (G7b-3, D44).
# Construction : docker build -t gqs-spotbugs:4.10.5-1.14.0 infra/spotbugs
# Pas suivie par Dependabot : versions et empreintes à mettre à jour à la main, avec l'essai réel de GQS.
# Le build télécharge ; l'image finale n'a besoin d'aucun réseau, et GQS ne télécharge rien pendant l'analyse.

# Étape 1 : les jars de SpotBugs (versions fixées dans pom.xml ; leurs sommes de contrôle SHA-1 viennent de Maven
# Central, au même endroit que les jars) et le greffon Find Security Bugs, dont l'empreinte SHA-256 est contrôlée ici.
FROM maven:3.9-eclipse-temurin-21@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 AS fetch
COPY pom.xml /build/pom.xml
RUN mvn -q -B -f /build/pom.xml org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies -DoutputDirectory=/out/lib \
  && curl -fsSL -o /out/findsecbugs.jar \
    https://repo1.maven.org/maven2/com/h3xstream/findsecbugs/findsecbugs-plugin/1.14.0/findsecbugs-plugin-1.14.0.jar \
  && echo "6fa340344fa433ff46c2985dab1010e8bc739f9395c983594a5240095e92abc8  /out/findsecbugs.jar" | sha256sum -c -

# Étape 2 : un simple Java (LTS 21) pour les faire tourner.
FROM eclipse-temurin:21-jre@sha256:29a28010cbba870b62ada5c495c258393aef8476c9ba886059de4901024bbd6b
COPY --from=fetch /out /opt/spotbugs
