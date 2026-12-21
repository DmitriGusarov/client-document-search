package com.nevis.searchservice.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * An exception no handler expects, such as a database error, still answers as a problem detail. No
 * Spring context: the real advice in front of one controller that fails.
 */
@ExtendWith(OutputCaptureExtension.class)
class UnexpectedErrorTest {

  private final MockMvcTester mvc =
      MockMvcTester.of(
          List.of(new FailingController()),
          builder -> builder.setControllerAdvice(new ApiExceptionHandler()).build());

  @Test
  void returns500ProblemWithoutTheExceptionsMessageAndLogsTheException(CapturedOutput output)
      throws UnsupportedEncodingException {
    var result = mvc.get().uri("/fails").exchange();

    assertThat(result)
        .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(500);
    assertThat(result)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("The request failed on the server.");
    assertThat(result.getResponse().getContentAsString()).doesNotContain("secret-internals");
    assertThat(output).contains("Unexpected error on GET /fails").contains("secret-internals");
  }

  @RestController
  static class FailingController {

    @GetMapping("/fails")
    String fails() {
      throw new IllegalStateException("secret-internals");
    }
  }
}
