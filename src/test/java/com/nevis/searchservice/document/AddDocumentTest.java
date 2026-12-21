package com.nevis.searchservice.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.jayway.jsonpath.JsonPath;
import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.fakeai.Corpus;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import com.nevis.searchservice.fakeai.Recordings;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AddDocumentTest {

  private static final Corpus CORPUS = read();
  private static final Corpus.Document BILL = corpusDocument("Electricity bill March");
  private static final Corpus.Document REVIEW = corpusDocument("Investment review Q3");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private FakeOpenAi openAi;

  private UUID clientId;

  @BeforeEach
  void createClient() {
    TestDatabase.empty(jdbc);
    clientId = TestDatabase.insertClient(jdbc);
  }

  @Test
  void returns201WithTheRecordedEnrichmentAndStoresTheDocumentItsTsvAndItsChunks()
      throws UnsupportedEncodingException {
    var result = post(clientId, BILL.title(), BILL.content());

    assertThat(result).hasStatus(HttpStatus.CREATED).hasContentType(MediaType.APPLICATION_JSON);
    var json = assertThat(result).bodyJson();
    json.extractingPath("$.client_id").isEqualTo(clientId.toString());
    json.extractingPath("$.title").isEqualTo(BILL.title());
    json.extractingPath("$.content").isEqualTo(BILL.content());
    json.extractingPath("$.summary")
        .isEqualTo(
            "An ewz electricity bill for Marco Bianchi at Seefeldstrasse 42, covering 1–31 March."
                + " It records consumption of 212 kWh and CHF 68.40 due by 30 April.");
    json.extractingPath("$.document_type").isEqualTo("electricity bill");
    json.extractingPath("$.tags")
        .asArray()
        .containsExactly(
            "utility bill",
            "electricity",
            "proof of address",
            "household expense",
            "energy consumption");
    String body = result.getResponse().getContentAsString();
    UUID id = UUID.fromString(JsonPath.read(body, "$.id"));
    OffsetDateTime createdAt = OffsetDateTime.parse(JsonPath.read(body, "$.created_at"));

    var row = documentRow(id);
    assertThat(row.clientId()).isEqualTo(clientId);
    assertThat(row.title()).isEqualTo(BILL.title());
    assertThat(row.content()).isEqualTo(BILL.content());
    assertThat(row.summary()).startsWith("An ewz electricity bill");
    assertThat(row.documentType()).isEqualTo("electricity bill");
    assertThat(row.tags()).contains("proof of address").hasSize(5);
    assertThat(row.createdAt()).isEqualTo(createdAt);

    var weights = lexemeWeights(id);
    // One position each in the title, the summary, the type and the tag "electricity".
    assertThat(weights.get("electr"))
        .as("title, summary, type, tag")
        .containsExactly("A", "A", "A", "A");
    assertThat(weights.get("util")).as("tag only").containsExactly("A");
    assertThat(weights.get("proof")).as("tag only").containsExactly("A");
    assertThat(weights.get("cover")).as("summary only").containsExactly("A");
    assertThat(weights.get("elektrizitaetswerk")).as("content only").containsExactly("B");

    var chunks = chunks(id);
    assertThat(chunks)
        .extracting(ChunkRow::kind, ChunkRow::index)
        .containsExactly(tuple("content", 0), tuple("profile", 0));
    assertThat(chunks.get(0).content()).isEqualTo(BILL.content());
    assertThat(chunks.get(1).content())
        .startsWith("Summary: An ewz electricity bill")
        .contains("\nType: electricity bill\nTags: utility bill, electricity, proof of address");
  }

  /** The default limit, sent; AddDocumentLimitTest covers the sides of a small limit. */
  @Test
  void accepts100000CharactersAndRejects100001WhenNothingOverridesTheLimit() {
    openAi.useDeterministic();
    String atLimit = "word ".repeat(20_000);

    assertThat(post(clientId, "At the limit", atLimit)).hasStatus(HttpStatus.CREATED);
    var over = post(clientId, "Over the limit", atLimit + "x");
    assertThat(over).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(over).bodyJson().extractingPath("$.detail").asString().contains("100001", "100000");
    assertThat(TestDatabase.count(jdbc, "documents")).isEqualTo(1);
  }

  @Test
  void storesEachChunkWithTheVectorOfItsOwnEmbeddedText() throws IOException {
    var recordings = Recordings.read(Path.of("src/test/resources/fixtures/openai-recordings.json"));

    assertThat(post(clientId, REVIEW.title(), REVIEW.content())).hasStatus(HttpStatus.CREATED);

    var chunks = chunks(onlyDocumentId());
    assertThat(chunks)
        .extracting(ChunkRow::kind, ChunkRow::index)
        .containsExactly(tuple("content", 0), tuple("content", 1), tuple("profile", 0));
    // Each content chunk holds its own slice: the first starts the review, the second ends it.
    assertThat(REVIEW.content()).startsWith(chunks.get(0).content());
    assertThat(REVIEW.content()).endsWith(chunks.get(1).content());
    assertThat(chunks.get(0).content()).isNotEqualTo(chunks.get(1).content());
    for (var chunk : chunks) {
      String embedded =
          chunk.kind().equals("content")
              ? REVIEW.title() + "\n\n" + chunk.content()
              : chunk.content();
      assertThat(chunk.embedding())
          .as("%s chunk %d", chunk.kind(), chunk.index())
          .isEqualTo(recordings.embeddings().get(embedded));
    }
  }

  static Stream<Arguments> invalidFields() {
    return Stream.of(
        Arguments.of("title", "{\"content\": \"Some text\"}"),
        Arguments.of("title", "{\"title\": \"\", \"content\": \"Some text\"}"),
        Arguments.of("title", "{\"title\": \"   \", \"content\": \"Some text\"}"),
        Arguments.of("content", "{\"title\": \"A title\"}"),
        Arguments.of("content", "{\"title\": \"A title\", \"content\": \"\"}"),
        Arguments.of("content", "{\"title\": \"A title\", \"content\": \"   \"}"));
  }

  @ParameterizedTest
  @MethodSource("invalidFields")
  void returns400NamingTheFieldWhenTitleOrContentIsMissingOrBlank(String field, String body) {
    var result = postRaw("/clients/" + clientId + "/documents", body);

    assertThat(result)
        .hasStatus(HttpStatus.BAD_REQUEST)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo(field);
    assertThat(TestDatabase.count(jdbc, "documents")).isZero();
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("nulInEachField")
  void returns400NamingTheFieldWithoutCallingTheModelWhenAFieldContainsNul(
      String field, String title, String content) {
    var result = post(clientId, title, content);

    assertRejectedNaming(result, field);
  }

  static Stream<Arguments> nulInEachField() {
    return Stream.of(
        Arguments.of("title", "A\u0000B", "Some text"),
        Arguments.of("content", "A title", "Some\u0000text"));
  }

  @ParameterizedTest(name = "title of {0} characters")
  @ValueSource(ints = {299, 300})
  void returns201AndStoresTheTitleWhenItIsAtMost300Characters(int length) {
    openAi.useDeterministic();
    String title = "t".repeat(length);

    var result = post(clientId, title, "Some text");

    assertThat(result).hasStatus(HttpStatus.CREATED);
    assertThat(result).bodyJson().extractingPath("$.title").isEqualTo(title);
    assertThat(jdbc.sql("SELECT title FROM documents").query(String.class).single())
        .isEqualTo(title);
  }

  @Test
  void returns400NamingTheTitleWithoutCallingTheModelWhenItIs301Characters() {
    var result = post(clientId, "t".repeat(301), "Some text");

    assertRejectedNaming(result, "title");
  }

  @Test
  void returns400WhenTheClientIdIsNotAUuid() {
    var result = postRaw("/clients/not-a-uuid/documents", body("A title", "Some text"));

    assertThat(result)
        .hasStatus(HttpStatus.BAD_REQUEST)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(openAi.calls()).isZero();
    assertThat(TestDatabase.count(jdbc, "documents")).isZero();
  }

  @Test
  void returns404WithoutCallingTheModelWhenTheClientDoesNotExist() {
    UUID unknown = UUID.randomUUID();

    var result = post(unknown, "A title", "Some text");

    assertThat(result)
        .hasStatus(HttpStatus.NOT_FOUND)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("No client with id " + unknown + ".");
    assertThat(openAi.calls()).isZero();
    assertThat(TestDatabase.count(jdbc, "documents")).isZero();
  }

  @Test
  void returns201WithoutEnrichmentOrProfileChunkWhenTheChatModelFails(CapturedOutput output) {
    openAi.useDeterministic();
    openAi.failNextCall();

    var result = post(clientId, "Electricity bill", "Customer number 4471-2209");

    assertThat(result).hasStatus(HttpStatus.CREATED);
    var json = assertThat(result).bodyJson();
    json.extractingPath("$.summary").isNull();
    json.extractingPath("$.document_type").isNull();
    json.extractingPath("$.tags").asArray().isEmpty();
    UUID id = onlyDocumentId();
    var row = documentRow(id);
    assertThat(row.summary()).isNull();
    assertThat(row.documentType()).isNull();
    assertThat(row.tags()).isEmpty();
    var weights = lexemeWeights(id);
    assertThat(weights.get("electr")).containsExactly("A");
    assertThat(weights.get("custom")).containsExactly("B");
    assertThat(chunks(id)).extracting(ChunkRow::kind).containsExactly("content");
    assertThat(output).contains("Enrichment failed for \"Electricity bill\"");
  }

  @Test
  void returns503AndStoresNothingWhenTheEmbeddingModelFails(CapturedOutput output) {
    openAi.useDeterministic();
    openAi.failNextEmbeddingCall();

    var result = post(clientId, BILL.title(), BILL.content());

    assertThat(result)
        .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result)
        .bodyJson()
        .extractingPath("$.detail")
        .asString()
        .contains("try again")
        .doesNotContain("failure switch");
    assertThat(TestDatabase.count(jdbc, "documents")).isZero();
    assertThat(TestDatabase.count(jdbc, "document_chunks")).isZero();
    assertThat(output)
        .contains("Embedding failed for \"Electricity bill March\"")
        .contains("failure switch");
  }

  /** A 400 naming the field, before any model call or row. */
  private void assertRejectedNaming(MvcTestResult result, String field) {
    assertThat(result)
        .hasStatus(HttpStatus.BAD_REQUEST)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result)
        .bodyJson()
        .extractingPath("$.errors[*].field")
        .asArray()
        .containsExactly(field);
    assertThat(openAi.calls()).isZero();
    assertThat(TestDatabase.count(jdbc, "documents")).isZero();
  }

  private MvcTestResult post(UUID client, String title, String content) {
    return postRaw("/clients/" + client + "/documents", body(title, content));
  }

  private MvcTestResult postRaw(String path, String body) {
    return mvc.post().uri(path).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
  }

  private static String body(String title, String content) {
    return JSON.writeValueAsString(Map.of("title", title, "content", content));
  }

  private UUID onlyDocumentId() {
    return jdbc.sql("SELECT id FROM documents").query(UUID.class).single();
  }

  record DocumentRow(
      UUID clientId,
      String title,
      String content,
      String summary,
      String documentType,
      List<String> tags,
      OffsetDateTime createdAt) {}

  private DocumentRow documentRow(UUID id) {
    return jdbc.sql(
            "SELECT client_id, title, content, summary, document_type, tags, created_at"
                + " FROM documents WHERE id = ?")
        .param(id)
        .query((rs, n) ->
            new DocumentRow(
                rs.getObject("client_id", UUID.class),
                rs.getString("title"),
                rs.getString("content"),
                rs.getString("summary"),
                rs.getString("document_type"),
                List.of((String[]) rs.getArray("tags").getArray()),
                rs.getObject("created_at", OffsetDateTime.class)))
        .single();
  }

  /** Each lexeme of the document's tsv with the weight of each of its positions. */
  private Map<String, List<String>> lexemeWeights(UUID id) {
    Map<String, List<String>> weights = new TreeMap<>();
    jdbc.sql("SELECT lexeme, weights FROM unnest((SELECT tsv FROM documents WHERE id = ?))")
        .param(id)
        .query(rs -> {
          weights.put(
              rs.getString("lexeme"), List.of((String[]) rs.getArray("weights").getArray()));
        });
    return weights;
  }

  record ChunkRow(String kind, int index, String content, float[] embedding) {}

  private List<ChunkRow> chunks(UUID documentId) {
    return jdbc.sql(
            "SELECT kind, chunk_index, content, embedding::text AS embedding"
                + " FROM document_chunks WHERE document_id = ? ORDER BY kind, chunk_index")
        .param(documentId)
        .query((rs, n) ->
            new ChunkRow(
                rs.getString("kind"),
                rs.getInt("chunk_index"),
                rs.getString("content"),
                parseVector(rs.getString("embedding"))))
        .list();
  }

  private static float[] parseVector(String text) {
    String[] parts = text.substring(1, text.length() - 1).split(",");
    float[] vector = new float[parts.length];
    for (int i = 0; i < parts.length; i++) {
      vector[i] = Float.parseFloat(parts[i]);
    }
    return vector;
  }

  private static Corpus read() {
    try {
      return Corpus.read(Path.of("src/test/resources/fixtures/corpus.json"));
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Corpus.Document corpusDocument(String title) {
    return CORPUS.documents().stream()
        .filter(document -> document.title().equals(title))
        .findFirst()
        .orElseThrow();
  }
}
