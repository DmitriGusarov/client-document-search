package com.nevis.searchservice.client.repository;

import com.nevis.searchservice.client.Client;
import com.nevis.searchservice.client.ClientMatch;
import com.nevis.searchservice.client.NewClient;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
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
   * Clients for which every pattern matches at least one field, ordered by last name, first name,
   * id. The patterns are LIKE patterns with backslash as the escape character.
   */
  public List<ClientMatch> search(List<String> patterns, int limit) {
    return jdbc.sql(
            """
            SELECT c.id, c.first_name, c.last_name, c.email, c.description, c.social_links,
                   array_remove(ARRAY[
                     CASE WHEN m.first_name THEN 'first_name' END,
                     CASE WHEN m.last_name THEN 'last_name' END,
                     CASE WHEN m.email THEN 'email' END,
                     CASE WHEN m.description THEN 'description' END
                   ], NULL) AS matched_fields
            FROM clients c
            -- Each field is compared with each word once: "any word" for matched_fields,
            -- "every word matches some field" for the filter.
            CROSS JOIN LATERAL (
              SELECT bool_or(f) AS first_name, bool_or(l) AS last_name, bool_or(e) AS email,
                     bool_or(d) AS description, bool_and(f OR l OR e OR d) AS every_word
              FROM (
                SELECT c.first_name ILIKE pattern ESCAPE '\\' AS f,
                       c.last_name ILIKE pattern ESCAPE '\\' AS l,
                       c.email ILIKE pattern ESCAPE '\\' AS e,
                       -- coalesce: a NULL description would make the OR NULL, not false.
                       coalesce(c.description, '') ILIKE pattern ESCAPE '\\' AS d
                FROM unnest(?::text[]) AS pattern
              ) per_word
            ) m
            WHERE m.every_word
            ORDER BY c.last_name, c.first_name, c.id
            LIMIT ?
            """)
        .params(patterns.toArray(String[]::new), limit)
        .query(
            (rs, rowNum) ->
                new ClientMatch(
                    toClient(rs, rowNum),
                    List.of((String[]) rs.getArray("matched_fields").getArray())))
        .list();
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
