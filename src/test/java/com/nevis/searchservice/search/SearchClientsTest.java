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
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
  @Autowired private DocumentRepository documents;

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

  /** DECISIONS.md, "Client search is ranked and paged". */
  @Test
  void ordersExactMatchesFirstThenWordStartsThenSubstringsThenByName() {
    TestDatabase.empty(jdbc);
    String joann = insert("Joann", "Able", "joann@x.com", null, new String[] {}).toString();
    String annabel = insert("Annabel", "Zed", "annabel@x.com", null, new String[] {}).toString();
    String annZulu = insert("Ann", "Zulu", "ann.z@x.com", null, new String[] {}).toString();
    String annAlpha = insert("Ann", "Alpha", "ann.a@x.com", null, new String[] {}).toString();

    assertThat(ids(search("ANN"))).containsExactly(annAlpha, annZulu, annabel, joann);
  }

  @Test
  void ordersByTheSumOfEachWordsMatchKind() {
    TestDatabase.empty(jdbc);
    // "ann" exact + "z" at a word start beats "ann" and "z" both at word starts.
    String annabel = insert("Annabel", "Zed", "annabel@x.com", null, new String[] {}).toString();
    String ann = insert("Ann", "Zulu", "ann@x.com", null, new String[] {}).toString();

    assertThat(ids(search("z ann"))).containsExactly(ann, annabel);
  }

  @Test
  void ranksByEveryWordNotOnlyByTheBestMatchingOne() {
    TestDatabase.empty(jdbc);
    // "ann" equals both first names, so only "zu", inside a word or at its start, separates them.
    String azure = insert("Ann", "Azure", "ann.a@x.com", null, new String[] {}).toString();
    String zulu = insert("Ann", "Zulu", "ann.z@x.com", null, new String[] {}).toString();

    assertThat(ids(search("ann zu"))).containsExactly(zulu, azure);
  }

  @Test
  void ranksAFullEmailAsAnExactMatch() {
    TestDatabase.empty(jdbc);
    // The decoy, first by name, has the email at a word start of its description.
    String decoy =
        insert("Abe", "Abe", "abe@x.com", "john@x.com is his brother", new String[] {}).toString();
    String owner = insert("John", "Zed", "john@x.com", null, new String[] {}).toString();

    assertThat(ids(search("john@x.com"))).containsExactly(owner, decoy);
  }

  /** The case DECISIONS.md names: the email's domain starts a word after the "@". */
  @Test
  void ranksAnEmailDomainAsAWordStart() {
    TestDatabase.empty(jdbc);
    String inside =
        insert("Abe", "Abe", "abe@oldneviswealth.com", null, new String[] {}).toString();
    String wordStart =
        insert("John", "Zed", "john@neviswealth.com", null, new String[] {}).toString();

    assertThat(ids(search("NevisWealth"))).containsExactly(wordStart, inside);
  }

  /**
   * Each word with regular expression characters starts a word in one client and sits inside a word
   * in the other, which sorts first by name. The decoy text before it matches the word read as an
   * unescaped regular expression at a word start, so a missing escape would rank both as word
   * starts and put the decoy first (or fail on an invalid expression).
   */
  @ParameterizedTest(name = "q = {0}")
  @CsvSource(
      delimiterString = "=>",
      textBlock =
          """
          c++ => c
          (mostly => mostly
          [x] => x
          a.b => axb
          \\d => 7
          """)
  void ranksAWordWithRegularExpressionCharactersLiterally(String q, String decoy) {
    TestDatabase.empty(jdbc);
    String wordStart = insert("Zed", "Zed", "z@x.com", "see " + q, new String[] {}).toString();
    String inside = insert("Abe", "Abe", "a@x.com", decoy + " zz" + q, new String[] {}).toString();

    assertThat(ids(search(q))).containsExactly(wordStart, inside);
  }

  @ParameterizedTest(name = "{0} matching, offset {1}")
  @CsvSource({
    "21, 0, 10, 10",
    "21, 10, 10, 20",
    "21, 20, 1, ",
    "21, 21, 0, ",
    "20, 10, 10, ",
    "19, 10, 9, "
  })
  void pagesTheClientsWithTheTotalAndALinkToTheNextPage(
      int matching, int offset, int onPage, Integer nextOffset) {
    TestDatabase.empty(jdbc);
    List<String> expected = insertMatching(matching);

    var result = search("capped", offset);

    assertThat(ids(result)).containsExactlyElementsOf(expected.subList(offset, offset + onPage));
    assertThat(result).hasHeader("X-Total-Clients", String.valueOf(matching));
    if (nextOffset == null) {
      assertThat(result).doesNotContainHeader("Link");
    } else {
      assertThat(result)
          .hasHeader("Link", "</search?q=capped&client_offset=" + nextOffset + ">; rel=\"next\"");
    }
  }

  @Test
  void listsDocumentsOnTheFirstPageOnlyAndSkipsTheModelOnLaterPages() {
    TestDatabase.empty(jdbc);
    insertMatching(11);
    documents.insert(
        new NewDocument(
            TestDatabase.insertClient(jdbc), "Note", "A capped fee.", null, null, List.of()),
        List.of(
            new NewChunk("content", 0, "A capped fee.", FakeOpenAi.vectorFor("A capped fee."))));

    assertThat(types(search("capped", 0))).contains("client", "document");
    assertThat(openAi.calls()).isEqualTo(1);

    assertThat(types(search("capped", 10))).containsExactly("client");
    assertThat(openAi.calls()).isEqualTo(1);
  }

  @Test
  void acceptsAClientOffsetFromZeroTo1000AndReturnsAnEmptyPagePastTheTotal() {
    TestDatabase.empty(jdbc);
    String john = insert("John", "Doe", "john@x.com", null, new String[] {}).toString();

    var first = search("john", 0);
    assertThat(ids(first)).containsExactly(john);
    assertThat(first).hasHeader("X-Total-Clients", "1").doesNotContainHeader("Link");

    var last = search("john", 1000);
    assertThat(ids(last)).isEmpty();
    assertThat(last).hasHeader("X-Total-Clients", "1").doesNotContainHeader("Link");
  }

  @Test
  void followsTheNextLinkForAQueryWithReservedCharacters() {
    TestDatabase.empty(jdbc);
    // A "+" read back as a space would search for "c x&y", which this 12th client also matches.
    insert("Only", "C", "only@x.com", "c x&y", new String[] {});
    List<String> expected = new ArrayList<>();
    for (int i = 0; i < 11; i++) {
      expected.add(
          insert("First", "Last" + (char) ('A' + i), "r" + i + "@x.com", "c++ x&y", new String[] {})
              .toString());
    }

    var first = search("c++ x&y", 0);
    assertThat(first).hasHeader("X-Total-Clients", "11");
    // Every reserved character percent-encoded: a server reads a bare "+" as a space. MockMvc does
    // not, so following the link below would not show that on its own.
    assertThat(first)
        .hasHeader("Link", "</search?q=c%2B%2B%20x%26y&client_offset=10>; rel=\"next\"");
    String link = first.getResponse().getHeader("Link");

    openAi.useDeterministic();
    var second = mvc.get().uri(URI.create(link.substring(1, link.indexOf('>')))).exchange();
    assertThat(ids(second)).containsExactly(expected.get(10));
    assertThat(second).hasHeader("X-Total-Clients", "11");
  }

  @ParameterizedTest(name = "offset {0}")
  @CsvSource({"990, 1000", "1000, "})
  void offersNoNextPageBeyondTheLargestOffset(int offset, Integer nextOffset) {
    TestDatabase.empty(jdbc);
    jdbc.sql(
            "INSERT INTO clients (first_name, last_name, email)"
                + " SELECT 'Many', 'Client', 'many' || n || '@x.com' FROM generate_series(1, 1011) n")
        .update();

    var result = search("many", offset);

    assertThat(ids(result)).hasSize(10);
    assertThat(result).hasHeader("X-Total-Clients", "1011");
    if (nextOffset == null) {
      assertThat(result).doesNotContainHeader("Link");
    } else {
      assertThat(result)
          .hasHeader("Link", "</search?q=many&client_offset=" + nextOffset + ">; rel=\"next\"");
    }
  }

  @ParameterizedTest(name = "client_offset = {0}")
  @ValueSource(ints = {-1, 1001})
  void returns400WhenTheClientOffsetIsOutside0To1000(int offset) {
    assertProblem400(search("john", offset));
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
    return search(mvc.get().uri("/search").queryParam("q", q));
  }

  private MvcTestResult search(String q, int clientOffset) {
    return search(
        mvc.get()
            .uri("/search")
            .queryParam("q", q)
            .queryParam("client_offset", String.valueOf(clientOffset)));
  }

  private MvcTestResult search(MockMvcTester.MockMvcRequestBuilder request) {
    openAi.useDeterministic();
    var result = request.exchange();
    // The query was embedded: the semantic leg ran and found nothing, rather than being skipped.
    assertThat(result).doesNotContainHeader("X-Search-Mode");
    return result;
  }

  private static List<String> types(MvcTestResult result) {
    return list(result, "$[*].type");
  }

  private static List<String> ids(MvcTestResult result) {
    return list(result, "$[*].id");
  }

  private static List<String> list(MvcTestResult result, String path) {
    assertThat(result).hasStatus(HttpStatus.OK);
    try {
      return JsonPath.read(result.getResponse().getContentAsString(), path);
    } catch (UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }
}
