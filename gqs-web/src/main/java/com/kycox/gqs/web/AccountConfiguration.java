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

import com.kycox.gqs.adapters.account.PostgresAccountAdministration;
import com.kycox.gqs.adapters.account.PostgresAccountRegistry;
import com.kycox.gqs.adapters.account.PostgresAttemptStore;
import com.kycox.gqs.adapters.account.PostgresTotpRegistry;
import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.adapters.home.GqsHome;
import com.kycox.gqs.adapters.password.Argon2PasswordHasher;
import com.kycox.gqs.core.AccountRegistry;
import com.kycox.gqs.core.login.AbandonedAccounts;
import com.kycox.gqs.core.login.AccountAdministration;
import com.kycox.gqs.core.login.AccountCredentials;
import com.kycox.gqs.core.login.ChangePassword;
import com.kycox.gqs.core.login.AccountLookup;
import com.kycox.gqs.core.login.LoginThrottle;
import com.kycox.gqs.core.login.PasswordLogin;
import com.kycox.gqs.core.login.Reauthentication;
import com.kycox.gqs.core.login.SecondFactorLogin;
import com.kycox.gqs.core.login.SignUp;
import com.kycox.gqs.core.totp.SecondFactor;
import com.kycox.gqs.core.totp.TotpEnrolment;
import com.kycox.gqs.core.totp.TotpRegistry;
import com.kycox.gqs.core.totp.TotpRenewal;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** La connexion et l'inscription au site : le web ne crée que des utilisateurs, par {@link SignUp}. */
@Configuration
class AccountConfiguration {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  PostgresAccountRegistry accounts() {
    return new PostgresAccountRegistry(DatabaseSettings.local());
  }

  @Bean
  AccountAdministration accountAdministration() {
    return new PostgresAccountAdministration(DatabaseSettings.local());
  }

  @Bean
  TotpRegistry totps() {
    return new PostgresTotpRegistry(DatabaseSettings.local(), GqsHome.totpKeyFile());
  }

  @Bean
  LoginThrottle loginThrottle(Clock clock) {
    return new LoginThrottle(new PostgresAttemptStore(DatabaseSettings.local()), clock);
  }

  @Bean
  PasswordLogin passwordLogin(LoginThrottle throttle, AccountLookup accounts) {
    Argon2PasswordHasher argon2 = new Argon2PasswordHasher();
    return new PasswordLogin(throttle, accounts, argon2, argon2);
  }

  @Bean
  SignUp signUp(LoginThrottle throttle, AccountRegistry accounts, AbandonedAccounts abandoned, Clock clock) {
    return new SignUp(throttle, new Argon2PasswordHasher(), accounts, abandoned, clock);
  }

  @Bean
  SecondFactorLogin secondFactorLogin(LoginThrottle throttle, TotpRegistry totps, TotpRenewal renewal, Clock clock) {
    return new SecondFactorLogin(throttle, new SecondFactor(totps, clock), new TotpEnrolment(totps, clock), renewal);
  }

  @Bean
  TotpRenewal totpRenewal(TotpRegistry totps, Clock clock) {
    return new TotpRenewal(totps, clock);
  }

  @Bean
  Reauthentication reauthentication(PasswordLogin passwords, SecondFactorLogin secondFactor) {
    return new Reauthentication(passwords, secondFactor);
  }

  @Bean
  ChangePassword changePassword(AccountCredentials accounts) {
    return new ChangePassword(new Argon2PasswordHasher(), accounts);
  }
}
