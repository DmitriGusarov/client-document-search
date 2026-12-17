package com.nevis.searchservice.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.chunking")
public record ChunkingProperties(
    @DefaultValue("400") int chunkTokens, @DefaultValue("50") int overlapTokens) {}
