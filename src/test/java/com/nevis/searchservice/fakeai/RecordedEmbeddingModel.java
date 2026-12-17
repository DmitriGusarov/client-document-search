package com.nevis.searchservice.fakeai;

import com.nevis.searchservice.ai.EmbeddingGateway;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/** Spring AI's EmbeddingModel served from {@link FakeOpenAi}; one request is one call. */
public class RecordedEmbeddingModel implements EmbeddingModel {

  private final FakeOpenAi fake;

  public RecordedEmbeddingModel(FakeOpenAi fake) {
    this.fake = fake;
  }

  @Override
  public EmbeddingResponse call(EmbeddingRequest request) {
    List<float[]> vectors = fake.embeddings(request.getInstructions());
    return new EmbeddingResponse(
        IntStream.range(0, vectors.size())
            .mapToObj(i -> new Embedding(vectors.get(i), i))
            .toList());
  }

  @Override
  public float[] embed(Document document) {
    return embed(document.getText());
  }

  @Override
  public int dimensions() {
    return EmbeddingGateway.DIMENSIONS;
  }
}
