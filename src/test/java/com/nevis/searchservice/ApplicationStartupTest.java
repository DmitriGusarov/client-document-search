package com.nevis.searchservice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Proves the two stack assumptions from the init session (DECISIONS.md): the context starts with
 * the placeholder OpenAI key that compose supplies, and springdoc serves the API docs on this
 * Spring Boot line.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.ai.openai.api-key=not-set")
@AutoConfigureMockMvc
class ApplicationStartupTest {

  @Autowired private MockMvcTester mvc;

  @Test
  void servesOpenApiDocsWhenStartedWithPlaceholderKey() {
    assertThat(mvc.get().uri("/v3/api-docs")).hasStatusOk().bodyText().contains("\"openapi\"");
  }

  @Test
  void servesSwaggerUiWhenStartedWithPlaceholderKey() {
    assertThat(mvc.get().uri("/swagger-ui/index.html")).hasStatusOk();
  }
}
