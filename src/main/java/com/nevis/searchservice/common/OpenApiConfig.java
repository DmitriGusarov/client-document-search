package com.nevis.searchservice.common;

import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.PropertyNamingStrategies;

/**
 * The OpenAPI document behind Swagger UI: the API's description, the access key, and the Problem
 * schema every error response refers to.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

  /** The schema name error responses refer to, as {@code #/components/schemas/Problem}. */
  static final String PROBLEM = "Problem";

  private static final String SCHEME = "apiKey";

  @Bean
  OpenAPI openApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("Client and document search API")
                .version("1.0.0")
                .description(
                    """
                    Register clients, attach documents to them, and search both with one query.

                    `GET /search?q=` returns one list: clients whose first name, last name, \
                    email or description contain every word of `q`, then documents found by \
                    meaning (embeddings) and by keyword, merged by Reciprocal Rank Fusion. \
                    Errors are RFC 9457 problem details.

                    When the server is configured with an access key, every request needs the \
                    `X-API-Key` header: use **Authorize**."""))
        .components(
            new Components()
                .addSecuritySchemes(
                    SCHEME,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name(AccessKeyFilter.HEADER))
                .addSchemas(PROBLEM, problemSchema()))
        .addSecurityItem(new SecurityRequirement().addList(SCHEME));
  }

  /**
   * swagger-core reads models with its own mapper, which does not see
   * spring.jackson.property-naming-strategy; without this the schemas would say firstName.
   */
  @Bean
  ModelResolver snakeCaseModelResolver() {
    return new ModelResolver(
        Json.mapper()
            .rebuild()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .build());
  }

  /**
   * The 401 comes from AccessKeyFilter, outside any controller, so it is added to every operation.
   */
  @Bean
  OpenApiCustomizer unauthorizedResponse() {
    return openApi ->
        openApi.getPaths().values().stream()
            .flatMap(path -> path.readOperations().stream())
            .forEach(
                operation ->
                    operation
                        .getResponses()
                        .addApiResponse(
                            "401",
                            problemResponse(
                                "The server has an access key and X-API-Key is missing or"
                                    + " wrong.")));
  }

  private static ApiResponse problemResponse(String description) {
    return new ApiResponse()
        .description(description)
        .content(
            new Content()
                .addMediaType(
                    "application/problem+json",
                    new MediaType()
                        .schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM))));
  }

  private static Schema<?> problemSchema() {
    return new ObjectSchema()
        .description("An RFC 9457 problem detail.")
        .addProperty(
            "type",
            new StringSchema()
                .format("uri")
                .description("Omitted when it is about:blank, the only type this API uses."))
        .addProperty("title", new StringSchema().example("Bad Request"))
        .addProperty("status", new IntegerSchema().example(400))
        .addProperty("detail", new StringSchema().example("Invalid request content."))
        .addProperty("instance", new StringSchema().format("uri-reference"))
        .addProperty(
            "errors",
            new ArraySchema()
                .description(
                    "400 for a body that parsed but failed validation: one item per invalid"
                        + " field.")
                .items(
                    new ObjectSchema()
                        .addProperty("field", new StringSchema().example("social_links[0]"))
                        .addProperty("message", new StringSchema().example("must not be blank"))));
  }
}
