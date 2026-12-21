package com.nevis.searchservice.fakeai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.nevis.searchservice.ai.Chunk;
import com.nevis.searchservice.ai.Chunker;
import com.nevis.searchservice.ai.ChunkingProperties;
import com.nevis.searchservice.ai.EmbeddingGateway;
import com.nevis.searchservice.ai.EnrichmentGateway;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;

class FixtureRecorderTest {

  private static final ChunkingProperties CHUNKING = new ChunkingProperties(400, 50);
  private static final Path CORPUS = Path.of("src/test/resources/fixtures/corpus.json");
  private static final Path RECORDINGS =
      Path.of("src/test/resources/fixtures/openai-recordings.json");

  @Test
  void recordsEveryTextThePipelineSendsForTheCorpus(@TempDir Path dir) throws IOException {
    var corpus = Corpus.read(CORPUS);
    var source = FakeOpenAi.deterministic();
    Path file = dir.resolve("recordings.json");

    FixtureRecorder.record(
            corpus, new RecordedEmbeddingModel(source), new RecordedChatModel(source), CHUNKING)
        .write(file);

    var replay = new FakeOpenAi(Recordings.read(file));
    assertThatCode(() -> runPipeline(corpus, replay)).doesNotThrowAnyException();
    assertThat(new RecordedEmbeddingModel(replay).embed("NevisWealth"))
        .isEqualTo(FakeOpenAi.vectorFor("NevisWealth"));
  }

  @Test
  void keepsWhatIsRecordedAndAsksTheModelsOnlyForMissingTexts(@TempDir Path dir)
      throws IOException {
    var corpus = Corpus.read(CORPUS);
    var committed = Recordings.read(RECORDINGS);
    var withNewQuery =
        new Corpus(
            corpus.clients(),
            Stream.concat(
                    corpus.queries().stream().filter(committed.embeddings()::containsKey),
                    Stream.of("a query never recorded"))
                .toList());
    var models = FakeOpenAi.deterministic();

    var recordings =
        FixtureRecorder.record(
            withNewQuery,
            new RecordedEmbeddingModel(models),
            new RecordedChatModel(models),
            CHUNKING,
            committed);

    assertThat(models.calls()).isEqualTo(1);
    assertThat(recordings.chat()).isEqualTo(committed.chat());
    assertThat(recordings.embeddings()).hasSize(committed.embeddings().size() + 1);
    committed
        .embeddings()
        .forEach((text, vector) -> assertThat(recordings.embeddings().get(text)).isEqualTo(vector));
    assertThat(recordings.embeddings().get("a query never recorded"))
        .isEqualTo(FakeOpenAi.vectorFor("a query never recorded"));
  }

  @Test
  void theCommittedRecordingsCoverEveryTextTheCorpusSends() throws IOException {
    // Replays through the real gateways: an unrecorded text, an answer that fails validation or
    // a vector of the wrong size each throw, so this fails when the corpus or the chunking
    // drifts from the recordings.
    var committed = new FakeOpenAi(Recordings.read(RECORDINGS));

    assertThatCode(() -> runPipeline(Corpus.read(CORPUS), committed)).doesNotThrowAnyException();
  }

  @Test
  void configuresTheRealModelsTheSchemaAndPromptsWereBuiltFor() {
    try (var context = FixtureRecorder.openAiContext("test")) {
      var embedding = (OpenAiEmbeddingModel) context.getBean(EmbeddingModel.class);
      var chat = context.getBean(OpenAiChatModel.class);

      assertThat(embedding.getOptions().getModel()).isEqualTo("text-embedding-3-small");
      assertThat(chat.getOptions().getModel()).isEqualTo("gpt-6-luna");
      // gpt-6 models refuse temperature unless reasoning effort is none, so none may be sent.
      assertThat(chat.getOptions().getTemperature()).isNull();
    }
  }

  private static void runPipeline(Corpus corpus, FakeOpenAi openAi) {
    var embeddings = new EmbeddingGateway(new RecordedEmbeddingModel(openAi), "test");
    var enrichment = new EnrichmentGateway(new RecordedChatModel(openAi), "test");
    var chunker = new Chunker(CHUNKING);
    for (var document : corpus.documents()) {
      var enriched = enrichment.enrich(document.title(), document.content());
      var chunks = chunker.chunk(document.title(), document.content(), enriched);
      embeddings.embed(chunks.stream().map(Chunk::embeddingText).toList());
    }
    corpus.queries().forEach(q -> embeddings.embed(List.of(q)));
  }
}
