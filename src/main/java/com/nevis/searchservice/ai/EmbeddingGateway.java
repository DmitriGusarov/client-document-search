package com.nevis.searchservice.ai;

import com.nevis.searchservice.common.OpenAiKeys;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Embeds text with OpenAI; every failure, including no key, is an AiUnavailableException. */
@Component
public class EmbeddingGateway {

  /** `document_chunks.embedding` is vector(1536), the size of text-embedding-3-small. */
  public static final int DIMENSIONS = 1536;

  private static final Logger log = LoggerFactory.getLogger(EmbeddingGateway.class);

  private final EmbeddingModel model;
  private final boolean keyUsable;

  public EmbeddingGateway(
      EmbeddingModel model, @Value("${spring.ai.openai.api-key:}") String apiKey) {
    this.model = model;
    this.keyUsable = OpenAiKeys.isUsable(apiKey);
    if (!keyUsable) {
      log.warn(
          "OPENAI_API_KEY is not set: adding documents returns 503 and search is keyword-only"
              + " until it is.");
    }
  }

  /**
   * Embeds one text, giving up after the budget: the call runs on a virtual thread, which is
   * interrupted when the budget is spent (DECISIONS.md, "Time limits on OpenAI calls").
   */
  public float[] embed(String text, Duration budget) {
    var call = new FutureTask<>(() -> embed(List.of(text)).getFirst());
    Thread.ofVirtual().name("query-embedding").start(call);
    try {
      return call.get(budget.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      call.cancel(true);
      throw new AiUnavailableException(
          "The embedding took longer than " + budget.toMillis() + " ms.", e);
    } catch (InterruptedException e) {
      call.cancel(true);
      Thread.currentThread().interrupt();
      throw new AiUnavailableException("Interrupted while waiting for the embedding.", e);
    } catch (ExecutionException e) {
      // As if called directly: embed(List) throws AiUnavailableException or its subclasses,
      // and an Error must stay an Error, not become an outage that search absorbs.
      switch (e.getCause()) {
        case RuntimeException cause -> throw cause;
        case Error cause -> throw cause;
        default -> throw new AiUnavailableException("Embedding failed: " + e.getCause(), e);
      }
    }
  }

  /** One vector per text, in the order of the texts. */
  public List<float[]> embed(List<String> texts) {
    if (!keyUsable) {
      throw new OpenAiKeyNotSetException();
    }
    List<float[]> vectors;
    try {
      vectors = model.embed(texts);
    } catch (RuntimeException e) {
      throw new AiUnavailableException("Embedding failed: " + e.getMessage(), e);
    }
    if (vectors.size() != texts.size()) {
      throw new AiUnavailableException(
          "The embedding model returned %d vectors for %d texts."
              .formatted(vectors.size(), texts.size()));
    }
    for (float[] vector : vectors) {
      if (vector.length != DIMENSIONS) {
        throw new AiUnavailableException(
            "The embedding model returned a vector of %d dimensions; the schema needs %d."
                .formatted(vector.length, DIMENSIONS));
      }
    }
    return vectors;
  }
}
