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
package com.kycox.gqs.adapters.detection;

import com.kycox.gqs.core.InvalidProjectConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/** Ce que GQS lit dans un {@code pom.xml}. Le XML vient d'un inconnu : ni déclaration de type, ni entité externe. */
final class PomDocument {

  private static final String COMPILER_PLUGIN = "maven-compiler-plugin";

  private final Element project;

  private PomDocument(Element project) {
    this.project = project;
  }

  static PomDocument parse(byte[] content) {
    try {
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      factory.setNamespaceAware(true);
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory.setXIncludeAware(false);
      factory.setExpandEntityReferences(false);
      Document document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(content));
      return new PomDocument(document.getDocumentElement());
    } catch (ParserConfigurationException | SAXException | IOException e) {
      // Le message de l'analyseur reprendrait du contenu du fichier : il n'est pas recopié.
      throw new InvalidProjectConfigurationException("pom.xml : le fichier n'est pas un XML acceptable.");
    }
  }

  Map<String, String> properties() {
    Map<String, String> properties = new LinkedHashMap<>();
    for (Element property : children(child(project, "properties"))) {
      properties.put(property.getLocalName(), property.getTextContent().strip());
    }
    return properties;
  }

  /** Les dossiers des modules, relatifs à ce pom. */
  List<String> modules() {
    return texts(children(child(project, "modules")), "module");
  }

  /** Les {@code release}, {@code source} et {@code target} configurés pour le plugin du compilateur. */
  List<String> compilerLevels() {
    List<String> levels = new ArrayList<>();
    Element build = child(project, "build");
    configure(levels, children(child(build, "plugins")));
    configure(levels, children(child(child(build, "pluginManagement"), "plugins")));
    return levels;
  }

  private static void configure(List<String> levels, List<Element> plugins) {
    for (Element plugin : plugins) {
      if (COMPILER_PLUGIN.equals(text(child(plugin, "artifactId")))) {
        Element configuration = child(plugin, "configuration");
        for (String setting : List.of("release", "source", "target")) {
          String value = text(child(configuration, setting));
          if (!value.isEmpty()) {
            levels.add(value);
          }
        }
      }
    }
  }

  private static List<String> texts(List<Element> elements, String name) {
    List<String> texts = new ArrayList<>();
    for (Element element : elements) {
      if (name.equals(element.getLocalName())) {
        texts.add(element.getTextContent().strip());
      }
    }
    return texts;
  }

  private static String text(Element element) {
    return element == null ? "" : element.getTextContent().strip();
  }

  private static Element child(Element parent, String name) {
    for (Element element : children(parent)) {
      if (name.equals(element.getLocalName())) {
        return element;
      }
    }
    return null;
  }

  private static List<Element> children(Element parent) {
    List<Element> elements = new ArrayList<>();
    if (parent != null) {
      for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
        if (node instanceof Element element) {
          elements.add(element);
        }
      }
    }
    return elements;
  }
}
