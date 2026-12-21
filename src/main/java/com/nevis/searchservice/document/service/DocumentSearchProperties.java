package com.nevis.searchservice.document.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Document search settings; ARCHITECTURE.md "Configuration" explains each. */
@ConfigurationProperties("app.search")
public record DocumentSearchProperties(
    @DefaultValue("20") int documentLimit,
    @DefaultValue("50") int vectorCandidates,
    @DefaultValue("500") int vectorChunkScan,
    @DefaultValue("50") int keywordCandidates,
    @DefaultValue("100") int efSearch,
    @DefaultValue("60") int rrfK,
    @DefaultValue("0.25") double similarityThreshold,
    @DefaultValue("2s") Duration queryEmbeddingTimeout) {}
