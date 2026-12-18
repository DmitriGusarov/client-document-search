package com.nevis.searchservice.client.service;

import com.nevis.searchservice.client.ClientMatch;
import com.nevis.searchservice.client.repository.ClientRepository;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

/**
 * Lexical client search: every word of the query must match, case-insensitively and as a substring,
 * the first name, last name, email or description.
 */
@Service
@EnableConfigurationProperties(ClientSearchProperties.class)
public class ClientSearchService {

  private static final Pattern WHITESPACE = Pattern.compile("\\s+");

  private final ClientRepository clientRepository;
  private final ClientSearchProperties properties;

  ClientSearchService(ClientRepository clientRepository, ClientSearchProperties properties) {
    this.clientRepository = clientRepository;
    this.properties = properties;
  }

  /** q must hold at least one word; the web layer rejects a blank q. */
  public List<ClientMatch> search(String q) {
    List<String> patterns = words(q).stream().map(ClientSearchService::containsPattern).toList();
    return clientRepository.search(patterns, properties.clientLimit());
  }

  static List<String> words(String q) {
    return List.of(WHITESPACE.split(q.strip()));
  }

  /** A LIKE pattern matching the word anywhere, with backslash escaped before % and _. */
  static String containsPattern(String word) {
    String escaped = word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    return "%" + escaped + "%";
  }
}
