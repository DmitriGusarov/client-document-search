package com.nevis.searchservice;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Database setup shared by integration tests that run in the same container. */
public final class TestDatabase {

  private TestDatabase() {}

  /** Deletes every row, children first, so each test starts from an empty database. */
  public static void empty(JdbcClient jdbc) {
    jdbc.sql("DELETE FROM document_chunks").update();
    jdbc.sql("DELETE FROM documents").update();
    jdbc.sql("DELETE FROM clients").update();
  }

  public static long count(JdbcClient jdbc, String table) {
    return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
  }

  public static UUID insertClient(JdbcClient jdbc) {
    return jdbc.sql(
            """
            INSERT INTO clients (first_name, last_name, email)
            VALUES ('Marco', 'Bianchi', 'marco.bianchi@example.com')
            RETURNING id
            """)
        .query(UUID.class)
        .single();
  }
}
