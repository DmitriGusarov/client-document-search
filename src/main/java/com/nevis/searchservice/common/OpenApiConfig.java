package com.nevis.searchservice.common;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Declares the access key so Swagger UI offers an Authorize button for it. */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

  private static final String SCHEME = "apiKey";

  @Bean
  OpenAPI openApi() {
    return new OpenAPI()
        .components(
            new Components()
                .addSecuritySchemes(
                    SCHEME,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name(AccessKeyFilter.HEADER)))
        .addSecurityItem(new SecurityRequirement().addList(SCHEME));
  }
}
