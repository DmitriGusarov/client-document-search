package com.nevis.searchservice.client.repository;

import com.nevis.searchservice.client.Client;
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
