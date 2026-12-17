package com.nevis.searchservice.ai;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Splits content into overlapping token chunks and adds the profile chunk (ARCHITECTURE.md,
 * document creation step 4). The title is prefixed only to the text that is embedded, so stored
 * chunk content can be shown as a snippet.
 */
@Component
@EnableConfigurationProperties(ChunkingProperties.class)
public class Chunker {

  private final TokenTextSplitter splitter;

  public Chunker(ChunkingProperties properties) {
    this.splitter =
        TokenTextSplitter.builder()
            .withChunkSize(properties.chunkTokens())
            .withChunkOverlap(properties.overlapTokens())
            // The default (5 characters) drops a very short document entirely.
            .withMinChunkLengthToEmbed(1)
            // Already the default; set so an upgrade cannot turn line breaks into spaces.
            .withKeepSeparator(true)
            .build();
  }

  public List<Chunk> chunk(String title, String content, @Nullable Enrichment enrichment) {
    List<Chunk> chunks = new ArrayList<>();
    List<Document> pieces = splitter.split(new Document(content));
    for (int i = 0; i < pieces.size(); i++) {
      String text = pieces.get(i).getText();
      chunks.add(new Chunk(ChunkKind.CONTENT, i, text, title + "\n\n" + text));
    }
    if (enrichment != null) {
      String profile =
          "Summary: %s\nType: %s\nTags: %s"
              .formatted(
                  enrichment.summary(),
                  enrichment.documentType(),
                  String.join(", ", enrichment.tags()));
      chunks.add(new Chunk(ChunkKind.PROFILE, 0, profile, profile));
    }
    return chunks;
  }
}
