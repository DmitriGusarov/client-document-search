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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;

class FixtureRecorderTest {

  private static final ChunkingProperties CHUNKING = new ChunkingProperties(400, 50);
  private static final Path CORPUS = Path.of("src/test/resources/fixtures/corpus.json");

  @Test
  void recordsEveryTextThePipelineSendsForTheCorpus(@TempDir Path dir) throws IOException {
    var corpus = Corpus.read(CORPUS);
    var source = FakeOpenAi.deterministic();
    Path file = dir.resolve("recordings.json");

    FixtureRecorder.record(
            corpus, new RecordedEmbeddingModel(source), new RecordedChatModel(source), CHUNKING)
        .write(file);

    var replay = new FakeOpenAi(Recordings.read(file));
    var embeddings = new EmbeddingGateway(new RecordedEmbeddingModel(replay), "test");
    var enrichment = new EnrichmentGateway(new RecordedChatModel(replay), "test");
    var chunker = new Chunker(CHUNKING);
    assertThatCode(
            () -> {
              for (var document : corpus.documents()) {
                var enriched = enrichment.enrich(document.title(), document.content());
                var chunks = chunker.chunk(document.title(), document.content(), enriched);
                embeddings.embed(chunks.stream().map(Chunk::embeddingText).toList());
              }
              corpus.queries().forEach(embeddings::embed);
            })
        .doesNotThrowAnyException();
    assertThat(new RecordedEmbeddingModel(replay).embed("NevisWealth"))
        .isEqualTo(FakeOpenAi.vectorFor("NevisWealth"));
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
}
