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
package com.kycox.gqs.web;

import com.kycox.gqs.core.RequestLookup;
import com.kycox.gqs.core.TrackedRequest;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/** Les pages à lire dans un navigateur (D63). Elles ne reçoivent que la lecture de la file : elles n'y changent rien. */
@Controller
class PagesController {

  static final String LIST = "/analyses";

  private final RequestLookup requests;

  PagesController(RequestLookup requests) {
    this.requests = requests;
  }

  @GetMapping("/")
  String home() {
    return "redirect:" + LIST;
  }

  @GetMapping(path = LIST, produces = MediaType.TEXT_HTML_VALUE)
  String list(@RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) String page, Model model) {
    PageQuery query = PageQuery.read(page, PageQuery.DEFAULT_SIZE);
    model.addAttribute("list", RequestListView.of(query, requests.findPage(query.page(), query.size())));
    return "requests";
  }

  @GetMapping(path = LIST + "/{id}", produces = MediaType.TEXT_HTML_VALUE)
  String follow(@PathVariable String id, Model model) {
    TrackedRequest found = requests.find(RequestNumber.read(id))
        .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    model.addAttribute("request", RequestView.of(found));
    return "request";
  }
}
