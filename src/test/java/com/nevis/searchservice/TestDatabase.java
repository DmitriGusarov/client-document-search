package com.nevis.searchservice;

import java.util.List;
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

  /**
   * Moves a stored document and its chunks to a fixed id, so a test can make id order differ from
   * the order under test instead of hoping random ids fall that way.
   */
  public static UUID moveDocument(JdbcClient jdbc, UUID id, UUID newId) {
    for (String statement :
        List.of(
            // A copy of the row with only the id replaced, whatever the columns are.
            "INSERT INTO documents SELECT (jsonb_populate_record(d,"
                + " jsonb_build_object('id', CAST(:new AS uuid)))).* FROM documents d"
                + " WHERE d.id = :old",
            "UPDATE document_chunks SET document_id = :new WHERE document_id = :old",
            "DELETE FROM documents WHERE id = :old")) {
      jdbc.sql(statement).param("old", id).param("new", newId).update();
    }
    return newId;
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
