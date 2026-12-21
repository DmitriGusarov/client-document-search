package com.nevis.searchservice.fakeai;

import com.nevis.searchservice.ai.AiUnavailableException;
import com.nevis.searchservice.ai.Chunk;
import com.nevis.searchservice.ai.Chunker;
import com.nevis.searchservice.ai.ChunkingProperties;
import com.nevis.searchservice.ai.EmbeddingGateway;
import com.nevis.searchservice.ai.Enrichment;
import com.nevis.searchservice.ai.EnrichmentGateway;
import com.nevis.searchservice.common.OpenAiKeys;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiEmbeddingAutoConfiguration;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryAutoConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

/**
 * Calls the real OpenAI models for every text the document pipeline and the search send for the
 * corpus, and writes the answers to the recordings file. Run only by the human through {@code
 * ./gradlew recordFixtures}: it needs a real key and costs money (docs/TESTING.md).
 */
public final class FixtureRecorder {

  private FixtureRecorder() {}

  public static void main(String[] args) throws IOException {
    String key = System.getenv("OPENAI_API_KEY");
    if (!OpenAiKeys.isUsable(key)) {
      System.err.println(
          """
          ERROR: OPENAI_API_KEY is not set.
          WHY:   the recorder calls the real OpenAI models to record their answers.
          FIX:   export OPENAI_API_KEY in this shell, then run ./gradlew recordFixtures again.\
          """);
      System.exit(1);
    }
    var corpus = Corpus.read(Path.of(args[0]));
    // --missing-only keeps every recorded answer and asks OpenAI only for texts it lacks, so adding
    // a query does not re-run enrichment, whose answers differ from run to run.
    boolean missingOnly = List.of(args).contains("--missing-only");
    var keep = missingOnly ? Recordings.read(Path.of(args[1])) : Recordings.empty();
    try (var context = openAiContext(key)) {
      var chunking =
          Binder.get(context.getEnvironment())
              .bindOrCreate("app.chunking", ChunkingProperties.class);
      var recordings =
          record(
              corpus,
              context.getBean(EmbeddingModel.class),
              context.getBean(ChatModel.class),
              chunking,
              keep);
      recordings.write(Path.of(args[1]));
      System.out.printf(
          "Recorded %d embeddings and %d chat answers into %s%n",
          recordings.embeddings().size(), recordings.chat().size(), args[1]);
    }
  }

  /** Spring AI's OpenAI models as the app configures them, with no database and no fakes. */
  public static ConfigurableApplicationContext openAiContext(String apiKey) {
    return new SpringApplicationBuilder(OpenAiModels.class)
        .web(WebApplicationType.NONE)
        .logStartupInfo(false)
        .run("--spring.ai.openai.api-key=" + apiKey);
  }

  @Configuration(proxyBeanMethods = false)
  @ImportAutoConfiguration({
    SpringAiRetryAutoConfiguration.class,
    ToolCallingAutoConfiguration.class,
    OpenAiEmbeddingAutoConfiguration.class,
    OpenAiChatAutoConfiguration.class
  })
  static class OpenAiModels {}

  /**
   * Runs the corpus through the real gateways and chunker, so the recorded inputs are exactly the
   * texts the app sends: enrichment, every chunk's embedded text, and every query.
   */
  public static Recordings record(
      Corpus corpus,
      EmbeddingModel embeddingModel,
      ChatModel chatModel,
      ChunkingProperties chunking) {
    return record(corpus, embeddingModel, chatModel, chunking, Recordings.empty());
  }

  /**
   * As {@link #record(Corpus, EmbeddingModel, ChatModel, ChunkingProperties)}, but answers every
   * text {@code keep} has from it and asks the models only for the rest. The result still holds
   * exactly the texts the pipeline sends, so recordings no text uses any more are dropped.
   */
  public static Recordings record(
      Corpus corpus,
      EmbeddingModel embeddingModel,
      ChatModel chatModel,
      ChunkingProperties chunking,
      Recordings keep) {
    Map<String, float[]> embeddings = new TreeMap<>();
    Map<String, String> chat = new TreeMap<>();
    var replay = new FakeOpenAi(keep);
    var embeddingGateway =
        new EmbeddingGateway(
            recording(
                keptFirst(keep, new RecordedEmbeddingModel(replay), embeddingModel), embeddings),
            "recording");
    var enrichmentGateway =
        new EnrichmentGateway(
            recording(keptFirst(keep, new RecordedChatModel(replay), chatModel), chat),
            "recording");
    var chunker = new Chunker(chunking);
    for (var document : corpus.documents()) {
      Enrichment enrichment = null;
      try {
        enrichment = enrichmentGateway.enrich(document.title(), document.content());
      } catch (AiUnavailableException e) {
        System.err.println(
            "Enrichment of \"" + document.title() + "\" failed, recorded as is: " + e.getMessage());
      }
      var chunks = chunker.chunk(document.title(), document.content(), enrichment);
      embeddingGateway.embed(chunks.stream().map(Chunk::embeddingText).toList());
    }
    corpus.queries().forEach(q -> embeddingGateway.embed(List.of(q)));
    return new Recordings(embeddings, chat);
  }

  private static ChatModel keptFirst(Recordings keep, ChatModel kept, ChatModel real) {
    return new ChatModel() {
      @Override
      public ChatOptions getOptions() {
        return real.getOptions();
      }

      @Override
      public ChatResponse call(Prompt prompt) {
        return keep.chat().containsKey(Recordings.chatKey(prompt))
            ? kept.call(prompt)
            : real.call(prompt);
      }
    };
  }

  private static EmbeddingModel keptFirst(
      Recordings keep, EmbeddingModel kept, EmbeddingModel real) {
    return new EmbeddingModel() {
      @Override
      public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> texts = request.getInstructions();
        List<String> missing =
            texts.stream().filter(text -> !keep.embeddings().containsKey(text)).toList();
        var fetched = missing.isEmpty() ? List.<float[]>of() : real.embed(missing);
        List<Embedding> results = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
          int at = missing.indexOf(texts.get(i));
          results.add(new Embedding(at < 0 ? kept.embed(texts.get(i)) : fetched.get(at), i));
        }
        return new EmbeddingResponse(results);
      }

      @Override
      public float[] embed(Document document) {
        throw new UnsupportedOperationException("the gateways embed text only");
      }

      @Override
      public int dimensions() {
        return EmbeddingGateway.DIMENSIONS;
      }
    };
  }

  private static ChatModel recording(ChatModel delegate, Map<String, String> into) {
    return new ChatModel() {
      // ChatClient builds the prompt's options from these; OpenAiChatModel refuses any other kind.
      @Override
      public ChatOptions getOptions() {
        return delegate.getOptions();
      }

      @Override
      public ChatResponse call(Prompt prompt) {
        var response = delegate.call(prompt);
        into.put(Recordings.chatKey(prompt), response.getResult().getOutput().getText());
        return response;
      }
    };
  }

  private static EmbeddingModel recording(EmbeddingModel delegate, Map<String, float[]> into) {
    return new EmbeddingModel() {
      @Override
      public EmbeddingResponse call(EmbeddingRequest request) {
        var response = delegate.call(request);
        for (int i = 0; i < response.getResults().size(); i++) {
          into.put(request.getInstructions().get(i), response.getResults().get(i).getOutput());
        }
        return response;
      }

      @Override
      public float[] embed(Document document) {
        throw new UnsupportedOperationException("the gateways embed text only");
      }

      @Override
      public int dimensions() {
        return EmbeddingGateway.DIMENSIONS;
      }
    };
  }
}
