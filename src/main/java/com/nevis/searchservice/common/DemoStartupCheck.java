package com.nevis.searchservice.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * The demo runs on a public address, so it must not start open or without a working model
 * (ARCHITECTURE.md, "Hot spots").
 */
@Component
@Profile("demo")
class DemoStartupCheck {

  DemoStartupCheck(
      @Value("${app.security.access-key:}") String accessKey,
      @Value("${spring.ai.openai.api-key:}") String openAiKey) {
    if (accessKey.isBlank()) {
      throw new IllegalStateException(
          "The demo profile needs app.security.access-key (APP_SECURITY_ACCESS_KEY); without it"
              + " the API would be open on a public address.");
    }
    if (openAiKey.isBlank() || openAiKey.strip().equals("not-set")) {
      throw new IllegalStateException(
          "The demo profile needs a real OpenAI key in OPENAI_API_KEY; without it document"
              + " creation returns 503.");
    }
  }
}
