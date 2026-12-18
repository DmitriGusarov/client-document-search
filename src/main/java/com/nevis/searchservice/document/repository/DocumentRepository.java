package com.nevis.searchservice.document.repository;

import com.nevis.searchservice.document.Document;
import com.nevis.searchservice.document.DocumentMatch;
import com.nevis.searchservice.document.NewChunk;
import com.nevis.searchservice.document.NewDocument;
import com.pgvector.PGvector;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DocumentRepository {

  private final JdbcClient jdbc;
  private final JdbcTemplate jdbcTemplate;

  DocumentRepository(JdbcClient jdbc, JdbcTemplate jdbcTemplate) {
    this.jdbc = jdbc;
    this.jdbcTemplate = jdbcTemplate;
  }

  /**
   * Writes the document with its tsv and all its chunks in one transaction, so a document is never
   * stored without its chunks. The tsv is built here because documents are never updated.
   */
  @Transactional
  public Document insert(NewDocument document, List<NewChunk> chunks) {
    // The VALUES row names each input once, so the tsv can be built from the same columns.
    Document stored =
        jdbc.sql(
                """
                INSERT INTO documents (client_id, title, content, summary, document_type, tags, tsv)
                SELECT client_id, title, content, summary, document_type, tags,
                       setweight(to_tsvector('english', title), 'A')
                       || setweight(to_tsvector('english', coalesce(summary, '')), 'A')
                       || setweight(to_tsvector('english', coalesce(document_type, '')), 'A')
                       || setweight(to_tsvector('english', array_to_string(tags, ' ')), 'A')
                       || setweight(to_tsvector('english', content), 'B')
                FROM (VALUES (?::uuid, ?::text, ?::text, ?::text, ?::text, ?::text[]))
                  AS input (client_id, title, content, summary, document_type, tags)
                RETURNING id, client_id, title, content, created_at, summary, document_type, tags
                """)
            .params(
                document.clientId(),
                document.title(),
                document.content(),
                document.summary(),
                document.documentType(),
                document.tags().toArray(String[]::new))
            .query(DocumentRepository::toDocument)
            .single();
    jdbcTemplate.batchUpdate(
        """
        INSERT INTO document_chunks (document_id, kind, chunk_index, content, embedding)
        VALUES (?, ?, ?, ?, ?)
        """,
        chunks.stream()
            .map(
                chunk ->
                    new Object[] {
                      stored.id(),
                      chunk.kind(),
                      chunk.index(),
                      chunk.content(),
                      new PGvector(chunk.embedding())
                    })
            .toList());
    return stored;
  }

  /**
   * Documents whose tsv matches websearch_to_tsquery('english', q), best ts_rank_cd first, ties by
   * id. The snippet is a ts_headline excerpt of the content without markup, computed only for the
   * rows returned. A q without lexemes matches nothing.
   */
  public List<DocumentMatch> searchByKeyword(String q, int limit) {
    return jdbc.sql(
            """
            SELECT id, client_id, title, document_type, summary, created_at,
                   ts_headline('english', content, query, 'StartSel="", StopSel=""') AS snippet
            FROM (
              SELECT d.id, d.client_id, d.title, d.document_type, d.summary, d.created_at,
                     d.content, query, ts_rank_cd(d.tsv, query) AS rank
              FROM documents d, websearch_to_tsquery('english', ?) AS query
              WHERE d.tsv @@ query
              ORDER BY rank DESC, d.id
              LIMIT ?
            ) top
            ORDER BY rank DESC, id
            """)
        .params(q, limit)
        .query(
            (rs, rowNum) ->
                new DocumentMatch(
                    rs.getObject("id", UUID.class),
                    rs.getObject("client_id", UUID.class),
                    rs.getString("title"),
                    rs.getString("document_type"),
                    rs.getString("summary"),
                    rs.getObject("created_at", OffsetDateTime.class),
                    rs.getString("snippet"),
                    List.of("keyword")))
        .list();
  }

  private static Document toDocument(ResultSet rs, int rowNum) throws SQLException {
    return new Document(
        rs.getObject("id", UUID.class),
        rs.getObject("client_id", UUID.class),
        rs.getString("title"),
        rs.getString("content"),
        rs.getObject("created_at", OffsetDateTime.class),
        rs.getString("summary"),
        rs.getString("document_type"),
        List.of((String[]) rs.getArray("tags").getArray()));
  }
}
