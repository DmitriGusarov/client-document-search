package com.nevis.searchservice.document.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.search")
public record DocumentSearchProperties(@DefaultValue("20") int documentLimit) {}
