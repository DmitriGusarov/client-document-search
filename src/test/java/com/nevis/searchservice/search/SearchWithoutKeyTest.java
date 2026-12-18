package com.nevis.searchservice.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.document.NewChunk;
import com.nevis.searchservice.document.NewDocument;
import com.nevis.searchservice.document.repository.DocumentRepository;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import java.io.UnsupportedEncodingException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** The app as compose starts it without a key: the placeholder "not-set". */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.ai.openai.api-key=not-set")
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class SearchWithoutKeyTest {

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private DocumentRepository documents;
  @Autowired private FakeOpenAi openAi;

  @Test
  void searchesByKeywordAloneWithTheHeaderAndNoWarningPerSearch(CapturedOutput output)
      throws UnsupportedEncodingException {
    TestDatabase.empty(jdbc);
    // Stored directly: adding a document needs the key this app lacks.
    documents.insert(
        new NewDocument(
            TestDatabase.insertClient(jdbc), "Note", "A zeppelin.", null, null, List.of()),
        List.of(new NewChunk("content", 0, "A zeppelin.", FakeOpenAi.vectorFor("A zeppelin."))));

    var result = mvc.get().uri("/search").queryParam("q", "zeppelin").exchange();

    assertThat(result).hasStatus(HttpStatus.OK).hasHeader("X-Search-Mode", "keyword-only");
    List<List<String>> matchedBy =
        JsonPath.read(
            result.getResponse().getContentAsString(), "$[?(@.type == 'document')].matched_by");
    assertThat(matchedBy).containsExactly(List.of("keyword"));
    // Startup already warns that the key is not set; a line per search would only add noise.
    assertThat(output.getOut()).doesNotContain("Query embedding failed");
    assertThat(openAi.calls()).isZero();
  }
}
