package com.nevis.searchservice.client.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.client.NewClient;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** MockMvc is unused; the annotation keeps the context cache key of the other HTTP tests. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ClientServiceTest {

  @Autowired private ClientService clients;
  @Autowired private JdbcClient jdbc;

  /**
   * Only the unique email index is a conflict (ARCHITECTURE.md, "Errors"). The web layer rejects
   * NUL, so it is sent here past validation to make Postgres refuse the row for another reason.
   */
  @Test
  void doesNotReportAnIntegrityErrorOtherThanTheDuplicateEmailAsAConflict() {
    TestDatabase.empty(jdbc);

    Throwable thrown =
        catchThrowable(() ->
            clients.create(new NewClient("A\u0000B", "B", "a@neviswealth.com", null, List.of())));

    assertThat(thrown)
        .isInstanceOf(DataIntegrityViolationException.class)
        .isNotInstanceOf(DuplicateEmailException.class);
    assertThat(TestDatabase.count(jdbc, "clients")).isZero();
  }
}
