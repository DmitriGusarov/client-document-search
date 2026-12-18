package com.nevis.searchservice.client.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.search")
public record ClientSearchProperties(@DefaultValue("10") int clientLimit) {}
