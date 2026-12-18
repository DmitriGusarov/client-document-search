package com.nevis.searchservice.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import java.io.UnsupportedEncodingException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
class OpenApiDocsTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private FakeOpenAi openAi;

  @Test
  void declaresTheAccessKeyAsAnApiKeySchemeRequiredByEveryOperation() {
    var json = assertThat(mvc.get().uri("/v3/api-docs")).bodyJson();
    json.extractingPath("$.components.securitySchemes.apiKey.type").isEqualTo("apiKey");
    json.extractingPath("$.components.securitySchemes.apiKey.in").isEqualTo("header");
    json.extractingPath("$.components.securitySchemes.apiKey.name").isEqualTo("X-API-Key");
    json.extractingPath("$.security[0].apiKey").asArray().isEmpty();
  }

  @Test
  void namesSchemaPropertiesAsTheJsonDoes() {
    var docs = apiDocs();

    assertThat(properties(docs, "Client"))
        .containsExactlyInAnyOrder(
            "id", "first_name", "last_name", "email", "description", "social_links");
    assertThat(
            JsonPath.<List<String>>read(docs, "$.components.schemas.CreateClientRequest.required"))
        .containsExactlyInAnyOrder("first_name", "last_name", "email");
    assertThat(properties(docs, "Document"))
        .contains("client_id", "created_at", "document_type", "tags");
    assertThat(properties(docs, "ClientHit")).contains("type", "first_name", "matched_fields");
    assertThat(properties(docs, "DocumentHit")).contains("type", "client_id", "matched_by");
  }

  @Test
  void describesSearchHitsAsClientOrDocumentByType() {
    var docs = apiDocs();
    String items =
        "$.paths['/search'].get.responses['200'].content['application/json'].schema.items";
    String hit = "$.components.schemas.SearchHit";

    assertThat(JsonPath.<String>read(docs, items + "['$ref']"))
        .isEqualTo("#/components/schemas/SearchHit");
    assertThat(JsonPath.<List<String>>read(docs, hit + ".oneOf[*]['$ref']"))
        .containsExactlyInAnyOrder(
            "#/components/schemas/ClientHit", "#/components/schemas/DocumentHit");
    assertThat(JsonPath.<String>read(docs, hit + ".discriminator.propertyName")).isEqualTo("type");
    assertThat(JsonPath.<Map<String, String>>read(docs, hit + ".discriminator.mapping"))
        .containsEntry("client", "#/components/schemas/ClientHit")
        .containsEntry("document", "#/components/schemas/DocumentHit");
  }

  @ParameterizedTest(name = "{0} {1}")
  @CsvSource({
    "post, /clients, 201, 400 401 409",
    "post, /clients/{id}/documents, 201, 400 401 404 503",
    "get, /search, 200, 400 401"
  })
  void documentsEveryResponseWithItsMediaType(
      String method, String path, String success, String errors) {
    var docs = apiDocs();
    String responses = "$.paths['" + path + "']." + method + ".responses";

    assertThat(JsonPath.<Map<String, Object>>read(docs, responses).keySet())
        .containsExactlyInAnyOrder((success + " " + errors).split(" "));
    assertThat(JsonPath.<Map<String, Object>>read(docs, responses + "['" + success + "'].content"))
        .containsOnlyKeys("application/json");
    for (String error : errors.split(" ")) {
      assertThat(
              JsonPath.<String>read(
                  docs,
                  responses
                      + "['"
                      + error
                      + "'].content['application/problem+json'].schema['$ref']"))
          .as("%s %s %s", method, path, error)
          .isEqualTo("#/components/schemas/Problem");
    }
  }

  @Test
  void describesProblemsWithTheFieldErrorsOfA400() {
    var docs = apiDocs();

    assertThat(properties(docs, "Problem"))
        .containsExactlyInAnyOrder("type", "title", "status", "detail", "instance", "errors");
    assertThat(
            JsonPath.<Map<String, Object>>read(
                    docs, "$.components.schemas.Problem.properties.errors.items.properties")
                .keySet())
        .containsExactlyInAnyOrder("field", "message");
  }

  @Test
  void showsTheBriefsSearchesAsExamplesWithTheHitSchemasKeys() {
    var docs = apiDocs();
    Map<String, Map<String, Object>> examples =
        JsonPath.read(
            docs, "$.paths['/search'].get.responses['200'].content['application/json'].examples");

    assertThat(examples).containsOnlyKeys("NevisWealth", "address proof");
    for (var example : examples.values()) {
      List<Map<String, Object>> hits = JsonPath.read(String.valueOf(example.get("value")), "$");
      assertThat(hits).isNotEmpty();
      for (var hit : hits) {
        String schema = "client".equals(hit.get("type")) ? "ClientHit" : "DocumentHit";
        assertThat(hit.keySet())
            .as(schema)
            .containsExactlyInAnyOrderElementsOf(properties(docs, schema));
      }
    }
    assertThat(examples.get("NevisWealth").get("value").toString())
        .contains("@neviswealth.com", "\"matched_fields\"");
    assertThat(examples.get("address proof").get("value").toString())
        .contains("Electricity bill", "\"semantic\"");
  }

  @Test
  void describesEveryKeyOfTheRealErrorBodies() throws UnsupportedEncodingException {
    TestDatabase.empty(jdbc);
    var problem = properties(apiDocs(), "Problem");
    String client = "{\"first_name\": \"A\", \"last_name\": \"B\", \"email\": \"a@b.com\"}";
    post("/clients", client);

    for (var body :
        List.of(
            post("/clients", "{\"first_name\": \"\", \"email\": \"bad\"}"),
            post("/clients", "{not json"),
            post("/clients", client),
            post(
                "/clients/" + UUID.randomUUID() + "/documents",
                "{\"title\": \"t\", \"content\": \"c\"}"))) {
      Map<String, Object> keys = JsonPath.read(body.getResponse().getContentAsString(), "$");
      assertThat(problem).as(keys.toString()).containsAll(keys.keySet());
    }
  }

  @Test
  void acceptsTheRequestExamplesAsTheyAreShown() throws UnsupportedEncodingException {
    TestDatabase.empty(jdbc);
    // Swagger UI's "Try it out" sends these bodies; the document's enrichment has no recording.
    openAi.useDeterministic();
    var docs = apiDocs();

    var client = post("/clients", requestExample(docs, "/clients"));
    assertThat(client).hasStatus(HttpStatus.CREATED);
    String id = JsonPath.read(client.getResponse().getContentAsString(), "$.id");
    assertThat(
            post("/clients/" + id + "/documents", requestExample(docs, "/clients/{id}/documents")))
        .hasStatus(HttpStatus.CREATED);
  }

  private static String requestExample(String docs, String path) {
    Map<String, Map<String, Object>> examples =
        JsonPath.read(
            docs, "$.paths['" + path + "'].post.requestBody.content['application/json'].examples");
    assertThat(examples).as(path).hasSize(1);
    return JSON.writeValueAsString(examples.values().iterator().next().get("value"));
  }

  private MvcTestResult post(String path, String body) {
    return mvc.post().uri(path).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
  }

  @Test
  void namesAndDescribesTheApi() {
    var docs = apiDocs();

    assertThat(JsonPath.<String>read(docs, "$.info.title"))
        .isEqualTo("Client and document search API");
    assertThat(JsonPath.<String>read(docs, "$.info.description")).contains("/search");
    assertThat(JsonPath.<String>read(docs, "$.info.version")).isEqualTo("1.0.0");
  }

  private String apiDocs() {
    var result = mvc.get().uri("/v3/api-docs").exchange();
    assertThat(result).hasStatusOk();
    try {
      return result.getResponse().getContentAsString();
    } catch (UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }

  private static List<String> properties(String docs, String schema) {
    // A schema springdoc composes with allOf keeps its own properties in the second part.
    Map<String, Object> direct = JsonPath.read(docs, "$.components.schemas." + schema);
    String path =
        direct.containsKey("properties")
            ? "$.components.schemas." + schema + ".properties"
            : "$.components.schemas." + schema + ".allOf[?(@.properties)].properties";
    Object found = JsonPath.read(docs, path);
    @SuppressWarnings("unchecked")
    Map<String, Object> map =
        found instanceof List<?> list
            ? (Map<String, Object>) list.get(0)
            : (Map<String, Object>) found;
    return List.copyOf(map.keySet());
  }
}
