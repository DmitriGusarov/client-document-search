package com.nevis.searchservice.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.jayway.jsonpath.JsonPath;
import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.document.NewChunk;
import com.nevis.searchservice.document.NewDocument;
import com.nevis.searchservice.document.repository.DocumentRepository;
import com.nevis.searchservice.document.service.DocumentSearchProperties;
import com.nevis.searchservice.fakeai.Corpus;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import com.pgvector.PGvector;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

/** Hybrid document search over the recorded corpus: both legs, fusion, snippets, the fallback. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class SearchHybridTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String FALLBACK_LOG =
      "Query embedding failed; searching by keyword only: Embedding failed:";

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private FakeOpenAi openAi;
  @Autowired private DocumentSearchProperties properties;
  @Autowired private DocumentRepository documents;

  private final Map<String, String> ids = new HashMap<>();

  @BeforeEach
  void emptyTheDatabase() {
    TestDatabase.empty(jdbc);
  }

  /** The recorded corpus, for the tests that search it. */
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
        var result =
            mvc.post()
                .uri("/clients/" + clientId + "/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    JSON.writeValueAsString(
                        Map.of("title", document.title(), "content", document.content())))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        ids.put(document.title(), JsonPath.read(content(result), "$.id"));
      }
    }
  }

  @Test
  void findsTheUtilityBillFirstForAddressProofWithASnippetFromItsText() throws IOException {
    addTheCorpus();
    var result = search("address proof");

    assertThat(result).hasStatus(HttpStatus.OK).doesNotContainHeader("X-Search-Mode");
    List<Map<String, Object>> hits = documentHits(result);
    // The bills are also found by their "proof of address" tag; the bank statement by meaning
    // alone; the passport, contract and review are under the similarity threshold (scores in
    // DECISIONS.md, F8). The keyword leg ranks the bills' identical tag match by id, so their fused
    // order depends on their random ids and is not asserted.
    assertThat(hits.subList(0, 2))
        .extracting(hit -> hit.get("id"), hit -> hit.get("matched_by"))
        .containsExactlyInAnyOrder(
            tuple(ids.get("Electricity bill March"), List.of("semantic", "keyword")),
            tuple(ids.get("Utility bill Q1"), List.of("semantic", "keyword")));
    assertThat(hits.subList(2, hits.size()))
        .extracting(hit -> hit.get("id"), hit -> hit.get("matched_by"))
        .containsExactly(tuple(ids.get("Bank statement April"), List.of("semantic")));
    // Each document's content chunk, not the profile chunk with its tags, and not a headline,
    // which would cut the text short.
    for (var hit : hits) {
      assertThat(hit.get("snippet")).isEqualTo(contentChunk(titleOf(hit.get("id"))));
    }
  }

  /**
   * The brief's example as written: "address proof" finds a document that calls itself a utility
   * bill. Its text shares no word with the query, so the semantic leg must find it.
   */
  @Test
  void findsADocumentThatSaysUtilityBillByMeaningForAddressProof() throws IOException {
    addTheCorpus();
    var result = search("address proof");

    assertThat(result).hasStatus(HttpStatus.OK).doesNotContainHeader("X-Search-Mode");
    assertThat(documentHits(result))
        .filteredOn(hit -> ids.get("Utility bill Q1").equals(hit.get("id")))
        .singleElement()
        .satisfies(hit -> {
          assertThat((List<?>) hit.get("matched_by")).first().isEqualTo("semantic");
          assertThat(hit.get("snippet")).isEqualTo(contentChunk("Utility bill Q1"));
        });
  }

  @ParameterizedTest(name = "q = {0}")
  @ValueSource(strings = {"chocolate cake recipe", "ski holiday weather forecast"})
  void returnsNoDocumentsForAnUnrelatedQuery(String q) throws IOException {
    addTheCorpus();
    var result = search(q);

    assertThat(result).hasStatus(HttpStatus.OK).doesNotContainHeader("X-Search-Mode");
    assertThat(documentHits(result)).isEmpty();
  }

  @Test
  void fallsBackToKeywordResultsWithAHeaderAndAWarningWhenTheQueryCannotBeEmbedded(
      CapturedOutput output) throws IOException {
    addTheCorpus();
    openAi.failNextEmbeddingCall();

    var result = search("address proof");

    assertThat(result).hasStatus(HttpStatus.OK).hasHeader("X-Search-Mode", "keyword-only");
    List<Map<String, Object>> hits = documentHits(result);
    // "address" and "proof" are both only in the bills' "proof of address" tag.
    assertThat(hits)
        .extracting(hit -> hit.get("id"), hit -> hit.get("matched_by"))
        .containsExactlyInAnyOrder(
            tuple(ids.get("Electricity bill March"), List.of("keyword")),
            tuple(ids.get("Utility bill Q1"), List.of("keyword")));
    assertThat(output.getOut())
        .contains(
            FALLBACK_LOG + " FakeOpenAi failure switch: this embedding call fails on purpose.");
  }

  @Test
  void fusesKeywordCandidatesBeyondTheDocumentLimit() {
    // A limit test, so deterministic vectors: 25 documents with the same text rank equally by
    // keyword, so by id. Only the one with the largest id, 25th by keyword, has the query's own
    // vector. With 50 keyword candidates it is in both legs and leads; with only 20 it would be a
    // semantic-only hit, tied with the keyword leader and behind it by id.
    openAi.useDeterministic();
    var clientId = TestDatabase.insertClient(jdbc);
    List<UUID> added = new ArrayList<>();
    for (int i = 0; i < 25; i++) {
      added.add(insertDocument(clientId, FakeOpenAi.vectorFor("other " + i)));
    }
    UUID last = added.stream().max(Comparator.comparing(UUID::toString)).orElseThrow();
    jdbc.sql("UPDATE document_chunks SET embedding = ?::vector WHERE document_id = ?")
        .params(new PGvector(FakeOpenAi.vectorFor("zeppelin")).toString(), last)
        .update();

    List<Map<String, Object>> hits = documentHits(search("zeppelin"));

    assertThat(hits.get(0))
        .containsEntry("id", last.toString())
        .containsEntry("matched_by", List.of("semantic", "keyword"));
  }

  @Test
  void fusesSemanticCandidatesBeyondTheDocumentLimit() {
    // A limit test, so planted vectors: 25 documents without the word are nearer the query than
    // the one note that has it, which is 26th by meaning and 1st by keyword. With 50 semantic
    // candidates it is in both legs and leads; with only 20 it would be a keyword-only hit, tied
    // with the semantic leader.
    openAi.useDeterministic();
    var clientId = TestDatabase.insertClient(jdbc);
    float[] query = FakeOpenAi.vectorFor("zeppelin");
    for (int i = 0; i < 25; i++) {
      documents.insert(
          new NewDocument(clientId, "Other note", "Something else.", null, null, List.of()),
          List.of(
              new NewChunk(
                  "content",
                  0,
                  "Something else.",
                  FakeOpenAi.near(query, "other " + i, 0.1 + 0.01 * i))));
    }
    UUID note = insertDocument(clientId, FakeOpenAi.near(query, "the note", 0.5));

    List<Map<String, Object>> hits = documentHits(search("zeppelin"));

    assertThat(hits.get(0))
        .containsEntry("id", note.toString())
        .containsEntry("matched_by", List.of("semantic", "keyword"));
  }

  @Test
  void findsAShortDocumentBehindALongOneWithMoreNearerChunksThanTheCandidateCount() {
    // A grouping test, so planted vectors. No text has the query's word, so only the semantic leg
    // can find the short document, whose chunk is 61st by distance: past the 50 candidates, inside
    // the 500 scanned chunks.
    openAi.useDeterministic();
    var clientId = TestDatabase.insertClient(jdbc);
    float[] query = FakeOpenAi.vectorFor("zeppelin");
    List<NewChunk> longChunks = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      longChunks.add(
          new NewChunk("content", i, "Long " + i, FakeOpenAi.near(query, "long " + i, 0.2)));
    }
    var longDocument =
        documents.insert(
            new NewDocument(clientId, "Long", "Long text.", null, null, List.of()), longChunks);
    var shortDocument =
        documents.insert(
            new NewDocument(clientId, "Short", "Short text.", null, null, List.of()),
            List.of(
                new NewChunk("content", 0, "Short text.", FakeOpenAi.near(query, "short", 0.5))));

    assertThat(documentHits(search("zeppelin")))
        .extracting(hit -> hit.get("id"))
        .containsExactly(longDocument.id().toString(), shortDocument.id().toString());
  }

  @Test
  void fallsBackToKeywordResultsWithinTheBudgetWhenTheQueryEmbeddingStalls(CapturedOutput output)
      throws IOException, InterruptedException {
    addTheCorpus();
    Duration budget = properties.queryEmbeddingTimeout();
    Duration stall = budget.multipliedBy(5);
    openAi.stallNextEmbeddingCall(stall);

    long start = System.nanoTime();
    var result = search("address proof");
    Duration took = Duration.ofNanos(System.nanoTime() - start);

    assertThat(result).hasStatus(HttpStatus.OK).hasHeader("X-Search-Mode", "keyword-only");
    assertThat(documentHits(result))
        .extracting(hit -> hit.get("matched_by"))
        .containsExactly(List.of("keyword"), List.of("keyword"));
    // Waited the budget, not the stall; the bound leaves room for the rest of the request.
    assertThat(took).isBetween(budget, stall.minus(budget));
    assertThat(openAi.awaitInterruptedStall(Duration.ofSeconds(1))).isTrue();
    assertThat(output.getOut())
        .contains(
            "Query embedding failed; searching by keyword only: The embedding took longer"
                + " than "
                + budget.toMillis()
                + " ms.");
  }

  /**
   * A pin, kept on purpose (docs/TESTING.md): no request tells 50 vector candidates from 49, a
   * chunk scan of 500 from 499, RRF k 60 from 61 or a 2 s budget from 3 s, and without this test
   * those four defaults could change unnoticed.
   */
  @Test
  void bindsTheSearchDefaults() {
    assertThat(properties)
        .isEqualTo(
            new DocumentSearchProperties(20, 50, 500, 50, 100, 60, 0.25, Duration.ofSeconds(2)));
  }

  @Test
  void declaresTheSearchModeHeaderInTheApiDocs() {
    var json = assertThat(mvc.get().uri("/v3/api-docs")).bodyJson();

    json.extractingPath(
            "$.paths['/search'].get.responses['200'].headers['X-Search-Mode'].description")
        .asString()
        .contains("keyword-only");
    // Declaring the response must not drop the list schema springdoc infers from the method.
    json.extractingPath(
            "$.paths['/search'].get.responses['200'].content['application/json'].schema.type")
        .isEqualTo("array");
  }

  private UUID insertDocument(UUID clientId, float[] vector) {
    return documents
        .insert(
            new NewDocument(clientId, "Plain note", "A zeppelin.", null, null, List.of()),
            List.of(new NewChunk("content", 0, "A zeppelin.", vector)))
        .id();
  }

  private String titleOf(Object id) {
    return ids.entrySet().stream()
        .filter(entry -> entry.getValue().equals(id))
        .map(Map.Entry::getKey)
        .findFirst()
        .orElseThrow();
  }

  private String contentChunk(String title) {
    return jdbc.sql(
            "SELECT content FROM document_chunks"
                + " WHERE document_id = ? AND kind = 'content' AND chunk_index = 0")
        .param(UUID.fromString(ids.get(title)))
        .query(String.class)
        .single();
  }

  private MvcTestResult search(String q) {
    return mvc.get().uri("/search").queryParam("q", q).exchange();
  }

  private static List<Map<String, Object>> documentHits(MvcTestResult result) {
    assertThat(result).hasStatus(HttpStatus.OK);
    return JsonPath.read(content(result), "$[?(@.type == 'document')]");
  }

  private static String content(MvcTestResult result) {
    try {
      return result.getResponse().getContentAsString();
    } catch (UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }
}
