package com.nevis.searchservice.common;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.ServletException;
import java.io.IOException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Compose passes an empty APP_SECURITY_ACCESS_KEY when none is set; a blank key must leave the API
 * open instead of locking every request.
 */
class AccessKeyFilterBlankKeyTest {

  @ParameterizedTest(name = "configured key [{0}]")
  @ValueSource(strings = {"", "   "})
  void passesARequestWithoutAHeaderWhenTheConfiguredKeyIsBlank(String configuredKey)
      throws ServletException, IOException {
    var request = new MockHttpServletRequest("POST", "/clients");
    request.setServletPath("/clients");
    var response = new MockHttpServletResponse();
    var chain = new MockFilterChain();

    new AccessKeyFilter(configuredKey).doFilter(request, response, chain);

    assertThat(chain.getRequest()).isSameAs(request);
    assertThat(response.getStatus()).isEqualTo(200);
  }
}
