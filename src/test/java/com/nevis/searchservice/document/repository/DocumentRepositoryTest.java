package com.nevis.searchservice.document.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nevis.searchservice.TestDatabase;
import com.nevis.searchservice.TestcontainersConfiguration;
import com.nevis.searchservice.document.NewChunk;
import com.nevis.searchservice.document.NewDocument;
import com.nevis.searchservice.fakeai.FakeOpenAi;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

// The same annotations as the endpoint tests, so this reuses their cached context and container.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DocumentRepositoryTest {

  @Autowired private DocumentRepository repository;
  @Autowired private JdbcClient jdbc;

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
}
