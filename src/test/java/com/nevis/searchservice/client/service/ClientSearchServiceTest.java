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

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource(
      delimiterString = "=>",
      textBlock =
          """
          ann => (^|[^[:alnum:]])ann
          c++ => (^|[^[:alnum:]])c\\+\\+
          a.b => (^|[^[:alnum:]])a\\.b
          (x) => (^|[^[:alnum:]])\\(x\\)
          [a]{2} => (^|[^[:alnum:]])\\[a\\]\\{2\\}
          ^a$|b?* => (^|[^[:alnum:]])\\^a\\$\\|b\\?\\*
          \\d => (^|[^[:alnum:]])\\\\d
          """)
  void escapesEveryRegularExpressionCharacterInTheWordStartPattern(String word, String pattern) {
    assertThat(ClientSearchService.wordStartPattern(word)).isEqualTo(pattern);
  }

  @Test
  void splitsOnRunsOfSpacesAndTabsIgnoringTheEnds() {
    assertThat(ClientSearchService.words("  John \t\t NevisWealth  "))
        .containsExactly("John", "NevisWealth");
  }

  /** The review's finding 15: strip() and the blank check already treat these as spaces. */
  @Test
  void splitsOnUnicodeSpacesToo() {
    assertThat(ClientSearchService.words("\u2003John\u2003\u2009Doe\u3000"))
        .containsExactly("John", "Doe");
  }
}
