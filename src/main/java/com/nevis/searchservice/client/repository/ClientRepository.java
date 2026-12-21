package com.nevis.searchservice.client.repository;

import com.nevis.searchservice.client.Client;
import com.nevis.searchservice.client.ClientMatch;
import com.nevis.searchservice.client.ClientPage;
import com.nevis.searchservice.client.NewClient;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ClientRepository {

  private final JdbcClient jdbc;

  ClientRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  // Positional parameters: a named parameter would expand the String[] into a list.
  public Client insert(NewClient client) {
    return jdbc.sql(
            """
            INSERT INTO clients (first_name, last_name, email, description, social_links)
            VALUES (?, ?, ?, ?, ?)
            RETURNING id, first_name, last_name, email, description, social_links
            """)
        .params(
            client.firstName(),
            client.lastName(),
            client.email(),
            client.description(),
            client.socialLinks().toArray(String[]::new))
        .query(ClientRepository::toClient)
        .single();
  }

  public boolean exists(UUID id) {
    return jdbc.sql("SELECT EXISTS (SELECT 1 FROM clients WHERE id = ?)")
        .param(id)
        .query(Boolean.class)
        .single();
  }

  /**
   * One page of the clients for which every word matches at least one field, with the number of
   * such clients. Each word comes as a LIKE pattern (backslash escapes) for the match and as a
   * regular expression for "at a word start". Order: the sum over words of the best match kind (0 a
   * field equals the word, 1 a field has it at a word start, 2 inside a word), then last name,
   * first name, id (DECISIONS.md, "Client search is ranked and paged").
   */
  public ClientPage search(
      List<String> words, List<String> patterns, List<String> wordStarts, int limit, int offset) {
    var rows =
        jdbc.sql(
                """
                WITH matched AS (
                  SELECT c.*, m.score,
                         array_remove(ARRAY[
                           CASE WHEN m.first_name THEN 'first_name' END,
                           CASE WHEN m.last_name THEN 'last_name' END,
                           CASE WHEN m.email THEN 'email' END,
                           CASE WHEN m.description THEN 'description' END
                         ], NULL) AS matched_fields
                  FROM clients c
                  -- Each field is compared with each word once: "any word" for matched_fields,
                  -- "every word matches some field" for the filter, the best kind for the score.
                  CROSS JOIN LATERAL (
                    SELECT bool_or(f) AS first_name, bool_or(l) AS last_name, bool_or(e) AS email,
                           bool_or(d) AS description, bool_and(f OR l OR e OR d) AS every_word,
                           sum(kind) AS score
                    FROM (
                      SELECT c.first_name ILIKE pattern ESCAPE '\\' AS f,
                             c.last_name ILIKE pattern ESCAPE '\\' AS l,
                             c.email ILIKE pattern ESCAPE '\\' AS e,
                             -- coalesce: a NULL description would make the OR NULL, not false.
                             coalesce(c.description, '') ILIKE pattern ESCAPE '\\' AS d,
                             CASE
                               WHEN lower(word) IN (lower(c.first_name), lower(c.last_name),
                                                    lower(c.email), lower(c.description)) THEN 0
                               WHEN c.first_name ~* word_start OR c.last_name ~* word_start
                                    OR c.email ~* word_start
                                    OR coalesce(c.description, '') ~* word_start THEN 1
                               ELSE 2
                             END AS kind
                      FROM unnest(?::text[], ?::text[], ?::text[]) AS w(word, pattern, word_start)
                    ) per_word
                  ) m
                  WHERE m.every_word
                )
                -- One row even for an empty page, so the total always comes back.
                SELECT t.total, p.*
                FROM (SELECT count(*) AS total FROM matched) t
                LEFT JOIN LATERAL (
                  SELECT * FROM matched
                  ORDER BY score, last_name, first_name, id
                  LIMIT ? OFFSET ?
                ) p ON true
                """)
            .params(
                words.toArray(String[]::new),
                patterns.toArray(String[]::new),
                wordStarts.toArray(String[]::new),
                limit,
                offset)
            .query((rs, rowNum) -> new PageRow(rs.getInt("total"), toMatch(rs, rowNum)))
            .list();
    return new ClientPage(
        rows.stream().map(PageRow::match).filter(Objects::nonNull).toList(),
        rows.getFirst().total());
  }

  private record PageRow(int total, ClientMatch match) {}

  /** Null for the empty page's single row, whose client columns are NULL. */
  private static ClientMatch toMatch(ResultSet rs, int rowNum) throws SQLException {
    if (rs.getObject("id") == null) {
      return null;
    }
    return new ClientMatch(
        toClient(rs, rowNum), List.of((String[]) rs.getArray("matched_fields").getArray()));
  }

  private static Client toClient(ResultSet rs, int rowNum) throws SQLException {
    return new Client(
        rs.getObject("id", UUID.class),
        rs.getString("first_name"),
        rs.getString("last_name"),
        rs.getString("email"),
        rs.getString("description"),
        List.of((String[]) rs.getArray("social_links").getArray()));
  }
}
