package com.nevis.searchservice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

/**
 * A blank key reaches the app outside compose, for example {@code ./gradlew bootRun} with {@code
 * OPENAI_API_KEY=} exported. The app must still start (ARCHITECTURE.md, "Running without an OpenAI
 * key").
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.ai.openai.api-key=")
class BlankOpenAiKeyStartupTest {

  @Autowired private Environment environment;

  @Test
  void contextStartsWithBlankKey() {
    assertThat(environment.getProperty("spring.ai.openai.api-key")).isEmpty();
  }
}
