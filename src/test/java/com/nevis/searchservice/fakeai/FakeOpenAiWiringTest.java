package com.nevis.searchservice.fakeai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.ai.EmbeddingGateway;
import com.nevis.searchservice.ai.EnrichmentGateway;
import java.util.List;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Every Spring Boot test gets the fakes, and the failure switch never leaks into the next test. The
 * two ordered tests are the point: the first sets the switch, the second proves it was reset.
 * MockMvc is unused; it keeps the context the same as CreateClientTest's, so no extra container.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FakeOpenAiWiringTest {

  @Autowired private FakeOpenAi fake;
  @Autowired private EmbeddingGateway gateway;
  @Autowired private EnrichmentGateway enrichment;

  @Test
  @Order(1)
  void sendsBothGatewaysToTheFakesInsteadOfOpenAi() {
    fake.useDeterministic();

    gateway.embed(List.of("routed to the fake"));
    enrichment.enrich("Routed", "to the fake");

    assertThat(fake.calls()).isEqualTo(2);
    fake.failNextCall();
  }

  @Test
  @Order(2)
  void resetsTheFailureSwitchAfterEachTest() {
    fake.useDeterministic();

    assertThatCode(() -> gateway.embed(List.of("after the reset"))).doesNotThrowAnyException();
  }
}
