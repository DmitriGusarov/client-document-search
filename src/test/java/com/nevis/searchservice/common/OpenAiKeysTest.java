package com.nevis.searchservice.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class OpenAiKeysTest {

  @ParameterizedTest(name = "[{0}]")
  @NullSource
  @ValueSource(strings = {"", "   ", "not-set", " not-set "})
  void treatsBlankAndThePlaceholderAsNoKey(String key) {
    assertThat(OpenAiKeys.isUsable(key)).isFalse();
  }

  @ParameterizedTest(name = "[{0}]")
  @ValueSource(strings = {"test", "sk-real-looking", "not-set-but-longer"})
  void acceptsAnyOtherValue(String key) {
    assertThat(OpenAiKeys.isUsable(key)).isTrue();
  }
}
