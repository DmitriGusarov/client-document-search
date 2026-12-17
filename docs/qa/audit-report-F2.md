# Audit report: F2-access-key tests
> qa-pilot:audit, 2026-12-17. Scope: `src/test/java/com/nevis/searchservice/common/`
> (`AccessKeyFilterTest`, `BlankAccessKeyTest`, `DemoStartupCheckTest`), against
> `docs/qa/test-plans/F2-access-key.md` and `src/main/java/com/nevis/searchservice/common/`.

## Baseline

- `./gradlew check`: passing, 61 tests.
- Mutations before the audit: 13 run, 13 caught (one false-green found and fixed
  first: `withPropertyValues` trimmed `"   "` to `""`).
- JaCoCo: 100% instructions and branches in `AccessKeyFilter`, `DemoStartupCheck`,
  `OpenApiConfig`.

## Findings

Four lenses (false-green, flakiness, simplicity and structure, conventions),
each verified against the code.

### Important (all fixed)

1. **Exported environment variables leak into the tests.** Relaxed binding maps
   `APP_SECURITY_ACCESS_KEY` and `SPRING_PROFILES_ACTIVE` onto the properties,
   and environment variables outrank every properties file, so a developer
   with `.env` exported gets 401s in `CreateClientTest` and a broken
   `DemoStartupCheckTest`. Fixed in `build.gradle.kts`: the `test` task removes
   both variables. The lens's fix (an empty key in the test config) was
   rejected: environment variables outrank that file.
2. **The `demo` check was never proven to be wired into the real app.** The
   runner registers the class directly. Fixed: `DemoProfileWiringTest` starts
   the application under `demo` and finds the bean. Proven: removing
   `@Component` fails it.
3. **Most 401 cases asserted the status only.** Fixed: `assertUnauthorized`
   checks status, `application/problem+json`, `$.status` and that the body
   holds neither the configured nor the sent key. On real Tomcat this exposed
   a defect: the filter's 401 carried `;charset=ISO-8859-1` because it wrote
   through `getWriter()`; it now writes UTF-8 bytes.
4. **`BlankAccessKeyTest` duplicated `CreateClientTest`** (both resolve the key
   to `""`) and cost a context and a container while checking only the status.
   Replaced by `AccessKeyFilterBlankKeyTest`, a unit test with `""` and `"   "`.

### Worth-fixing (all fixed)

5. Lower-case header name went through MockMvc only; now over real Tomcat.
6. The malformed-body 400 used a real server it did not need; now MockMvc,
   and it checks `detail`.
7. The api-docs check sat in the filter's class; now `OpenApiDocsTest`, which
   shares `CreateClientTest`'s context.
8. Four copies of the failure assertion in `DemoStartupCheckTest`; now
   `failsMentioning(...)`.

### Dropped

- "The filter's 401 lacks `instance`": the advice's own 400s have no
  `instance` either (captured body: `detail`, `status`, `title`, `errors`).

## What's healthy

- Both sides of every exemption are tested, and the traversal cases run on a
  real server, where a raw-URI check would show.
- The `demo` matrix covers missing, empty and whitespace values for both keys.
