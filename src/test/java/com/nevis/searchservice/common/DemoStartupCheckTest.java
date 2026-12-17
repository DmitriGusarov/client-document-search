package com.nevis.searchservice.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ContextConsumer;
import org.springframework.core.env.MapPropertySource;

class DemoStartupCheckTest {

  private static final String ACCESS_KEY = "app.security.access-key";
  private static final String OPENAI_KEY = "spring.ai.openai.api-key";

  @ParameterizedTest(name = "access key [{0}]")
  @ValueSource(strings = {"", "   "})
  void refusesToStartTheDemoWithoutAnAccessKey(String accessKey) {
    demo(Map.of(ACCESS_KEY, accessKey, OPENAI_KEY, "sk-real-looking"), failsMentioning(ACCESS_KEY));
  }

  @Test
  void refusesToStartTheDemoWhenTheAccessKeyIsNotSetAtAll() {
    demo(Map.of(OPENAI_KEY, "sk-real-looking"), failsMentioning(ACCESS_KEY));
  }

  @ParameterizedTest(name = "OpenAI key [{0}]")
  @ValueSource(strings = {"", "   ", "not-set"})
  void refusesToStartTheDemoWithoutARealOpenAiKey(String openAiKey) {
    demo(Map.of(ACCESS_KEY, "demo-key", OPENAI_KEY, openAiKey), failsMentioning("OPENAI_API_KEY"));
  }

  @Test
  void refusesToStartTheDemoWhenTheOpenAiKeyIsNotSetAtAll() {
    demo(Map.of(ACCESS_KEY, "demo-key"), failsMentioning("OPENAI_API_KEY"));
  }

  @Test
  void startsTheDemoWithBothKeys() {
    demo(
        Map.of(ACCESS_KEY, "demo-key", OPENAI_KEY, "sk-real-looking"),
        context -> assertThat(context).hasNotFailed());
  }

  @Test
  void startsWithoutKeysOutsideTheDemoProfile() {
    start(Map.of(), context -> assertThat(context).hasNotFailed());
  }

  private static ContextConsumer<AssertableApplicationContext> failsMentioning(String text) {
    return context ->
        assertThat(context).hasFailed().getFailure().rootCause().hasMessageContaining(text);
  }

  private static void demo(
      Map<String, Object> properties, ContextConsumer<AssertableApplicationContext> assertions) {
    var withProfile = new HashMap<>(properties);
    withProfile.put("spring.profiles.active", "demo");
    start(withProfile, assertions);
  }

  /** A MapPropertySource keeps values as given; withPropertyValues would trim " " to "". */
  private static void start(
      Map<String, Object> properties, ContextConsumer<AssertableApplicationContext> assertions) {
    new ApplicationContextRunner()
        .withInitializer(
            context ->
                context
                    .getEnvironment()
                    .getPropertySources()
                    .addFirst(new MapPropertySource("test", properties)))
        .withUserConfiguration(DemoStartupCheck.class)
        .run(assertions);
  }
}
