package com.nevis.searchservice.client.service;

import com.nevis.searchservice.client.ClientPage;
import com.nevis.searchservice.client.repository.ClientRepository;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

/**
 * Lexical client search: every word of the query must match, case-insensitively and as a substring,
 * the first name, last name, email or description. Results are ranked by how each word matched and
 * paged (DECISIONS.md, "Client search is ranked and paged").
 */
@Service
@EnableConfigurationProperties(ClientSearchProperties.class)
public class ClientSearchService {

  private static final Pattern WHITESPACE = Pattern.compile("\\p{javaWhitespace}+");
  private static final Pattern REGEX_SPECIAL = Pattern.compile("[\\\\^$.|?*+()\\[\\]{}]");

  private final ClientRepository clientRepository;
  private final ClientSearchProperties properties;

  ClientSearchService(ClientRepository clientRepository, ClientSearchProperties properties) {
    this.clientRepository = clientRepository;
    this.properties = properties;
  }

  /** q must hold at least one word; the web layer rejects a blank q and a negative offset. */
  public ClientPage search(String q, int offset) {
    List<String> words = words(q);
    return clientRepository.search(
        words,
        words.stream().map(ClientSearchService::containsPattern).toList(),
        words.stream().map(ClientSearchService::wordStartPattern).toList(),
        properties.clientLimit(),
        offset);
  }

  /** The page size. */
  public int pageSize() {
    return properties.clientLimit();
  }

  static List<String> words(String q) {
    return List.of(WHITESPACE.split(q.strip()));
  }

  /**
   * A Postgres regular expression matching the word at the start of the text or after a character
   * that is not a letter or digit, with every special character of the word escaped.
   */
  static String wordStartPattern(String word) {
    return "(^|[^[:alnum:]])" + REGEX_SPECIAL.matcher(word).replaceAll("\\\\$0");
  }

  /** A LIKE pattern matching the word anywhere, with backslash escaped before % and _. */
  static String containsPattern(String word) {
    String escaped = word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    return "%" + escaped + "%";
  }
}
