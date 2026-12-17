package com.nevis.searchservice.fakeai;

import java.io.IOException;
import java.nio.file.Path;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;

/**
 * Picked up by component scanning in every Spring Boot test, so no test can reach OpenAI: the fakes
 * win over Spring AI's OpenAI models as primary beans.
 */
@Configuration(proxyBeanMethods = false)
class FakeOpenAiConfiguration {

  static final String RECORDINGS = "fixtures/openai-recordings.json";

  @Bean
  FakeOpenAi fakeOpenAi() throws IOException {
    var resource = new ClassPathResource(RECORDINGS);
    if (!resource.exists()) {
      return new FakeOpenAi(Recordings.empty());
    }
    return new FakeOpenAi(Recordings.read(Path.of(resource.getURI())));
  }

  @Bean
  @Primary
  EmbeddingModel recordedEmbeddingModel(FakeOpenAi fake) {
    return new RecordedEmbeddingModel(fake);
  }

  @Bean
  @Primary
  ChatModel recordedChatModel(FakeOpenAi fake) {
    return new RecordedChatModel(fake);
  }
}
