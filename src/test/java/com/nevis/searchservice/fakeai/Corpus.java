package com.nevis.searchservice.fakeai;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/**
 * src/test/resources/fixtures/corpus.json: the clients, documents and queries that tests, the
 * recorder and the scripts share. Client fields use the API's JSON names.
 */
public record Corpus(List<Client> clients, List<String> queries) {

  public record Client(
      String firstName,
      String lastName,
      String email,
      String description,
      List<String> socialLinks,
      List<Document> documents) {}

  public record Document(String title, String content) {}

  private static final JsonMapper JSON =
      JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();

  public static Corpus read(Path file) throws IOException {
    return JSON.readValue(Files.readString(file), Corpus.class);
  }

  public List<Document> documents() {
    return clients.stream().flatMap(client -> client.documents().stream()).toList();
  }
}
