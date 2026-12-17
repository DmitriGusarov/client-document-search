package com.nevis.searchservice.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.nevis.searchservice.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * DemoStartupCheckTest registers the check directly; this proves the real application picks it up
 * under the demo profile, so dropping @Component or moving the class cannot switch it off silently.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(
    properties = {"app.security.access-key=demo-key", "spring.ai.openai.api-key=sk-real-looking"})
@ActiveProfiles("demo")
class DemoProfileWiringTest {

  @Autowired private ApplicationContext context;

  @Test
  void runsTheDemoStartupCheckWhenTheDemoProfileIsActive() {
    assertThat(context.getBeansOfType(DemoStartupCheck.class)).hasSize(1);
  }
}
