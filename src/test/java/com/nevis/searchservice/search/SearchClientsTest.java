package com.nevis.searchservice.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SearchClientsTest {

  @Autowired private FakeOpenAi openAi;
  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;

  private UUID john;

  @BeforeEach
  void createClients() {
    TestDatabase.empty(jdbc);
    // No description, so a NULL description must not drop or admit a row.
    john =
        insert(
            "John",
            "Doe",
            "john.doe@neviswealth.com",
            null,
            new String[] {"https://linkedin.com/in/johndoe"});
    insert("Anna", "Smyth", "anna@example.com", "Prefers calls in the morning", new String[] {});
    insert("Bob", "Brown", "x1@example.com", null, new String[] {});
  }

  @Test
  void findsTheClientByTheDomainOfTheirEmailAsATypedHit() {
    var result = search("NevisWealth");

    assertThat(result).hasStatus(HttpStatus.OK).hasContentType(MediaType.APPLICATION_JSON);
    var json = assertThat(result).bodyJson();
    json.extractingPath("$.length()").isEqualTo(1);
    json.extractingPath("$[0].type").isEqualTo("client");
    json.extractingPath("$[0].id").isEqualTo(john.toString());
    json.extractingPath("$[0].first_name").isEqualTo("John");
    json.extractingPath("$[0].last_name").isEqualTo("Doe");
    json.extractingPath("$[0].email").isEqualTo("john.doe@neviswealth.com");
    json.extractingPath("$[0].description").isNull();
    json.extractingPath("$[0].social_links")
        .asArray()
        .containsExactly("https://linkedin.com/in/johndoe");
    json.extractingPath("$[0].matched_fields").asArray().containsExactly("email");
  }

  @Test
  void requiresEveryWordToMatchSomeFieldAndListsTheFieldsAnyWordMatched() {
    var result = search("John NevisWealth");

    assertThat(ids(result)).containsExactly(john.toString());
    assertThat(result)
        .bodyJson()
        .extractingPath("$[0].matched_fields")
        .asArray()
        .containsExactly("first_name", "email");
    // "Smith" matches no one; John has no description, which must not count as a match.
    assertThat(ids(search("John Smith"))).isEmpty();
  }

  @Test
  void findsAClientByFirstNameAloneIgnoringLetterCase() {
    var json = assertThat(search("bob")).bodyJson();

    json.extractingPath("$[*].last_name").asArray().containsExactly("Brown");
    json.extractingPath("$[0].matched_fields").asArray().containsExactly("first_name");
  }

  @Test
  void findsAClientByLastNameAloneIgnoringLetterCase() {
    var json = assertThat(search("smyth")).bodyJson();

    json.extractingPath("$[*].last_name").asArray().containsExactly("Smyth");
    json.extractingPath("$[0].matched_fields").asArray().containsExactly("last_name");
  }

  @Test
  void searchesTheDescriptionIgnoringLetterCase() {
    var result = search("MORNING");

    var json = assertThat(result).bodyJson();
    json.extractingPath("$[*].last_name").asArray().containsExactly("Smyth");
    json.extractingPath("$[0].matched_fields").asArray().containsExactly("description");
  }

  @Test
  void listsEveryMatchedFieldInFieldOrder() {
    assertThat(search("John"))
        .bodyJson()
        .extractingPath("$[0].matched_fields")
        .asArray()
        .containsExactly("first_name", "email");
  }

  @Test
  void matchesPercentUnderscoreAndBackslashLiterally() {
    TestDatabase.empty(jdbc);
    String fifty = insert("Fifty", "Percent", "fifty@x.com", "50% fee", new String[] {}).toString();
    insert("Five", "Hundred", "five@x.com", "500 fee", new String[] {});
    String underscore = insert("Under", "Score", "a_b@x.com", null, new String[] {}).toString();
    insert("Ax", "Bee", "axb@x.com", null, new String[] {});
    String path = insert("Path", "Windows", "path@x.com", "C:\\temp", new String[] {}).toString();
    insert("Temp", "Plain", "temp@x.com", "temp", new String[] {});

    assertThat(ids(search("50%"))).containsExactly(fifty);
    assertThat(ids(search("%"))).containsExactly(fifty);
    assertThat(ids(search("a_b"))).containsExactly(underscore);
    assertThat(ids(search("\\temp"))).containsExactly(path);
  }

  @ParameterizedTest(name = "{0} matching clients")
  @ValueSource(ints = {9, 10, 11})
  void returnsAtMostTenClientsByLastNameFirstNameAndId(int matching) {
    TestDatabase.empty(jdbc);
    List<String> expected = insertMatching(matching);

    assertThat(ids(search("capped")))
        .containsExactlyElementsOf(expected.subList(0, Math.min(matching, 10)));
  }

  @Test
  void returns400WhenQIsMissing() {
    assertProblem400(mvc.get().uri("/search").exchange());
  }

  @ParameterizedTest(name = "q = [{0}]")
  // U+2003 (em space) is whitespace to String.strip() but not to String.trim().
  @ValueSource(strings = {"", "   ", "\t", "\u2003"})
  void returns400WhenQIsBlank(String q) {
    assertProblem400(search(q));
  }

  @Test
  void returns400WhenQContainsNul() {
    assertProblem400(search("john\u0000doe"));
  }

  @ParameterizedTest(name = "q of {0} characters")
  @ValueSource(ints = {499, 500})
  void returns200WhenQIsAtMost500Characters(int length) {
    assertThat(ids(search("j".repeat(length)))).isEmpty();
  }

  @Test
  void returns400WhenQIs501Characters() {
    assertProblem400(search("j".repeat(501)));
  }

  private static void assertProblem400(MvcTestResult result) {
    assertThat(result)
        .hasStatus(HttpStatus.BAD_REQUEST)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(400);
  }

  /**
   * Inserts clients whose descriptions all contain "capped", with names that sort out of insertion
   * order and two clients with equal names, and returns their ids in the expected result order.
   */
  private List<String> insertMatching(int count) {
    record Inserted(String lastName, String firstName, UUID id) {}
    List<Inserted> inserted = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      // Last names run Z to A against insertion order and first names A to Z, so ordering by
      // first name or by insertion gives a different list; clients 0 and 1 share both names.
      String lastName = i < 2 ? "Same" : "Last" + (char) ('Z' - i);
      String firstName = i < 2 ? "Same" : "First" + (char) ('A' + i);
      // The tied pair gets fixed ids, the larger inserted first, so insertion order is not id
      // order.
      UUID id =
          i < 2
              ? insertWithId(TIED_IDS[i], firstName, lastName, "c" + i + "@x.com", "capped client")
              : insert(firstName, lastName, "c" + i + "@x.com", "capped client", new String[] {});
      inserted.add(new Inserted(lastName, firstName, id));
    }
    return inserted.stream()
        .sorted(
            Comparator.comparing(Inserted::lastName)
                .thenComparing(Inserted::firstName)
                .thenComparing(client -> client.id().toString()))
        .map(client -> client.id().toString())
        .toList();
  }

  private static final UUID[] TIED_IDS = {
    UUID.fromString("ffffffff-0000-0000-0000-000000000000"),
    UUID.fromString("00000000-0000-0000-0000-000000000001")
  };

  private UUID insertWithId(
      UUID id, String firstName, String lastName, String email, String description) {
    jdbc.sql(
            "INSERT INTO clients (id, first_name, last_name, email, description) VALUES (?, ?, ?, ?, ?)")
        .params(id, firstName, lastName, email, description)
        .update();
    return id;
  }

  private UUID insert(
      String firstName, String lastName, String email, String description, String[] links) {
    return jdbc.sql(
            """
            INSERT INTO clients (first_name, last_name, email, description, social_links)
            VALUES (?, ?, ?, ?, ?) RETURNING id
            """)
        .params(firstName, lastName, email, description, links)
        .query(UUID.class)
        .single();
  }

  /**
   * Every search also embeds q, and these queries have no recording. With no documents stored the
   * semantic leg finds nothing whatever the vector, so the deterministic one serves.
   */
  private MvcTestResult search(String q) {
    openAi.useDeterministic();
    var result = mvc.get().uri("/search").queryParam("q", q).exchange();
    // The query was embedded: the semantic leg ran and found nothing, rather than being skipped.
    assertThat(result).doesNotContainHeader("X-Search-Mode");
    return result;
  }

  private static List<String> ids(MvcTestResult result) {
    assertThat(result).hasStatus(HttpStatus.OK);
    try {
      return JsonPath.read(result.getResponse().getContentAsString(), "$[*].id");
    } catch (UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }
}
