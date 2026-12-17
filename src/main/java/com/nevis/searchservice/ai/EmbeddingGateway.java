package com.nevis.searchservice.ai;

import com.nevis.searchservice.common.OpenAiKeys;
import java.util.List;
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

  public float[] embed(String text) {
    return embed(List.of(text)).get(0);
  }

  /** One vector per text, in the order of the texts. */
  public List<float[]> embed(List<String> texts) {
    if (!keyUsable) {
      throw AiUnavailableException.noKey();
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
