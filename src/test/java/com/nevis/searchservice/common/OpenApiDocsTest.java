package com.nevis.searchservice.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.nevis.searchservice.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiDocsTest {

  @Autowired private MockMvcTester mvc;

  @Test
  void declaresTheAccessKeyAsAnApiKeySchemeRequiredByEveryOperation() {
    var json = assertThat(mvc.get().uri("/v3/api-docs")).bodyJson();
    json.extractingPath("$.components.securitySchemes.apiKey.type").isEqualTo("apiKey");
    json.extractingPath("$.components.securitySchemes.apiKey.in").isEqualTo("header");
    json.extractingPath("$.components.securitySchemes.apiKey.name").isEqualTo("X-API-Key");
    json.extractingPath("$.security[0].apiKey").asArray().isEmpty();
  }
}
