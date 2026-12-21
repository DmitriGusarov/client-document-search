package com.nevis.searchservice.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Requires the configured access key in X-API-Key on every request except health, Swagger UI and
 * the API docs. Off when no key is configured (DECISIONS.md, "Demo is served over plain HTTP").
 */
@Component
class AccessKeyFilter extends OncePerRequestFilter {

  static final String HEADER = "X-API-Key";

  private static final List<String> EXEMPT =
      List.of("/actuator/health", "/swagger-ui", "/v3/api-docs");
  private static final String PROBLEM =
      """
      {"type":"about:blank","title":"Unauthorized","status":401,\
      "detail":"A valid X-API-Key header is required."}\
      """;

  private final byte[] key;

  AccessKeyFilter(@Value("${app.security.access-key:}") String accessKey) {
    this.key = accessKey.isBlank() ? null : accessKey.getBytes(StandardCharsets.UTF_8);
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return key == null || isExempt(path(request));
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String sent = request.getHeader(HEADER);
    if (sent != null && MessageDigest.isEqual(key, sent.getBytes(StandardCharsets.UTF_8))) {
      chain.doFilter(request, response);
      return;
    }
    response.setStatus(HttpStatus.UNAUTHORIZED.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    // Bytes, not getWriter(): the writer makes Tomcat append ";charset=ISO-8859-1".
    response.getOutputStream().write(PROBLEM.getBytes(StandardCharsets.UTF_8));
  }

  /** The container's decoded and normalized path, so "/swagger-ui/../clients" is "/clients". */
  private static String path(HttpServletRequest request) {
    String pathInfo = request.getPathInfo();
    return request.getServletPath() + (pathInfo == null ? "" : pathInfo);
  }

  private static boolean isExempt(String path) {
    return path.equals("/swagger-ui.html")
        || EXEMPT.stream().anyMatch(prefix -> path.equals(prefix) || path.startsWith(prefix + "/"));
  }
}
