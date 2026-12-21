package com.nevis.searchservice.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.fakeai.Corpus;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SearchDocumentsTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private FakeOpenAi openAi;

  /** Document ids by title, for the corpus documents added by {@link #addTheCorpus()}. */
  private final Map<String, String> ids = new HashMap<>();

  @BeforeEach
  void emptyTheDatabase() {
    TestDatabase.empty(jdbc);
  }

  /** The recorded corpus, for tests whose expectations rest on real enrichment. */
  private void addTheCorpus() throws IOException {
    for (var client : Corpus.read(Path.of("src/test/resources/fixtures/corpus.json")).clients()) {
      UUID clientId =
          jdbc.sql(
                  "INSERT INTO clients (first_name, last_name, email, description)"
                      + " VALUES (?, ?, ?, ?) RETURNING id")
              .params(client.firstName(), client.lastName(), client.email(), client.description())
              .query(UUID.class)
              .single();
      for (var document : client.documents()) {
        ids.put(document.title(), addDocument(clientId, document.title(), document.content()));
      }
    }
  }

  @Test
  void findsTheBankStatementByItsInvoiceNumberAsADocumentHitWithoutContent() throws IOException {
    addTheCorpus();
    var result = search("INV-2024-0117");

    assertThat(result).hasStatus(HttpStatus.OK).hasContentType(MediaType.APPLICATION_JSON);
    String body = result.getResponse().getContentAsString();
    List<Map<String, Object>> hits = JsonPath.read(body, "$");
    assertThat(hits).hasSize(1);
    var hit = hits.get(0);
    assertThat(hit)
        .containsOnlyKeys(
            "type",
            "id",
            "client_id",
            "title",
            "document_type",
            "summary",
            "created_at",
            "snippet",
            "matched_by");
    var stored =
        jdbc.sql("SELECT client_id, document_type, summary, created_at FROM documents WHERE id = ?")
            .param(UUID.fromString(ids.get("Bank statement April")))
            .query((rs, n) ->
                List.of(
                    rs.getString("client_id"),
                    rs.getString("document_type"),
                    rs.getString("summary"),
                    rs.getObject("created_at", OffsetDateTime.class)))
            .single();
    assertThat(hit.get("type")).isEqualTo("document");
    assertThat(hit.get("id")).isEqualTo(ids.get("Bank statement April"));
    assertThat(hit.get("title")).isEqualTo("Bank statement April");
    assertThat(hit.get("client_id")).isEqualTo(stored.get(0));
    assertThat(hit.get("document_type")).isEqualTo(stored.get(1)).isEqualTo("bank statement");
    assertThat(hit.get("summary")).isEqualTo(stored.get(2));
    assertThat(OffsetDateTime.parse((String) hit.get("created_at"))).isEqualTo(stored.get(3));
    assertThat(hit.get("matched_by")).isEqualTo(List.of("keyword"));
    assertThat((String) hit.get("snippet")).contains("INV-2024-0117").doesNotContain("<b>");
  }

  @Test
  void showsAnExcerptAroundTheMatchedWordInsteadOfTheWholeContent() {
    openAi.useDeterministic();
    UUID clientId = TestDatabase.insertClient(jdbc);
    String filler = "lorem ipsum dolor sit amet ".repeat(60);
    addDocument(clientId, "Long letter", filler + "the zeppelin arrived " + filler);

    List<String> snippets =
        JsonPath.read(content(search("zeppelin")), "$[?(@.type == 'document')].snippet");

    assertThat(snippets).singleElement().asString().contains("zeppelin").hasSizeLessThan(400);
  }

  @Test
  void findsADocumentByWordsThatAppearOnlyInItsTags() throws IOException {
    addTheCorpus();
    // "proof of address" is one of both bills' recorded tags and appears in no document text.
    assertThat(documentIds(search("proof of address")))
        .containsExactlyInAnyOrder(ids.get("Electricity bill March"), ids.get("Utility bill Q1"));
  }

  @Test
  void listsClientsBeforeDocuments() throws IOException {
    addTheCorpus();
    var result = search("Bianchi");

    List<String> types = JsonPath.read(content(result), "$[*].type");
    assertThat(types).startsWith("client").contains("document");
    assertThat(types.subList(types.indexOf("document"), types.size())).containsOnly("document");
    assertThat(types.stream().filter("client"::equals)).hasSize(1);
  }

  @Test
  void ranksAWordInTheTitleAboveTheSameWordOnceInTheContent() {
    openAi.useDeterministic();
    var expected =
        addPairWithIdOrderReversed(
            TestDatabase.insertClient(jdbc), "Zeppelin note", "Plain text.", "A zeppelin.");

    assertThat(documentIds(search("zeppelin"))).containsExactlyElementsOf(expected);
  }

  @Test
  void ranksMoreMatchesAboveFewerInTheSameField() {
    openAi.useDeterministic();
    var expected =
        addPairWithIdOrderReversed(
            TestDatabase.insertClient(jdbc),
            "Plain note",
            "A zeppelin and another zeppelin.",
            "A zeppelin.");

    assertThat(documentIds(search("zeppelin"))).containsExactlyElementsOf(expected);
  }

  @Test
  void returnsNullSummaryAndTypeForADocumentStoredWithoutEnrichment() {
    openAi.useDeterministic();
    openAi.failNextCall();
    addDocument(TestDatabase.insertClient(jdbc), "Plain note", "A zeppelin.");

    List<Map<String, Object>> hits = JsonPath.read(content(search("zeppelin")), "$");

    assertThat(hits)
        .singleElement()
        .satisfies(hit -> {
          assertThat(hit).containsEntry("summary", null).containsEntry("document_type", null);
        });
  }

  @ParameterizedTest(name = "{0} matching documents")
  @ValueSource(ints = {19, 20, 21})
  void returnsAtMostTwentyDocumentsOrderedByIdWhenTheirRankIsEqual(int matching) {
    TestDatabase.empty(jdbc);
    openAi.useDeterministic();
    UUID clientId = TestDatabase.insertClient(jdbc);
    List<String> added = new ArrayList<>();
    for (int i = 0; i < matching; i++) {
      // Identical title and content give every document the same rank.
      added.add(addDocument(clientId, "Quarterly note", "A capped keyword document."));
    }
    List<String> byId = added.stream().sorted().toList();

    assertThat(documentIds(search("capped")))
        .containsExactlyElementsOf(byId.subList(0, Math.min(matching, 20)));
  }

  @ParameterizedTest(name = "q = [{0}]")
  @ValueSource(strings = {"the", "\"a\" -or & | ! ("})
  void returnsNoDocumentsWhenTheQueryHasNoSearchableWords(String q) {
    var result = search(q);

    assertThat(result).hasStatus(HttpStatus.OK);
    assertThat(documentIds(result)).isEmpty();
  }

  private String addDocument(UUID clientId, String title, String content) {
    var result =
        mvc.post()
            .uri("/clients/" + clientId + "/documents")
            .contentType(MediaType.APPLICATION_JSON)
            .content(JSON.writeValueAsString(Map.of("title", title, "content", content)))
            .exchange();
    assertThat(result).hasStatus(HttpStatus.CREATED);
    return JsonPath.read(content(result), "$.id");
  }

  /**
   * Adds two documents: one with {@code higherTitle} and {@code higherContent}, which should rank
   * higher, and one titled "Plain note" with {@code lowerContent}. Their ids are then fixed so the
   * lower one has the smaller id, so an order by id alone would differ from the expected order.
   * Returns the expected order.
   */
  private List<String> addPairWithIdOrderReversed(
      UUID clientId, String higherTitle, String higherContent, String lowerContent) {
    String higher = addDocument(clientId, higherTitle, higherContent);
    String lower = addDocument(clientId, "Plain note", lowerContent);
    return List.of(
        changeId(higher, "ffffffff-0000-0000-0000-000000000000"),
        changeId(lower, "00000000-0000-0000-0000-000000000001"));
  }

  /** Moves a stored document and its chunks to a new id. */
  private String changeId(String id, String newId) {
    for (String statement :
        List.of(
            // A copy of the row with only the id replaced, whatever the columns are.
            "INSERT INTO documents SELECT (jsonb_populate_record(d,"
                + " jsonb_build_object('id', CAST(:new AS uuid)))).* FROM documents d"
                + " WHERE d.id = :old",
            "UPDATE document_chunks SET document_id = :new WHERE document_id = :old",
            "DELETE FROM documents WHERE id = :old")) {
      jdbc.sql(statement)
          .param("old", UUID.fromString(id))
          .param("new", UUID.fromString(newId))
          .update();
    }
    return newId;
  }

  /**
   * These are keyword tests, and their queries have no recording. In deterministic mode the query's
   * hash-based vector scores about 0 against every chunk, far under the threshold, so the semantic
   * leg adds nothing and the results are the keyword leg's.
   */
  private MvcTestResult search(String q) {
    openAi.useDeterministic();
    var result = mvc.get().uri("/search").queryParam("q", q).exchange();
    // The query was embedded: the semantic leg ran and found nothing, rather than being skipped.
    assertThat(result).doesNotContainHeader("X-Search-Mode");
    return result;
  }

  private static List<String> documentIds(MvcTestResult result) {
    assertThat(result).hasStatus(HttpStatus.OK);
    return JsonPath.read(content(result), "$[?(@.type == 'document')].id");
  }

  private static String content(MvcTestResult result) {
    try {
      return result.getResponse().getContentAsString();
    } catch (UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }
}
