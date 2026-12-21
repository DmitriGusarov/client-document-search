package com.nevis.searchservice.ai;

import com.nevis.searchservice.common.OpenAiKeys;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Asks the chat model what a document is, with structured output (DECISIONS.md, "Enrich documents
 * at indexing time"). Output the app cannot use counts as a failure, like a failed call.
 */
@Component
public class EnrichmentGateway {

  static final String INSTRUCTIONS =
      """
      You describe documents for the search index of a wealth advisor's client files.
      From the document's title and content, return:
      - summary: one or two sentences on what the document is and what it shows;
      - documentType: a short lower-case name for the kind of document, such as \
      "utility bill", "passport" or "bank statement";
      - tags: 3 to 8 short lower-case phrases for what the document can serve as or is about, \
      such as "proof of address", "proof of identity" or "income".
      Use only what the document says.\
      """;

  private final ChatClient client;
  private final boolean keyUsable;

  public EnrichmentGateway(ChatModel model, @Value("${spring.ai.openai.api-key:}") String apiKey) {
    this.client = ChatClient.create(model);
    this.keyUsable = OpenAiKeys.isUsable(apiKey);
  }

  public Enrichment enrich(String title, String content) {
    if (!keyUsable) {
      throw new OpenAiKeyNotSetException();
    }
    Enrichment enrichment;
    try {
      enrichment =
          client
              .prompt()
              .system(INSTRUCTIONS)
              .user("Title: " + title + "\n\nContent:\n" + content)
              .call()
              .entity(Enrichment.class);
    } catch (RuntimeException e) {
      throw new AiUnavailableException("Enrichment failed: " + e.getMessage(), e);
    }
    return validated(enrichment);
  }

  private static Enrichment validated(Enrichment enrichment) {
    if (enrichment == null) {
      throw new AiUnavailableException("Enrichment returned nothing.");
    }
    if (enrichment.summary() == null || enrichment.summary().isBlank()) {
      throw new AiUnavailableException("Enrichment returned a blank summary.");
    }
    if (enrichment.documentType() == null || enrichment.documentType().isBlank()) {
      throw new AiUnavailableException("Enrichment returned a blank document type.");
    }
    int tags = enrichment.tags() == null ? 0 : enrichment.tags().size();
    if (tags < 3 || tags > 8) {
      throw new AiUnavailableException("Enrichment returned " + tags + " tags; 3 to 8 are needed.");
    }
    if (enrichment.tags().stream().anyMatch(tag -> tag == null || tag.isBlank())) {
      throw new AiUnavailableException("Enrichment returned a blank tag.");
    }
    return enrichment;
  }
}
