package com.nevis.searchservice.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.nevis.searchservice.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;

/**
 * MockMvc decodes the query string itself, without Tomcat, so only a real server shows this error.
 * The same annotations as AccessKeyFilterTest, so this reuses its cached context and container.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "app.security.access-key=" + AccessKeyFilterTest.KEY)
@AutoConfigureMockMvc
class MalformedQueryStringTest {

  @LocalServerPort private int port;

  @Test
  void returns400ProblemWhenTheQueryStringIsNotValidUtf8()
      throws IOException, InterruptedException {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/search?q=%ff"))
            .header(AccessKeyFilter.HEADER, AccessKeyFilterTest.KEY)
            .build();

    try (var client = HttpClient.newHttpClient()) {
      var response = client.send(request, HttpResponse.BodyHandlers.ofString());

      assertThat(response.statusCode()).isEqualTo(400);
      assertThat(response.headers().firstValue("Content-Type"))
          .hasValue(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
      assertThat(response.body()).contains("The request parameters cannot be read.");
    }
  }
}
