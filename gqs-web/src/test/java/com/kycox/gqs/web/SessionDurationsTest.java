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

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.login.AccountIdentity;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

/** Les durées d'une session (D78), avec une horloge choisie. */
class SessionDurationsTest {

  private static final Instant START = Instant.parse("2027-01-01T08:00:00Z");
  private static final AccountIdentity ADMIN = new AccountIdentity(1, new Username("admin"), AccountRole.ADMIN, 1);

  @ParameterizedTest
  @CsvSource({"PT7H59M59S,false", "PT8H,true"})
  void closesASessionAfterEightHours(Duration later, boolean closed) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpSession session = new MockHttpSession();
    request.setSession(session);
    session.setAttribute(LoginSession.SIGNED_IN_AT, START);

    new SessionLifetime(at(START.plus(later)))
        .doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

    assertThat(session.isInvalid()).isEqualTo(closed);
  }

  @ParameterizedTest
  @CsvSource({"PT4M59S,true", "PT5M,false"})
  void waitsFiveMinutesForTheSecondFactor(Duration later, boolean waiting) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    loginSession(START).awaitSecondFactor(ADMIN, request);

    assertThat(loginSession(START.plus(later)).awaiting(request).isPresent()).isEqualTo(waiting);
  }

  @ParameterizedTest
  @CsvSource({"PT4M59S,true", "PT5M,false"})
  void keepsAPhoneChangeForFiveMinutes(Duration later, boolean open) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    loginSession(START).startPhoneChange(3, request);

    assertThat(loginSession(START.plus(later)).phoneChange(request).isPresent()).isEqualTo(open);
  }

  @Test
  void remembersWhenTheSessionWasSignedIn() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    loginSession(START).awaitSecondFactor(ADMIN, request);

    loginSession(START).signIn(ADMIN, request, new MockHttpServletResponse());

    assertThat(request.getSession().getAttribute(LoginSession.SIGNED_IN_AT)).isEqualTo(START);
    assertThat(loginSession(START).awaiting(request)).isEmpty();
  }

  @Test
  void keepsNothingOfASessionClosedMeanwhile() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpSession session = new MockHttpSession();
    request.setSession(session);
    session.invalidate();

    loginSession(START).endPhoneChange(request);
    loginSession(START).keep(ADMIN.id(), 2, request);

    assertThat(request.getSession(false)).isNull();
  }

  private static LoginSession loginSession(Instant now) {
    return new LoginSession(new HttpSessionSecurityContextRepository(), new CookieCsrfTokenRepository(), at(now),
        id -> OptionalLong.of(1));
  }

  private static Clock at(Instant now) {
    return Clock.fixed(now, ZoneOffset.UTC);
  }
}
