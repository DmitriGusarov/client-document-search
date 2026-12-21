package com.nevis.searchservice.document;

import static org.assertj.core.api.Assertions.assertThat;

import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

/** The content limit, set small here so its three sides are cheap to send. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "app.documents.max-content-length=50")
@AutoConfigureMockMvc
class AddDocumentLimitTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private FakeOpenAi openAi;

  private UUID clientId;

  @BeforeEach
  void setUp() {
    TestDatabase.empty(jdbc);
    clientId = TestDatabase.insertClient(jdbc);
    openAi.useDeterministic();
  }

  @ParameterizedTest
  @ValueSource(ints = {49, 50})
  void returns201WhenTheContentIsAtOrUnderTheLimit(int length) {
    assertStoredWhole(post(clientId, "x".repeat(length)), "x".repeat(length));
  }

  @Test
  void returns400WithoutAModelCallOrARowWhenTheContentIsOneOverTheLimit() {
    var result = post(clientId, "x".repeat(51));

    assertThat(result)
        .hasStatus(HttpStatus.BAD_REQUEST)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("51", "50");
    assertThat(openAi.calls()).isZero();
    assertThat(TestDatabase.count(jdbc, "documents")).isZero();
  }

  @Test
  void returns201WhenTheContentIs50EmojiAtALimitOf50() {
    // 50 emoji are 100 UTF-16 units.
    assertStoredWhole(post(clientId, "😀".repeat(50)), "😀".repeat(50));
  }

  @Test
  void returns400Not404WhenAnUnknownClientSendsContentOverTheLimit() {
    var result = post(UUID.randomUUID(), "x".repeat(51));

    assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("51", "50");
  }

  /** 201, the content returned and stored as sent, not cut to the limit. */
  private void assertStoredWhole(MvcTestResult result, String content) {
    assertThat(result).hasStatus(HttpStatus.CREATED);
    assertThat(result).bodyJson().extractingPath("$.content").isEqualTo(content);
    assertThat(
            jdbc.sql("SELECT content FROM documents WHERE client_id = ?")
                .param(clientId)
                .query(String.class)
                .single())
        .isEqualTo(content);
  }

  private MvcTestResult post(UUID client, String content) {
    return mvc.post()
        .uri("/clients/" + client + "/documents")
        .contentType(MediaType.APPLICATION_JSON)
        .content(JSON.writeValueAsString(Map.of("title", "A title", "content", content)))
        .exchange();
  }
}
