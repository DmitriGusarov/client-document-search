package com.nevis.searchservice.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import java.io.UnsupportedEncodingException;
import java.sql.Array;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class CreateClientTest {

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;

  @BeforeEach
  void emptyDatabase() {
    TestDatabase.empty(jdbc);
  }

  @Test
  void returns201WithEveryFieldWhenAllFieldsAreSent() throws UnsupportedEncodingException {
    var result =
        post(
            """
            {"first_name": "Zoë", "last_name": "O'Brien",
             "email": "John.Doe@NevisWealth.com",
             "description": "Prefers calls in the morning",
             "social_links": ["https://linkedin.com/in/zoe"]}
            """);

    assertThat(result).hasStatus(HttpStatus.CREATED).hasContentType(MediaType.APPLICATION_JSON);
    assertThat(result).doesNotContainHeader("Location");
    var json = assertThat(result).bodyJson();
    json.extractingPath("$.first_name").isEqualTo("Zoë");
    json.extractingPath("$.last_name").isEqualTo("O'Brien");
    json.extractingPath("$.email").isEqualTo("John.Doe@NevisWealth.com");
    json.extractingPath("$.description").isEqualTo("Prefers calls in the morning");
    json.extractingPath("$.social_links").asArray().containsExactly("https://linkedin.com/in/zoe");
    UUID id = UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
    assertThat(rows())
        .containsExactly(
            new Row(
                id,
                "Zoë",
                "O'Brien",
                "John.Doe@NevisWealth.com",
                "Prefers calls in the morning",
                List.of("https://linkedin.com/in/zoe")));
  }

  @Test
  void returns201WithNullDescriptionAndEmptyLinksWhenOnlyRequiredFieldsAreSent() {
    var result = post("{\"first_name\": \"A\", \"last_name\": \"B\", \"email\": \"a@b.com\"}");

    assertThat(result).hasStatus(HttpStatus.CREATED);
    var json = assertThat(result).bodyJson();
    json.extractingPath("$.description").isNull();
    json.extractingPath("$.social_links").asArray().isEmpty();
    assertThat(rows())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.firstName()).isEqualTo("A");
              assertThat(row.lastName()).isEqualTo("B");
              assertThat(row.description()).isNull();
              assertThat(row.socialLinks()).isEmpty();
            });
  }

  @Test
  void storesEmptyLinksWhenSocialLinksIsNull() {
    var result =
        post(
            "{\"first_name\": \"A\", \"last_name\": \"B\", \"email\": \"a@b.com\","
                + " \"social_links\": null}");

    assertThat(result).hasStatus(HttpStatus.CREATED);
    assertThat(result).bodyJson().extractingPath("$.social_links").asArray().isEmpty();
    assertThat(rows()).singleElement().extracting(Row::socialLinks).isEqualTo(List.of());
  }

  static Stream<Arguments> invalidFields() {
    return Stream.of(
        Arguments.of("first_name", "{\"last_name\": \"B\", \"email\": \"a@b.com\"}"),
        Arguments.of(
            "first_name", "{\"first_name\": \"\", \"last_name\": \"B\", \"email\": \"a@b.com\"}"),
        Arguments.of(
            "first_name",
            "{\"first_name\": \"   \", \"last_name\": \"B\", \"email\": \"a@b.com\"}"),
        Arguments.of("last_name", "{\"first_name\": \"A\", \"email\": \"a@b.com\"}"),
        Arguments.of(
            "last_name", "{\"first_name\": \"A\", \"last_name\": \"\", \"email\": \"a@b.com\"}"),
        Arguments.of(
            "last_name", "{\"first_name\": \"A\", \"last_name\": \"   \", \"email\": \"a@b.com\"}"),
        Arguments.of("email", "{\"first_name\": \"A\", \"last_name\": \"B\"}"),
        Arguments.of("email", "{\"first_name\": \"A\", \"last_name\": \"B\", \"email\": \"\"}"),
        Arguments.of(
            "email", "{\"first_name\": \"A\", \"last_name\": \"B\", \"email\": \"not-an-email\"}"),
        Arguments.of("social_links[0]", withLinks("[null]")),
        Arguments.of("social_links[0]", withLinks("[\"\"]")),
        Arguments.of("social_links[0]", withLinks("[\"  \"]")));
  }

  @ParameterizedTest(name = "{0}: {1}")
  @MethodSource("invalidFields")
  void returns400NamingTheFieldAndWritesNothingWhenAFieldIsInvalid(String field, String body) {
    var result = post(body);

    assertProblem(result, HttpStatus.BAD_REQUEST);
    assertThat(result)
        .bodyJson()
        .extractingPath("$.errors[*].field")
        .asArray()
        .containsExactly(field);
    assertThat(rows()).isEmpty();
  }

  @ParameterizedTest(name = "body: [{0}]")
  @ValueSource(strings = {"{\"first_name\": \"A\",", ""})
  void returns400WhenTheBodyIsNotJson(String body) {
    var result = post(body);

    assertProblem(result, HttpStatus.BAD_REQUEST);
    assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Failed to read request");
    assertThat(rows()).isEmpty();
  }

  @Test
  void returns409AndKeepsTheFirstClientWhenTheEmailIsTaken() {
    assertThat(post(client("A", "john.doe@neviswealth.com"))).hasStatus(HttpStatus.CREATED);

    var result = post(client("Other", "john.doe@neviswealth.com"));

    assertProblem(result, HttpStatus.CONFLICT);
    assertThat(rows()).extracting(Row::firstName).containsExactly("A");
  }

  @Test
  void returns409AndKeepsTheStoredClientWhenTheEmailDiffersOnlyInLetterCase() {
    assertThat(post(client("A", "john.doe@neviswealth.com"))).hasStatus(HttpStatus.CREATED);

    var result = post(client("Other", "John.Doe@NEVISWEALTH.com"));

    assertProblem(result, HttpStatus.CONFLICT);
    assertThat(rows())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.firstName()).isEqualTo("A");
              assertThat(row.email()).isEqualTo("john.doe@neviswealth.com");
            });
  }

  @Test
  void createsBothClientsWhenOnlyTheNamesAreEqual() {
    assertThat(post(client("A", "first@neviswealth.com"))).hasStatus(HttpStatus.CREATED);
    assertThat(post(client("A", "second@neviswealth.com"))).hasStatus(HttpStatus.CREATED);

    assertThat(rows()).hasSize(2);
  }

  private record Row(
      UUID id,
      String firstName,
      String lastName,
      String email,
      String description,
      List<String> socialLinks) {}

  private static String client(String firstName, String email) {
    return "{\"first_name\": \"%s\", \"last_name\": \"B\", \"email\": \"%s\"}"
        .formatted(firstName, email);
  }

  private static String withLinks(String links) {
    return "{\"first_name\": \"A\", \"last_name\": \"B\", \"email\": \"a@b.com\","
        + " \"social_links\": "
        + links
        + "}";
  }

  private MvcTestResult post(String body) {
    return mvc.post()
        .uri("/clients")
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  private static void assertProblem(MvcTestResult result, HttpStatus status) {
    assertThat(result).hasStatus(status).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(status.value());
  }

  private List<Row> rows() {
    return jdbc.sql(
            "SELECT id, first_name, last_name, email, description, social_links FROM clients"
                + " ORDER BY email")
        .query(
            (rs, rowNum) ->
                new Row(
                    rs.getObject("id", UUID.class),
                    rs.getString("first_name"),
                    rs.getString("last_name"),
                    rs.getString("email"),
                    rs.getString("description"),
                    links(rs.getArray("social_links"))))
        .list();
  }

  private static List<String> links(Array array) throws SQLException {
    return Arrays.asList((String[]) array.getArray());
  }
}
