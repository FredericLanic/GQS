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
package com.kycox.gqs.adapters.sonar;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Un faux serveur Sonar : il répond ce qu'on lui prépare, page par page. Une réponse s'écrit « code corps » ;
 * quand plusieurs sont préparées pour une page, elles sont servies l'une après l'autre, la dernière se répétant.
 */
final class FakeSonarServer {

  private final HttpServer server;
  private final Map<String, Deque<String>> answers = new HashMap<>();
  private final List<String> authorizations = new CopyOnWriteArrayList<>();

  FakeSonarServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
      String answer = next(exchange.getRequestURI().getPath());
      int code = Integer.parseInt(answer.substring(0, 3));
      byte[] body = answer.substring(4).getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
      if (body.length > 0) {
        exchange.getResponseBody().write(body);
      }
      exchange.close();
    });
    server.start();
  }

  private synchronized String next(String path) {
    Deque<String> queue = answers.get(path);
    return queue == null ? "404 " : queue.size() > 1 ? queue.poll() : queue.peek();
  }

  synchronized void answer(String path, String... bodies) {
    answers.put(path, new ArrayDeque<>(List.of(bodies)));
  }

  int port() {
    return server.getAddress().getPort();
  }

  /** Les en-têtes {@code Authorization} reçus. */
  List<String> authorizations() {
    return authorizations;
  }

  void stop() {
    server.stop(0);
  }
}
