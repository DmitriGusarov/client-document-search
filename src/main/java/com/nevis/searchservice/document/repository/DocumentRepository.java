package com.nevis.searchservice.document.repository;

import com.nevis.searchservice.document.Document;
import com.nevis.searchservice.document.FoundDocument;
import com.nevis.searchservice.document.NearestChunk;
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
            .map(chunk ->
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
   * The keyword leg: ids of documents whose tsv matches websearch_to_tsquery('english', q), best
   * ts_rank_cd first, ties by id. A q without lexemes matches nothing.
   */
  public List<UUID> keywordRanking(String q, int limit) {
    return jdbc.sql(
            """
            SELECT d.id
            FROM documents d, websearch_to_tsquery('english', ?) AS query
            WHERE d.tsv @@ query
            ORDER BY ts_rank_cd(d.tsv, query) DESC, d.id
            LIMIT ?
            """)
        .params(q, limit)
        .query(UUID.class)
        .list();
  }

  /**
   * The semantic leg: the documents nearest to the vector, each with its nearest chunk of either
   * kind and its nearest content chunk (one row when that is the same chunk), nearest first. The
   * chunkScan nearest chunks come from the HNSW index and are then grouped, so a long document with
   * many near chunks takes one candidate place, not all of them (DECISIONS.md, "Semantic candidates
   * are documents"). hnsw.ef_search, the size of the candidate list the index search keeps, is set
   * for this transaction only (DECISIONS.md, "Chunked embeddings"). set_config takes text, and SET
   * LOCAL takes no bind parameter.
   */
  @Transactional(readOnly = true)
  public List<NearestChunk> nearestChunks(
      float[] vector, int documents, int chunkScan, int efSearch) {
    jdbc.sql("SELECT set_config('hnsw.ef_search', CAST(? AS text), true)")
        .param(efSearch)
        .query(String.class)
        .single();
    var query = new PGvector(vector);
    return jdbc.sql(
            """
            WITH scanned AS (
              SELECT document_id, kind, content, embedding <=> ? AS distance
              FROM document_chunks
              ORDER BY embedding <=> ?
              LIMIT ?
            ), ranked AS (
              SELECT *,
                     row_number() OVER (PARTITION BY document_id ORDER BY distance)
                       AS nearest_in_document,
                     row_number() OVER (PARTITION BY document_id, kind ORDER BY distance)
                       AS nearest_of_kind,
                     min(distance) OVER (PARTITION BY document_id) AS document_distance
              FROM scanned
            ), documents AS (
              SELECT document_id, document_distance,
                     dense_rank() OVER (ORDER BY document_distance, document_id) AS document_rank
              FROM ranked
              WHERE nearest_in_document = 1
            )
            SELECT r.document_id, r.kind, r.content, 1 - r.distance AS similarity
            FROM ranked r
            JOIN documents d ON d.document_id = r.document_id
            WHERE d.document_rank <= ?
              AND (r.nearest_in_document = 1 OR (r.kind = ? AND r.nearest_of_kind = 1))
            ORDER BY r.distance, r.document_id
            """)
        .params(query, query, chunkScan, documents, NewChunk.CONTENT)
        .query((rs, rowNum) ->
            new NearestChunk(
                rs.getObject("document_id", UUID.class),
                rs.getString("kind"),
                rs.getString("content"),
                rs.getDouble("similarity")))
        .list();
  }

  /**
   * The hit fields of the given documents, in no particular order, each with a ts_headline excerpt
   * of its content for q, without markup. Called with the fused top documents only, because
   * building a headline is the costly step of full-text search.
   */
  public List<FoundDocument> findForHits(List<UUID> ids, String q) {
    return jdbc.sql(
            """
            SELECT d.id, d.client_id, d.title, d.document_type, d.summary, d.created_at,
                   ts_headline('english', d.content, query, 'StartSel="", StopSel=""') AS headline
            FROM documents d, websearch_to_tsquery('english', ?) AS query
            WHERE d.id = ANY (?)
            """)
        .params(q, ids.toArray(UUID[]::new))
        .query((rs, rowNum) ->
            new FoundDocument(
                rs.getObject("id", UUID.class),
                rs.getObject("client_id", UUID.class),
                rs.getString("title"),
                rs.getString("document_type"),
                rs.getString("summary"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getString("headline")))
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
