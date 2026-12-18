package com.nevis.searchservice;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Database setup shared by integration tests that run in the same container. */
public final class TestDatabase {

  private TestDatabase() {}

  /**
   * Removes every row, so each test starts from an empty database. TRUNCATE rather than DELETE: a
   * DELETE leaves dead entries in the HNSW index, which an index scan still visits within its
   * ef_search budget, so nearest-chunk results would depend on earlier tests.
   */
  public static void empty(JdbcClient jdbc) {
    jdbc.sql("TRUNCATE document_chunks, documents, clients").update();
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
