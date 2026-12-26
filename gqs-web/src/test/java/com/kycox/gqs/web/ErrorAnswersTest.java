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

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Les réponses qu'aucune requête ne permet de provoquer à coup sûr. */
class ErrorAnswersTest {

  private final ApiExceptionHandler handler = new ApiExceptionHandler();

  @Test
  void saysNothingAboutAnUnexpectedFailure() {
    ResponseEntity<ApiError> answer = handler.unexpected(new IllegalStateException("C:\\secret"));

    assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(answer.getBody()).isEqualTo(ErrorCode.INTERNAL_ERROR.body());
  }

  @Test
  void answersTheOtherRefusalsOfSpringInTheSameForm() {
    assertThat(handler.handleExceptionInternal(new IllegalStateException(), null, new HttpHeaders(),
        HttpStatus.BAD_REQUEST, null).getBody()).isEqualTo(ErrorCode.BAD_REQUEST.body());
    assertThat(handler.handleExceptionInternal(new IllegalStateException(), null, new HttpHeaders(),
        HttpStatus.INTERNAL_SERVER_ERROR, null).getBody()).isEqualTo(ErrorCode.INTERNAL_ERROR.body());
  }

  @Test
  void keepsTheSameFormForAnErrorThatEscapedTheApi() {
    HttpServletRequest dispatched = (HttpServletRequest) Proxy.newProxyInstance(getClass().getClassLoader(),
        new Class<?>[] {HttpServletRequest.class},
        (proxy, method, arguments) -> RequestDispatcher.ERROR_STATUS_CODE.equals(arguments[0]) ? 500 : null);

    ErrorEndpoint endpoint = new ErrorEndpoint();

    assertThat(endpoint.afterReading(dispatched).getBody()).isEqualTo(ErrorCode.INTERNAL_ERROR.body());
    assertThat(endpoint.afterWriting(dispatched).getBody()).isEqualTo(ErrorCode.INTERNAL_ERROR.body());
  }
}
