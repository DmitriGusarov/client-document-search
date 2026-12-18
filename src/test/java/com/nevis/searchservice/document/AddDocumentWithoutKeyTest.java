package com.nevis.searchservice.document;

import static org.assertj.core.api.Assertions.assertThat;

import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** The app as compose starts it without a key: the placeholder "not-set". */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.ai.openai.api-key=not-set")
@AutoConfigureMockMvc
class AddDocumentWithoutKeyTest {

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private FakeOpenAi openAi;

  @Test
  void returns503SayingTheKeyIsNotSetWithoutAModelCallOrARow() {
    TestDatabase.empty(jdbc);
    var clientId = TestDatabase.insertClient(jdbc);

    var result =
        mvc.post()
            .uri("/clients/" + clientId + "/documents")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\": \"A title\", \"content\": \"Some text\"}")
            .exchange();

    assertThat(result)
        .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result)
        .bodyJson()
        .extractingPath("$.detail")
        .asString()
        .contains("OPENAI_API_KEY is not set");
    assertThat(openAi.calls()).isZero();
    assertThat(TestDatabase.count(jdbc, "documents")).isZero();
  }
}
