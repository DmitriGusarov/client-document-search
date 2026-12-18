package com.nevis.searchservice.document.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Limits on added documents; the content limit counts characters (code points). */
@ConfigurationProperties("app.documents")
public record DocumentProperties(@DefaultValue("100000") int maxContentLength) {}
