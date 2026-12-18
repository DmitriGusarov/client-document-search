package com.nevis.searchservice.client.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ClientSearchServiceTest {

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          100%   | %100\\%%
          a_b    | %a\\_b%
          a\\b   | %a\\\\b%
          \\%    | %\\\\\\%%
          plain  | %plain%
          """)
  void escapesBackslashFirstThenPercentAndUnderscore(String word, String pattern) {
    assertThat(ClientSearchService.containsPattern(word)).isEqualTo(pattern);
  }

  @Test
  void splitsOnRunsOfSpacesAndTabsIgnoringTheEnds() {
    assertThat(ClientSearchService.words("  John \t\t NevisWealth  "))
        .containsExactly("John", "NevisWealth");
  }
}
