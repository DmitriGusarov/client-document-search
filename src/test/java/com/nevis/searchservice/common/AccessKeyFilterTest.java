package com.nevis.searchservice.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.nevis.searchservice.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "app.security.access-key=" + AccessKeyFilterTest.KEY)
@AutoConfigureMockMvc
class AccessKeyFilterTest {

  static final String KEY = "demo-key-7f3a";
  private static final String CLIENT =
      "{\"first_name\": \"A\", \"last_name\": \"B\", \"email\": \"a@b.com\"}";

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;
  @LocalServerPort private int port;

  @BeforeEach
  void emptyClients() {
    jdbc.sql("DELETE FROM clients").update();
  }

  @Test
  void returns401WithoutWritingWhenTheHeaderIsMissing() {
    assertUnauthorized(postClient(null, null));
    assertThat(clientCount()).isZero();
  }

  @ParameterizedTest(name = "X-API-Key: [{0}]")
  @ValueSource(strings = {"wrong-key", "demo-key-7f3", KEY + " ", "DEMO-KEY-7F3A", ""})
  void returns401WhenTheKeyIsNotExactlyTheConfiguredOne(String value) {
    var result = postClient(AccessKeyFilter.HEADER, value);

    assertUnauthorized(result);
    if (!value.isBlank()) {
      assertThat(result).bodyText().doesNotContain(value);
    }
    assertThat(clientCount()).isZero();
  }

  @Test
  void createsTheClientWhenTheKeyIsRight() {
    assertThat(postClient(AccessKeyFilter.HEADER, KEY)).hasStatus(HttpStatus.CREATED);
    assertThat(clientCount()).isOne();
  }

  /** Header names are case-insensitive in HTTP; a real server shows how it passes them on. */
  @Test
  void createsTheClientWhenTheHeaderNameIsInLowerCase() throws IOException, InterruptedException {
    assertThat(httpPost("/clients", "x-api-key", KEY).statusCode()).isEqualTo(201);
    assertThat(clientCount()).isOne();
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(
      strings = {
        "/actuator/health",
        "/actuator/health/liveness",
        "/v3/api-docs",
        "/swagger-ui/index.html"
      })
  void answersExemptPathsWithoutAKey(String path) {
    assertThat(mvc.get().uri(path)).hasStatus(HttpStatus.OK);
  }

  @Test
  void redirectsTheSwaggerUiShortcutWithoutAKey() {
    var result = mvc.get().uri("/swagger-ui.html").exchange();

    assertThat(result).hasStatus3xxRedirection();
    assertThat(result.getResponse().getHeader("Location")).contains("/swagger-ui/");
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"/actuator/healthx", "/actuator/info", "/no-such-path"})
  void returns401ForOtherPathsWithoutAKey(String path) {
    assertUnauthorized(mvc.get().uri(path).exchange());
  }

  /** MockMvc does not normalize paths; only a real server shows a traversal bypass. */
  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"/swagger-ui/../clients", "/actuator/health/../../clients"})
  void returns401WhenATraversalStartsWithAnExemptPath(String path)
      throws IOException, InterruptedException {
    var response = httpPost(path, null, null);

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValue(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    assertThat(clientCount()).isZero();
  }

  @Test
  void returns400NotThe401WhenTheKeyIsRightAndTheBodyIsMalformed() {
    var result =
        mvc.post()
            .uri("/clients")
            .header(AccessKeyFilter.HEADER, KEY)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"first_name\":")
            .exchange();

    assertThat(result)
        .hasStatus(HttpStatus.BAD_REQUEST)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Failed to read request");
  }

  private MvcTestResult postClient(String headerName, String value) {
    var request =
        mvc.post().uri("/clients").contentType(MediaType.APPLICATION_JSON).content(CLIENT);
    if (headerName != null) {
      request = request.header(headerName, value);
    }
    return request.exchange();
  }

  /** Posts a valid client through a real server, which normalizes the path. */
  private HttpResponse<String> httpPost(String path, String headerName, String value)
      throws IOException, InterruptedException {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(CLIENT));
    if (headerName != null) {
      request.header(headerName, value);
    }
    try (var client = HttpClient.newHttpClient()) {
      return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
  }

  private static void assertUnauthorized(MvcTestResult result) {
    assertThat(result)
        .hasStatus(HttpStatus.UNAUTHORIZED)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(401);
    assertThat(result).bodyText().doesNotContain(KEY);
  }

  private int clientCount() {
    return jdbc.sql("SELECT count(*) FROM clients").query(Integer.class).single();
  }
}
