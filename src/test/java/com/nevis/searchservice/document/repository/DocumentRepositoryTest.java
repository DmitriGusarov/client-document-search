package com.nevis.searchservice.document.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.document.NearestChunk;
import com.nevis.searchservice.document.NewChunk;
import com.nevis.searchservice.document.NewDocument;
import com.nevis.searchservice.document.service.DocumentSearchService;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// The same annotations as the endpoint tests, so this reuses their cached context and container.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DocumentRepositoryTest {

  @Autowired private DocumentRepository repository;
  @Autowired private DocumentSearchService searchService;
  @Autowired private FakeOpenAi openAi;
  @Autowired private JdbcClient jdbc;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private DataSource dataSource;

  @Test
  void leavesNoDocumentRowWhenItsChunksCannotBeWritten() {
    TestDatabase.empty(jdbc);
    var clientId = TestDatabase.insertClient(jdbc);
    var document = new NewDocument(clientId, "A title", "Some text", null, null, List.of());
    float[] vector = FakeOpenAi.vectorFor("Some text");
    // Two chunks with the same kind and index break UNIQUE (document_id, kind, chunk_index).
    var clashing =
        List.of(
            new NewChunk("content", 0, "Some", vector), new NewChunk("content", 0, "text", vector));

    assertThatThrownBy(() -> repository.insert(document, clashing))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(TestDatabase.count(jdbc, "documents")).isZero();
  }

  @ParameterizedTest(name = "{0} documents")
  @ValueSource(ints = {49, 50, 51})
  void returnsTheChunksOfTheNearestDocumentsUpToTheCandidateCountNearestFirst(int stored) {
    TestDatabase.empty(jdbc);
    var clientId = TestDatabase.insertClient(jdbc);
    for (int i = 0; i < stored; i++) {
      insertDocument(clientId, "Text " + i, FakeOpenAi.vectorFor("Text " + i));
    }

    var nearest = nearestThroughTheIndex(FakeOpenAi.vectorFor("Text 7"), 50);

    assertThat(nearest).hasSize(Math.min(stored, 50));
    assertThat(nearest).extracting(NearestChunk::documentId).doesNotHaveDuplicates();
    assertThat(nearest.get(0).content()).isEqualTo("Text 7");
    assertThat(nearest.get(0).similarity()).isCloseTo(1.0, within(1e-6));
    assertThat(nearest)
        .extracting(NearestChunk::similarity)
        .isSortedAccordingTo(Comparator.reverseOrder());
  }

  /** The review's finding 5: candidates were 50 chunks, which one long document could fill. */
  @Test
  void keepsAShortDocumentAmongTheCandidatesWhenALongOneHasMoreNearerChunks() {
    TestDatabase.empty(jdbc);
    var clientId = TestDatabase.insertClient(jdbc);
    float[] query = FakeOpenAi.vectorFor("the query");
    List<NewChunk> longChunks = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      longChunks.add(
          new NewChunk("content", i, "Long " + i, FakeOpenAi.near(query, "long " + i, 0.2)));
    }
    UUID longDocument = insert(clientId, longChunks);
    UUID shortDocument =
        insert(
            clientId,
            List.of(new NewChunk("content", 0, "Short", FakeOpenAi.near(query, "short", 0.5))));

    var nearest = nearestThroughTheIndex(query, 50);

    assertThat(nearest)
        .extracting(NearestChunk::documentId)
        .containsExactly(longDocument, shortDocument);
    assertThat(nearest.get(0).content()).isIn(longChunks.stream().map(NewChunk::content).toList());
  }

  @Test
  void returnsEachDocumentsBestChunkAndItsBestContentChunkOnly() {
    TestDatabase.empty(jdbc);
    var clientId = TestDatabase.insertClient(jdbc);
    float[] query = FakeOpenAi.vectorFor("the query");
    insert(
        clientId,
        List.of(
            new NewChunk("profile", 0, "Profile", FakeOpenAi.near(query, "profile", 0.1)),
            new NewChunk("content", 0, "Near content", FakeOpenAi.near(query, "near", 0.3)),
            new NewChunk("content", 1, "Far content", FakeOpenAi.near(query, "far", 0.6))));

    var nearest = nearestThroughTheIndex(query, 50);

    assertThat(nearest)
        .extracting(NearestChunk::kind, NearestChunk::content)
        .containsExactly(tuple("profile", "Profile"), tuple("content", "Near content"));
  }

  @Test
  void keepsADocumentByItsBestChunkWhenTheCandidatesAreCut() {
    TestDatabase.empty(jdbc);
    var clientId = TestDatabase.insertClient(jdbc);
    float[] query = FakeOpenAi.vectorFor("the query");
    // The expected document gets the larger id, so an order by id alone would pick the other one.
    UUID nearAndFar =
        moved(
            insert(
                clientId,
                List.of(
                    new NewChunk("content", 0, "Near", FakeOpenAi.near(query, "near", 0.1)),
                    new NewChunk("content", 1, "Far", FakeOpenAi.near(query, "far", 0.9)))),
            2);
    moved(
        insert(
            clientId,
            List.of(new NewChunk("content", 0, "Between", FakeOpenAi.near(query, "between", 0.5)))),
        1);

    // One candidate place: the document with the nearest chunk gets it, whatever else it holds.
    assertThat(nearestThroughTheIndex(query, 1))
        .extracting(NearestChunk::documentId)
        .containsExactly(nearAndFar);
  }

  @ParameterizedTest(name = "{0} matching documents")
  @ValueSource(ints = {49, 50, 51})
  void returnsTheKeywordMatchesUpToTheCandidateCount(int stored) {
    TestDatabase.empty(jdbc);
    var clientId = TestDatabase.insertClient(jdbc);
    for (int i = 0; i < stored; i++) {
      insertDocument(clientId, "A zeppelin " + i, FakeOpenAi.vectorFor("Text " + i));
    }

    assertThat(repository.keywordRanking("zeppelin", 50)).hasSize(Math.min(stored, 50));
  }

  @Test
  void ranksKeywordMatchesByRankThenById() {
    TestDatabase.empty(jdbc);
    var clientId = TestDatabase.insertClient(jdbc);
    // Inserted fewest matches first, and ids fixed in the reverse of rank order, so neither
    // insertion order nor id order alone is the rank order.
    UUID alsoOnce =
        moved(insertDocument(clientId, "Another zeppelin.", FakeOpenAi.vectorFor("also")), 1);
    UUID once = moved(insertDocument(clientId, "A zeppelin.", FakeOpenAi.vectorFor("once")), 2);
    UUID twice =
        moved(
            insertDocument(clientId, "A zeppelin, then a zeppelin.", FakeOpenAi.vectorFor("twice")),
            3);
    UUID thrice =
        moved(
            insertDocument(
                clientId, "Zeppelin, zeppelin and zeppelin.", FakeOpenAi.vectorFor("thrice")),
            4);

    // The two single matches tie on rank and fall back to id order.
    assertThat(repository.keywordRanking("zeppelin", 50))
        .containsExactly(thrice, twice, alsoOnce, once);
  }

  @Test
  void setsEfSearchForTheSearchTransactionOnly() throws SQLException {
    TestDatabase.empty(jdbc);
    openAi.useDeterministic();
    var transactions = new TransactionTemplate(transactionManager);
    int poolSize = dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize();
    List<Connection> others = new ArrayList<>();
    try {
      // The service's read-only repository transaction joins this one, so the setting is visible.
      // While it holds its connection, every other pooled connection is taken, so the next
      // transaction can only get this one back.
      int pid =
          transactions.execute(status -> {
            searchService.search("anything");
            assertThat(show()).isEqualTo("100");
            takeConnections(others, poolSize - 1);
            return backendPid();
          });

      // The same connection afterwards: a session-level setting would still be 100.
      transactions.execute(status -> {
        assertThat(backendPid()).isEqualTo(pid);
        assertThat(show()).isEqualTo("40");
        return null;
      });
    } finally {
      for (Connection connection : others) {
        connection.close();
      }
    }
  }

  private void takeConnections(List<Connection> into, int count) {
    try {
      while (into.size() < count) {
        into.add(dataSource.getConnection());
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * Through the HNSW index, as in production with many chunks: for a few rows the planner would
   * otherwise pick a sequential scan, which no index problem could affect.
   */
  private List<NearestChunk> nearestThroughTheIndex(float[] query, int documents) {
    return new TransactionTemplate(transactionManager)
        .execute(status -> {
          jdbc.sql("SET LOCAL enable_seqscan = off").update();
          return repository.nearestChunks(query, documents, 500, 100);
        });
  }

  /** Moves the document to the id 00000000-0000-0000-0000-00000000000n. */
  private UUID moved(UUID id, int n) {
    return TestDatabase.moveDocument(jdbc, id, new UUID(0, n));
  }

  private UUID insert(UUID clientId, List<NewChunk> chunks) {
    return repository
        .insert(new NewDocument(clientId, "Title", "Content", null, null, List.of()), chunks)
        .id();
  }

  private UUID insertDocument(UUID clientId, String content, float[] vector) {
    // The document's content too, not a fixed text: the keyword tests search it.
    return repository
        .insert(
            new NewDocument(clientId, "Title", content, null, null, List.of()),
            List.of(new NewChunk("content", 0, content, vector)))
        .id();
  }

  private String show() {
    return jdbc.sql("SHOW hnsw.ef_search").query(String.class).single();
  }

  private int backendPid() {
    return jdbc.sql("SELECT pg_backend_pid()").query(Integer.class).single();
  }
}
