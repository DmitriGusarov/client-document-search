# Decisions

One entry per important decision: what, why, what was rejected. Newest first.
If a decision changes, add a new entry and mark the old one superseded
instead of rewriting it.

## 2026-12-21: A web layer calls only its own domain's service (F12)

- Decision: controllers in `<domain>.web` depend on no other domain's
  `service`; when an endpoint needs another domain, its own service calls
  that domain. JDBC is matched by package (`org.springframework.jdbc..`,
  `java.sql..`, `javax.sql..`) outside repositories, and the records in a
  domain's root package use no Spring or JDBC type. ArchUnit checks all
  three.
- Reason: the review (finding 8) broke four boundaries that no rule
  caught: `JdbcOperations` and `DataSource` in a service, a `ResultSet` in
  a domain record, and `DocumentController` using `ClientService`.
  "Through services only" left the last one open; the human chose to
  forbid it, so each domain's service is the one place that decides what
  it needs from other domains.
- Rejected alternative, and why: allowing web to call any service (one
  less hop for read-only endpoints, but orchestration would spread across
  controllers); listing more JDBC class names (the next interface would
  slip through again).
- Constraint this creates: an endpoint that combines domains, such as
  `/search`, gets its own service (`SearchService`) to do it.

## 2026-12-21: Client search is ranked and paged (F11)

- Decision: client hits are ordered by the sum, over the words of `q`, of
  how each word matched its best field: 0 when a field equals the word
  (case-insensitive), 1 when it starts a word in a field (at the start or
  after a character that is not a letter or digit, so "NevisWealth" starts
  a word in `john@neviswealth.com`), 2 when it is inside a word; then last
  name, first name, id. `GET /search` takes `client_offset` (0 to 1,000,
  default 0) and returns 10 clients from there. Every response carries
  `X-Total-Clients`, and `Link: </search?q=...&client_offset=N>;
  rel="next"` when more clients match. Documents come on the first page
  only; a later page lists clients alone and makes no OpenAI call.
- Reason: the review (finding 2) showed "NevisWealth" returning ten
  earlier test clients named Doe and not the wanted client, because the
  cap of 10 was applied in name order with no way to see the rest. Ranking
  puts an exact name or email first; paging and the total make every match
  reachable and say when the list was cut. The human chose pagination over
  a "truncated" header alone.
- Rejected alternative, and why: a separate `GET /clients?q=` endpoint
  (beyond the brief's API surface); a body that wraps the list with paging
  fields (breaks the brief's list response; headers keep it); paging the
  documents too (they are fused and capped at 20, and every page would pay
  for an embedding); `pg_trgm` similarity as the order (needs the extension
  and an index for a demo-sized table; it stays the scaling step).
- Constraint this creates: the offset is capped at 1,000, so at most 1,010
  clients are reachable for one query, and no `Link` points past 1,000; a
  narrower query is the way past that. The total costs a count over the matching clients on every search.

## 2026-12-21: Semantic candidates are documents (F11)

- Decision: the semantic leg reads the 500 nearest chunks from the HNSW
  index (`app.search.vector-chunk-scan`), groups them by document, and
  keeps the 50 nearest documents (`app.search.vector-candidates`), each
  with its nearest chunk of either kind and its nearest content chunk for
  the snippet. Ranking, the threshold and RRF are unchanged.
- Reason: the review (finding 5) found that the 50 candidates were chunks,
  so one document at the 100,000-character limit (about 70 chunks) could
  fill them and push every other document out of the semantic leg.
- Rejected alternative, and why: capping chunks per document at insert
  time (loses recall inside long documents); `DISTINCT ON` over the whole
  table (no index, a full scan per search).
- Constraint this creates: 500 chunks hold at least seven documents of the
  maximum length, so the leg can still miss a document only when more than
  seven very long documents all lie nearer the query. The scan is a
  setting, not a guarantee.
- Corrected 2026-12-22 (final review, finding 4): the chunk count depends on
  the text. Measured at 100,000 characters: 50 chunks for English prose, 102
  for German, 146 for rows of numbers, 293 for Chinese. So 500 chunks touch
  about 10, 5, 4 and 2 such documents, not "at least seven".

## 2026-12-21: What the similarity threshold can and cannot show (F11)

This adds to "Semantic search and fusion details (F8)" without changing
it.

- Decision: the 0.25 threshold stays, and its evidence is stated for what
  it is: six recorded queries over five corpus documents, with a margin of
  about 0.03 on each side. Enrichment is nondeterministic, so every
  re-seed produces a different profile chunk and moves the scores; the
  review saw the passport cross the line for "address proof" and the bank
  statement fall under it for "identity document" on fresh seeds. The
  recorded test is a regression guard for the brief's examples, not a
  measure of precision or recall.
- Reason: the review (finding 4) showed that the live system already
  crosses the threshold in both directions between seeds.
- Rejected alternative, and why: lowering the threshold to a floor that
  rarely decides (more noise in every result list); calibrating on 30 or
  more labelled queries (the right step for production, but it needs a
  labelled set this assignment does not have).
- Constraint this creates: whether a borderline document is a semantic hit
  can change between seeds. The production path is a labelled query set
  with precision and recall per threshold, re-run after every change to the
  chunking, the prompt or a model.

## 2026-12-21: Length limits and NUL in request fields (F10)

- Decision:
  - Limits, each a 400 naming the field: `first_name` and `last_name` 100
    characters, `email` 254 (the longest address SMTP accepts),
    `description` 2,000, `social_links` at most 20 entries of at most 500
    characters, `title` 300, `q` 500. `content` keeps its configured
    100,000.
  - U+0000 is rejected with 400 in every request text field and in `q`,
    through one constraint, `common.NoNulCharacter`.
  - Any exception no handler maps returns a 500 problem detail with a fixed
    detail ("The request failed on the server."); the stack trace goes to
    the log only.
  - `a@b` stays a valid email: `@Email` follows the RFC, which allows a
    domain without a dot, and syntax cannot prove an address is deliverable
    anyway.
- Reason: the review (docs/review/2026-12-21.md, findings 3 and 10) found
  that a NUL byte reached Postgres, whose `text` cannot store it, and came
  back as Spring's default 500 body; and that no field but `content` had a
  limit. The title is prefixed to every embedded chunk, so a huge title
  would push each chunk over the embedding model's input limit and fail as
  503 after a paid enrichment call. The limits are generous for real names,
  links and titles and small next to the content limit.
- Rejected alternative, and why: stripping NUL silently (changes what the
  caller sent without saying so); a stricter email pattern (rejects valid
  addresses and still proves nothing).
- Constraint this creates: a new text field needs `@Size` and
  `@NoNulCharacter`; the limits are part of the API and appear in the
  OpenAPI document through the constraints.

## 2026-12-21: Time limits on OpenAI calls (F10)

- Decision: a search waits at most `app.search.query-embedding-timeout`
  (2 s) for the query embedding, then answers by keyword alone with
  `X-Search-Mode: keyword-only`. The wait runs on a virtual thread that is
  interrupted when the budget is spent. The OpenAI clients get explicit
  limits: the chat model (enrichment) 20 s and no retry, the embedding model
  10 s and one retry. Document creation therefore ends within about 40 s in
  an outage: enrichment gives up after 20 s and creation continues without
  it, then the embeddings fail after two 10 s attempts and the request
  returns 503 with nothing stored.
- Reason: the review measured 221 s for a search and 443 s for an upload
  with OpenAI unreachable, with the OpenAI client's defaults (3 retries,
  no timeout configured). The keyword-only fallback existed, but only for fast
  failures, and every waiting request held a Tomcat thread. Enrichment is
  optional, so a retry there only delays the upload; the embeddings are
  required, so one retry covers a transient error.
- Rejected alternative, and why: one client timeout of 2 s for all
  embeddings (a document of 100,000 characters is one batch of about 70
  chunks and needs longer than a single query); a circuit breaker library
  (a dependency and state for one demo instance; the budget already bounds
  each request).
- Constraint this creates: a search answers keyword-only whenever OpenAI
  takes more than 2 s, so a slow OpenAI degrades search quality rather than
  latency. The upload path is still synchronous; a queue is the production
  path (README).
- Corrected 2026-12-22: "about 70 chunks" above is 50 to 293, depending on
  the text (see "Semantic candidates are documents (F11)").

## 2026-12-21: Instance access through SSM, no SSH

- Decision: the demo instance has no key pair and no SSH. It is reached
  through SSM Session Manager (`aws ssm start-session`), with Default Host
  Management turned on in the account, so the instance needs no instance
  profile set up by hand. Its security group has exactly one inbound rule,
  8080 from 0.0.0.0/0. The instance runs in `eu-north-1` (Stockholm), with
  IMDSv2 required and an Elastic IP; Docker and the clone come from a
  user-data script at first boot (`docs/DEPLOY.md`). This replaces the SSH
  parts of "Deploy on one EC2 instance with docker-compose" (deploying
  "over SSH from the one allowed IP", and "SSH from one IP" in its
  constraint); the rest of that entry holds.
- Reason: no inbound admin port, and no key to leak or rotate.
- Rejected alternative, and why: SSH from one /32: the IP changes, and the
  key must be kept safe.
- Constraint this creates: the account must keep Default Host Management
  on; access needs CloudShell or the AWS CLI with the Session Manager
  plugin.

## 2026-12-21: Formatter and Gradle JVM are pinned

- Decision: the Gradle daemon runs on Java 21
  (`gradle/gradle-daemon-jvm.properties`, written by
  `./gradlew updateDaemonJvm --jvm-version=21`; Gradle downloads the JDK
  when the machine has none), and Spotless uses
  `googleJavaFormat("2.0.0")`.
- Reason: CI and local formatted differently. Spotless runs
  google-java-format inside the daemon and, with no version given, picks
  one by the daemon's JVM: 1.28.0 on Java 17, 2.0.0 on Java 21. The local
  daemon ran on JDK 17 and CI's on 21, so the first CI run failed
  `spotlessJavaCheck` on 21 files that passed locally.
- Rejected alternative, and why: only running `spotlessApply` on JDK 21 by
  hand: the mismatch would come back the next time the daemon starts on
  another JDK.
- Constraint this creates: a formatter upgrade is a deliberate change to
  the version in `build.gradle.kts`, committed with its reformat; a
  google-java-format release that needs a newer Java also needs the daemon
  JVM raised. The Gradle launcher still accepts any JDK 17+.

## 2026-12-18: Documentation and demo details (F9)

- Decision:
  - The OpenAPI document is tested like code (`OpenApiDocsTest`): JSON
    names, the hit `oneOf`, every response per operation with its media
    type, the `Problem` schema, examples and `info`.
  - springdoc's schemas get snake_case from a swagger-core `ModelResolver`
    with its own SNAKE_CASE mapper: swagger-core 3 reads models with its own
    Jackson 3 mapper, which ignores `spring.jackson.property-naming-strategy`,
    so Swagger showed `firstName` for a field the API calls `first_name`.
  - Errors share one hand-written `Problem` schema (title, status, detail,
    and `errors[]` for an invalid body). The 401 is added to every operation
    by an `OpenApiCustomizer`, because it comes from `AccessKeyFilter`, not
    from a controller.
  - The `/search` examples are real responses from the seeded data, kept in
    `SearchExamples`; a test compares each item's keys with its hit schema.
  - `scripts/seed.sh` is a bash entry point around an embedded Python
    script (python3 is on Ubuntu 24.04 and on reviewers' machines; JSON in
    bash would need jq). It is safe to re-run: a client that exists (409) is
    skipped with its documents. If a document fails, the error names the
    client id and the remaining documents, since no endpoint can find the
    client again.
- Reason: a reviewer reads Swagger before the code, and the brief asks for
  API documentation; an untested document drifted from the API without
  anyone noticing (the camelCase names).
- Rejected alternative, and why: a hand-written OpenAPI file (drifts from
  the code); `@JsonProperty` on every field (repeats the naming strategy);
  `produces` on each mapping instead of springdoc's default media type
  (changes content negotiation, not just the docs).
- Constraint this creates: a new field or endpoint changes the OpenAPI
  tests; the examples must be refreshed when a hit's fields change.

## 2026-12-18: Semantic search and fusion details (F8)

- Decision:
  - The similarity threshold is 0.25, calibrated on the recordings. Best
    chunk per document (cosine similarity, text-embedding-3-small):

    | Query | Relevant documents | Others, highest first |
    | --- | --- | --- |
    | address proof | bill 0.279, bank statement 0.265 | passport 0.245, contract 0.178 |
    | identity document | passport 0.378 | bank statement 0.259, bill 0.195 |
    | salary and notice period | contract 0.456 | bank statement 0.289 |
    | portfolio performance | investment review 0.464 | bank statement 0.245 |
    | chocolate cake recipe | none | contract 0.117 |
    | ski holiday weather forecast | none | bank statement 0.221 |

    The unrelated queries reach at most 0.221, and the weakest relevant
    match the brief asks for (the bill for "address proof") is 0.279, so
    the threshold must fall in (0.221, 0.279]. 0.25 sits in the middle:
    it keeps the bill and the bank statement (a common proof of address)
    and drops the passport. It still lets the bank statement through for
    "identity document" (0.259) and "salary and notice period" (0.289,
    the statement does list a salary deposit). RRF ranks those below the
    real match.
  - A missing recording throws `AssertionError` in the fakes. The gateways
    turn any RuntimeException into an outage, which search answers with
    keyword-only results and document creation with "no enrichment", so a
    stale recording would have passed silently.
  - `./gradlew recordFixtures -PmissingOnly` keeps every recorded answer
    and records only texts that have none. Adding the two unrelated queries
    used it: a full run re-enriches every document, and new answers would
    have changed the F5-F7 expectations.
  - Search tests whose queries have no recording (client search, the F7
    keyword tests) use deterministic mode for the search request. Its
    hash-based query vector scores about 0 ± 0.03 against any recorded
    chunk, far below the threshold, so the semantic leg adds nothing.
  - No `X-Search-Mode` header in hybrid mode; only `keyword-only` is ever
    sent. A missing key falls back without a log line (startup already
    warns); any other embedding failure logs a warning.
  - The query is embedded before the repository's read-only transaction
    opens, so no transaction waits on OpenAI. Fusion, the semantic ranking
    and the snippet choice are one pure class, `HybridRanking`. Headlines
    are built in one query for the fused top 20 only.
- Reason: the scores above; the rest keeps stale fixtures loud and the
  database free of slow transactions.
- Rejected alternative, and why: the planned 0.30 (drops the bill, so the
  brief's example would rest on the keyword leg alone); 0.22 (keeps the
  passport for "address proof"); a full re-record for two queries (see
  above).
- The Postgres image is pinned to `pgvector/pgvector:1.0.0-pg17` in
  compose and in the tests (the same image the floating `pg17` tag pointed
  to on 2026-12-18), so a pgvector release cannot change index behaviour
  unnoticed. Upgrading is a deliberate change: re-run the tests and the
  calibration.
- Constraint this creates: the margin is about 0.03 on each side and rests
  on six queries. Re-recording, a model change or new documents need the
  table above re-run (the scores come from `openai-recordings.json`).

## 2026-12-18: Keyword document search details (F7)

- Decision:
  - The snippet is `ts_headline` with `StartSel=""` and `StopSel=""`: a
    plain excerpt around the matched words, without markup.
  - `ts_headline` runs only on the rows that are returned: the inner query
    ranks and limits, and the outer one builds the headlines.
  - In F7 the SQL limit is the document cap (20). F8 adds the candidate
    pool (`app.search.keyword-candidates`, 50) and fuses it with the
    semantic leg before the cap.
  - `DocumentMatch` (in `<root>.document`) carries `matched_by`, because
    the document domain knows which legs found a document. `DocumentHit`
    unwraps it with `@JsonUnwrapped`, as `ClientHit` does with `Client`.
  - `e2e.sh` puts an invoice number unique to the run into the bill it
    adds, then searches for it.
- Reason: the default `<b>` markup splits a token such as
  `INV-2024-0117` into three tagged pieces, and HTML in a JSON API is the
  client's business. Building a headline is the costly step of full-text
  search, so it runs at most 20 times.
- Rejected alternative, and why: default `<b>` markup (see above); custom
  markers such as `**` (the same splitting); fetching the candidate pool
  in F7 (a config value that nothing reads until F8).
- Constraint this creates: a client that wants highlighting has to find
  the query words in the snippet itself.

## 2026-12-18: Client search details (F6)

- Decision:
  - A client hit is flat: `type`, then the client's own fields, then
    `matched_fields`. `ClientHit` unwraps the `Client` with
    `@JsonUnwrapped`. `SearchHit` (sealed) and `ClientHit` live in
    `<root>.search` and carry the only Jackson annotations of the domain
    records, because they are the shape of the list.
  - `matched_fields` names each field that at least one word matched, in
    the order first_name, last_name, email, description.
  - One SQL statement: the word patterns go in as one `text[]`. A
    `LATERAL` subquery compares each field with each word once, then
    aggregates: `bool_and` of "some field matches" filters the row, and
    `bool_or` per field gives `matched_fields`, so the filter and the
    fields cannot drift apart. The description is wrapped in `coalesce`,
    because a NULL would make the row's OR NULL instead of false. The
    explicit `ESCAPE '\'` stays (backslash is Postgres's default, but
    the decision on lexical search asks for it to be explicit).
  - The query lives in `ClientRepository`, which owns the `clients` table.
    There is no separate search repository.
  - A blank `q` is rejected with `@NotBlank` on the request parameter (Spring
    MVC method validation), so the service always gets at least one word.
  - `e2e.sh` searches "NevisWealth" plus a word unique to the run, so
    earlier runs' clients at neviswealth.com cannot fill the cap of 10.
- Reason: the feature note asks for "type: client and the client's
  fields". A static statement with an array parameter avoids building SQL
  from the number of words.
- Rejected alternative, and why: nesting the client under a `client` key
  (the note asks for its fields on the item); one `AND` group per word
  built into the SQL text (dynamic SQL for no gain); computing
  `matched_fields` in Java (repeats the matching rules outside SQL);
  separate `EXISTS` subqueries for the filter and for `matched_fields`
  (the first version: eight copies of the match rule).
- Constraint this creates: `ClientHit` must stay a flat object; a client
  field named `type` or `matched_fields` would clash.

## 2026-12-18: Document creation details (F5)

- Decision:
  - The content limit counts characters as code points
    (`codePointCount`), as Postgres `length()` does, so an emoji counts
    once.
  - When enrichment fails, the 201 body keeps the fields: `summary` and
    `document_type` are null and `tags` is `[]`, like a client's null
    `description`.
  - A 503 never carries the model's error text, which may repeat request
    details; the cause is logged. Only a missing key gets its own message,
    which says how to fix it. The gateways signal it with
    `OpenAiKeyNotSetException`, a subclass of `AiUnavailableException`.
  - The 404 detail names the client id.
  - The `INSERT` takes its inputs from one `VALUES` row and builds `tsv`
    from those columns, so each value is bound once; `coalesce` keeps a
    null summary or type from making the whole `tsv` null.
  - `Document`, `NewDocument` and `NewChunk` live in `<root>.document`, as
    the F1 entry set for domain records. A chunk's kind is stored as the
    text `content` or `profile`, mapped from `ChunkKind` in the service,
    because a repository may not use `ai`.
  - Tests: `FakeOpenAi.failNextEmbeddingCall()` fails only the next
    embedding call, so a test can fail the embedding after a successful
    enrichment; the canned enrichment's type is `specimen`, a word in no
    other field, so a test can see the type's weight in `tsv`.
    `TestDatabase.empty` deletes children first, now that documents
    reference clients.
- Reason: the brief says to return proper HTTP codes; a caller can act on
  "the key is not set" but not on a provider's stack of errors. Counting
  UTF-16 units would make the limit depend on the alphabet.
- Rejected alternative, and why: dropping the enrichment fields from the
  body on failure (clients would need two shapes); passing the model's
  message through (leaks details); repeating parameters in the `INSERT`
  (one value bound twice can drift).
- Constraint this creates: the 503 text is generic, so diagnosing an
  embedding failure needs the app log.

## 2026-12-17: AI gateways, chunker and fixture details (F4)

- Decision:
  - Models are pinned in `application.properties`: `text-embedding-3-small`
    and `gpt-6-luna` (pinned so a library upgrade cannot change it under
    the recordings). Changed with the human's approval on 2026-12-18 from
    `gpt-5-mini`, Spring AI 2.1's default, which OpenAI shut down on
    2026-12-11 (the first recording run got a 404). `gpt-6-luna` is the
    cheapest current model with structured outputs; OpenAI's listed
    replacement, `gpt-6.1-terra`, costs ten times as much. No temperature
    is sent: gpt-6 models refuse it unless reasoning effort is `none`.
  - `Chunker` sets `minChunkLengthToEmbed` to 1 and `keepSeparator` to
    true. The profile chunk is `Summary: ...`, `Type: ...`, `Tags: a, b`
    on three lines, has index 0 of kind `profile`, and its embedded text
    carries no title; content chunks are indexed from 0.
  - Enrichment output with a blank summary, type or tag, or with fewer than
    3 or more than 8 tags, is a failure like a failed call; it is not
    trimmed or repaired.
  - The real-key rule lives in `common.OpenAiKeys`, used by both gateways
    and `DemoStartupCheck` (the constraint from the F2 entry). The startup
    warning comes from `EmbeddingGateway`'s constructor, a bean in every
    context.
  - Chat recordings are keyed by the whole prompt (role and text of every
    message, line breaks normalized to `\n`); embeddings by the exact
    text. Spring AI 2.1 appends the structured-output format and JSON
    schema to the user message and sends no request options, so a prompt
    or schema change changes the key. The fakes count one call per model
    request.
  - The fakes are a plain `@Configuration` in test sources, so component
    scanning puts them into every Spring Boot test; a
    `TestExecutionListener` in `META-INF/spring.factories` resets them
    after each test.
  - The recorder runs the real `Chunker` and gateways over the corpus, so
    it records exactly the texts the app sends. A failed enrichment during
    recording is recorded as it is, and the document's chunks are recorded
    without a profile.
- Reason: Spring AI's defaults drop content under 5 characters, turn line
  breaks into spaces and use no overlap; each would break a requirement
  (C1, C6, C3 in the F4 test plan). Keying chat by the whole prompt makes
  any prompt change fail loudly instead of replaying a stale answer.
  Recording through the app's own code keeps the recorder and the app from
  drifting apart (test R1).
- Rejected alternative, and why: trimming extra tags (hides a prompt or
  model problem); a hand-written recorder that rebuilds the prompts (drifts
  from the gateways); `@MockitoBean` for the models (TESTING.md allows only
  these two fakes and asks for recorded outputs).
- Constraint this creates: changing `EnrichmentGateway.INSTRUCTIONS`, the
  user message format, the chunk settings or a model invalidates the
  recordings; the fakes then fail naming the text, and the human re-runs
  `./gradlew recordFixtures`.

## 2026-12-17: Image publishing and deploy details (F3)

- Decision:
  - CI's `publish` job runs only for pushes to `main`, after `check`, and
    alone gets `packages: write`. It tags the image `latest` and the commit
    SHA; the SHA tag is how the demo rolls back (`APP_IMAGE` in `.env`).
  - The image name is lower-cased in the workflow (`ghcr.io/dmitrigusarov/...`),
    because GHCR rejects the upper-case owner name.
  - The heap cap is `JAVA_TOOL_OPTIONS: -Xmx512m` in `docker-compose.yml`,
    so local runs and the demo behave alike. Both services have
    `restart: unless-stopped`.
  - The instance runs Ubuntu 24.04 with Docker from `get.docker.com`, and
    gets the compose file by cloning the public repository.
- Reason: without a SHA tag a broken `latest` has no way back. An uncapped
  JVM sized itself to about 1.9 GB on this machine (a quarter of RAM),
  which on 2 GB would compete with Postgres; capped, the app used about
  350 MiB after `e2e.sh`. Without a restart policy a crash or a reboot
  leaves the demo down until someone logs in. Ubuntu's Docker install
  includes the compose plugin; Amazon Linux 2023 needs it installed by hand.
- Rejected alternative, and why: the cap in the Dockerfile (hides it from
  the compose file, where the memory budget is read); a heap percentage
  (`MaxRAMPercentage`, depends on the host); copying the compose file with
  `scp` (one more manual step per change).
- Constraint this creates: the demo's public IP changes when the instance
  is stopped and started.
- Corrected 2026-12-22: the demo has an Elastic IP (`docs/DEPLOY.md`), so its
  address survives a stop and start.

## 2026-12-17: Access-key filter details (F2)

- Decision:
  - The filter decides exemptions on the container's decoded and normalized
    path (`servletPath` plus `pathInfo`), never on the raw request URI. Exempt
    are `/actuator/health`, `/swagger-ui.html`, `/v3/api-docs` and
    `/swagger-ui`, each exactly or followed by `/`.
  - A configured key that is blank counts as no key, so the filter is off;
    the key is compared byte for byte in constant time.
  - The 401 body is a fixed `ProblemDetail` JSON string written by the
    filter as UTF-8 bytes; it never echoes the sent or the configured key.
    Writing through `getWriter()` made Tomcat send
    `application/problem+json;charset=ISO-8859-1`, unlike every other error.
  - `DemoStartupCheck` (`@Profile("demo")`) fails startup with a message
    naming the missing key. Compose passes `APP_SECURITY_ACCESS_KEY` and
    `SPRING_PROFILES_ACTIVE`, both empty by default.
  - The Gradle `test` task removes `APP_SECURITY_ACCESS_KEY` and
    `SPRING_PROFILES_ACTIVE` from the test JVM's environment. Environment
    variables outrank every properties file, so an exported `.env` turned
    all 20 `CreateClientTest` cases into 401s; a test-config property
    could not stop that.
- Reason: a raw-URI check could be fooled by `..` segments; a real-server
  test shows `/swagger-ui/../clients` gets 401. Compose turns an unset
  variable into an empty one, and an empty key must not lock the API.
  `MessageDigest.isEqual` does not reveal through timing how much of a
  guessed key was right.
- Rejected alternative, and why: Spring Security (a filter chain and its
  configuration for one header check); `@ConditionalOnProperty` on the
  filter (an empty property still matches it).
- Constraint this creates: the check for a real OpenAI key (blank or
  `not-set`) now exists in `DemoStartupCheck`; F4's gateways need the same
  rule and should share one helper with it rather than copy it.

## 2026-12-17: Client creation details (F1)

- Decision:
  - Domain records (`Client`, `NewClient`) live in the domain's root
    package, `<root>.client`, outside the `web`, `service` and `repository`
    layers. The repository returns them, the service passes them through, and
    the controller returns `Client` as the response body; only the request has
    its own type (`CreateClientRequest`, for bean validation).
  - A 400 from bean validation carries `errors`: a list of `field` and
    `message`, with the field named as in the JSON body (`first_name`,
    `social_links[0]`).
  - `common` gets each base exception when a feature first throws it; F1 adds
    only `ConflictException`.
- Reason: a record in `client.service` used by the repository breaks the
  `layers` rule (a repository may not use its service layer), and a separate
  row type per layer duplicates the same six fields. Field names in the 400
  tell the caller what to fix and let tests prove a 400 came from the right
  field. Base exceptions that nothing throws would be untested code.
- Rejected alternative, and why: records in `client.service` (breaks the
  layer rule); separate row and response types (duplication with no
  difference in shape yet); Spring's default 400 body (no field names);
  adding all four base exceptions now (dead code until F5).
- Constraint this creates: the root package of a domain holds only plain
  records with no Spring or JDBC types. If the API shape of a client ever
  differs from the stored one, add a response type in `client.web` then.

## 2026-12-17: The feature-list validator is a Gradle task

- Decision: `./gradlew checkFeatureList`, defined in `build.gradle.kts` and
  run by `./gradlew check`, validates `feature_list.json` with the same
  rules and ERROR / WHY / FIX messages as harness-rules'
  `templates/scripts/check-feature-list.py`, which is not copied into the
  repo.
- Reason: Python was needed only for this one script. Without it the repo has
  one build tool and one fewer prerequisite, and the check stays where it
  belongs, in `check`. JSON is read with Gradle's bundled `JsonSlurper`, so no
  dependency is added.
- Rejected alternative, and why: the template script as is (an extra
  Python 3 prerequisite in a Java project); a JUnit test (mixes a process
  check into the application's tests and its coverage report).
- Constraint this creates: changes to the template script in harness-rules
  are ported to the task by hand.

## 2026-12-17: The app starts with a placeholder or blank OpenAI key (init check)

- Decision: `application.properties` sets
  `spring.ai.openai.api-key=${OPENAI_API_KEY:not-set}`. No fix is needed for
  a blank key: Spring AI 2.1.0 starts with it.
- Reason: checked by running, as the "Stack" and "External embedding API"
  entries require. `ApplicationStartupTest` starts the context with
  `not-set`, and `BlankOpenAiKeyStartupTest` with an empty value (it asserts
  the property really is empty). Both pass. With no key property at all the
  context fails: Spring AI builds the OpenAI SDK clients eagerly
  (`openAiSdkAudioSpeechModel`), and the SDK throws "At least one credential
  source must be specified".
- Rejected alternative, and why: an environment post-processor that turns a
  blank key into `not-set` (not needed, since a blank key starts).
- Constraint this creates: the `not-set` default in `application.properties`
  must stay, or the app cannot start without a key. A blank key is accepted
  by the SDK at startup and would only fail on the first call, so F4's
  gateways must treat blank and `not-set` alike and fail fast, as
  `ARCHITECTURE.md` already says.

## 2026-12-17: springdoc-openapi 3.3.0 works with Spring Boot 4.2 (init check)

- Decision: keep Spring Boot 4.2.0 with Spring AI 2.1.0, and use
  springdoc-openapi 3.3.0 (`springdoc-openapi-starter-webmvc-ui`). The
  fallback to Boot 4.1 with Spring AI 2.0.x is not needed.
- Reason: springdoc 3.3.0 is built on `spring-boot-starter-parent` 4.2.0,
  and `ApplicationStartupTest` proves it at runtime: `/v3/api-docs` returns
  200 with an OpenAPI document and `/swagger-ui/index.html` returns 200.
- Rejected alternative, and why: Boot 4.1 with Spring AI 2.0.x (the
  fallback; only for when no springdoc release supports Boot 4.2).
- Constraint this creates: upgrade springdoc and Spring Boot together;
  `ApplicationStartupTest` fails if the pairing breaks.

## 2026-12-17: Base package and Java toolchain

- Decision: the base package (`<root>` in `ARCHITECTURE.md`) is
  `com.nevis.searchservice`, group `com.nevis`, artifact
  `client-document-search`, generated by Spring Initializr (Boot 4.2.0,
  Gradle Kotlin DSL, Gradle 9.9.4 wrapper). Java 21 comes from the Gradle
  toolchain; the foojay resolver plugin downloads it when the machine has
  none.
- Reason: Initializr's default package would be `com.nevis.search`, and the
  `search` domain inside it would become `com.nevis.search.search`. The
  machine that ran the init session has only JDK 17, so the toolchain must
  be able to provision 21 itself for `./init.sh` to work on a fresh clone.
- Rejected alternative, and why: requiring a locally installed JDK 21 (one
  more manual setup step, and Gradle would fail with no hint on a machine
  without it).
- Constraint this creates: the first build on a new machine downloads a JDK
  (about 200 MB). Gradle itself runs on any JDK 17 or newer.

## 2026-12-17: Layered architecture by domain, not hexagonal

- Decision: packages by domain (`client`, `document`, `search`), each layered
  `web -> service -> repository`, plus the leaf packages `ai` and `common`,
  as described in `ARCHITECTURE.md`. External systems are isolated by
  package rules rather than port interfaces: only `ai` uses Spring AI, and
  only repositories use JDBC.
- Reason: three endpoints and a brief that scores simplicity. The isolation
  that matters here, swapping OpenAI for another provider such as Bedrock,
  already comes from the `ai` package and Spring AI's own model interfaces,
  so it is a change inside `ai` and its configuration, not a redesign.
- Rejected alternative, and why: hexagonal (ports and adapters). Roughly
  twice the types for three endpoints (in and out ports, adapters, mapping
  between domain objects, rows and DTOs); search logic is mostly SQL, so a
  search port would mirror the queries instead of hiding them; an estimated
  2-3 extra hours beyond the brief's estimate.
- Constraint this creates: the ArchUnit rules in `ARCHITECTURE.md` carry the
  boundaries that ports would otherwise give. Revisit this entry if the
  service grows more external systems or more domain logic.

## 2026-12-17: `/search` returns one typed list

- Decision: `GET /search?q=` returns a JSON array. Each item has a `type`
  (`client` or `document`) and the matched entity. Clients come first, then
  documents in RRF order. At most 10 clients and 20 documents (config
  values). A client hit carries the client and `matched_fields`; a document
  hit carries `id`, `client_id`, `title`, `document_type`, `summary`,
  `created_at`, `snippet` (the best matching chunk) and `matched_by`
  (`semantic`, `keyword`). Full document content is not returned. Clients
  are ordered by last name, first name, id. The profile chunk counts for
  ranking only. A document found by the keyword leg alone gets a
  `ts_headline` excerpt, which shows the matched words; a semantic hit gets
  its best `content` chunk among the candidates, even one below the
  similarity threshold, or a `ts_headline` excerpt when it has none among
  them. A
  missing, empty or whitespace-only `q` returns 400.
- Reason: the brief types the response as an array of objects, and the
  assignment's contact confirmed on 2026-12-17 that type plus matched entity
  is the preferred shape. Client and document scores are not comparable, so the two
  groups are ordered separately.
- Rejected alternative, and why: results grouped as `{clients, documents}`
  (does not match the brief's array; the contact preferred the typed list); one
  ranking across both types (no shared score).
- Constraint this creates: the body has no envelope, so search metadata goes
  in response headers (see the keyword-only fallback under hybrid search).

## 2026-12-17: Tests use recorded model outputs

- Decision: the real OpenAI API is called once for a small set of fixture
  documents and queries, including both brief examples ("NevisWealth",
  "address proof"). The embeddings and enrichment output are committed as a
  fixture file, and the fake `EmbeddingModel` and `ChatModel` used in tests
  serve from it. Only the human runs the recorder (`./gradlew
  recordFixtures`), since it needs a real key and costs money.
- Reason: fakes with made-up vectors test only the wiring. With recorded
  outputs, `./gradlew check` proves the brief's examples work, with no API
  key and no network.
- Rejected alternative, and why: a live-API test gated on `OPENAI_API_KEY`
  alone (CI never runs it, so the core behaviour stays unproven).
- Constraint this creates: the fixture is re-recorded after any change to
  chunking, the enrichment prompt or the models. The fakes fail loudly on any
  text they have no recording for, so a stale fixture cannot pass silently.
  Tests about validation rather than ranking (length boundaries, caps,
  failure paths) may switch the fakes to an opt-in deterministic mode with
  stable hash-based vectors and canned enrichment; ranking tests never use
  it.

## 2026-12-17: Persistence with Spring JdbcClient (supersedes jOOQ)

- Decision: Spring `JdbcClient` with hand-written SQL, schema managed by
  Flyway. Vectors are passed as `com.pgvector.PGvector` parameters; pgvector
  and full-text SQL (`<=>`, `@@`, `websearch_to_tsquery`, `ts_rank_cd`) is
  written directly.
- Reason: jOOQ code generation needs a pgvector-enabled Postgres at build
  time, which breaks `docker compose up --build` (no Docker inside the image
  build) unless generated sources are committed and checked, and the `vector`
  type needs a custom binding. For three tables and a handful of queries that
  setup costs more than the type safety returns before the deadline.
- Rejected alternative, and why: jOOQ (see the superseded entry below);
  JPA/Hibernate (vector and full-text queries fight the ORM); Spring AI
  `PgVectorStore` (a fixed table with JSON metadata, no full-text search, and
  no control over grouping chunks into documents).
- Constraint this creates: SQL is not checked at compile time, so every query
  is covered by Testcontainers integration tests. The app never reads
  embeddings back; it only writes them and passes the query vector. Batch
  inserts of chunks may use `JdbcTemplate`; all JDBC APIs stay in repository
  packages.

## 2026-12-17: Demo is served over plain HTTP

- Decision: the deployed demo is reached over plain HTTP on the EC2 public
  address, protected by an access key in a request header.
- Reason: no domain is available for this project, so no trusted TLS
  certificate can be issued. The demo holds sample data only.
- Rejected alternative, and why: HTTPS via Caddy on a subdomain (no domain
  available for this project); a self-signed certificate (reviewers would
  have to disable TLS verification, which is worse than an honest HTTP note).
- Constraint this creates: the access key travels in clear text. It is a
  demo-only key, rotated after the review; the OpenAI account has a spending
  limit; the instance is stopped after the review. The README says all of
  this. Production would terminate TLS at a load balancer. The access-key
  header is declared as an `apiKey` security scheme in springdoc, so
  reviewers can use the Authorize button in Swagger UI. The access-key filter
  ships with feature 2, so no endpoint is ever open on the public IP. The
  header is `X-API-Key`; health, Swagger UI and API docs are exempt; a
  missing or wrong key returns 401. The filter is active only when
  `app.security.access-key` is set, and the `demo` profile refuses to start
  without it.

## 2026-12-17: Deploy on one EC2 instance with docker-compose (partly superseded)

Superseded in part by "Instance access through SSM, no SSH" (2026-12-21):
the instance has no SSH, so deploying "over SSH from the one allowed IP"
and "SSH from one IP" in the constraint no longer hold. The rest stands.

- Decision: the demo runs on a single EC2 t3.small instance (x86, 2 GB RAM)
  with docker-compose: the app image plus Postgres with pgvector in a
  container, data in a named volume. GitHub Actions only builds a
  `linux/amd64` image and pushes it to GHCR; the image is public, since it
  holds no secrets. Deploying is a manual `docker compose pull` and
  `docker compose up --no-build` over SSH from the one allowed IP. The JVM
  heap is capped (about 512 MB). A bare skeleton is deployed as feature 3,
  right after the first endpoint and the access key.
- Reason: Nevis job postings ask for AWS experience; this is the simplest
  AWS setup and reuses the local compose file. Building on the instance would
  run Gradle next to Postgres on 2 GB and can run out of memory. Deploying
  early surfaces deployment problems well before the deadline.
- Rejected alternative, and why: ECS Fargate + RDS (hours of IAM, networking
  and RDS setup that the review does not assess; described in the README as
  the production path); Render/Fly.io (not AWS); `docker compose up --build`
  on the instance (memory); deploying from CI (puts SSH or AWS credentials
  in GitHub for a one-off demo); a t4g arm64 instance (needs a multi-arch
  build for a small saving).
- Constraint this creates: the compose file has both `build` (local) and
  `image` (EC2 runs `pull` and `up --no-build`). Port 5432 is never
  published, locally or on EC2: local development runs the app in compose too
  (`docker compose up --build`), and tests use Testcontainers. The security
  group opens only the app port and SSH from one IP.
  Demo data is loaded by `scripts/seed.sh <base-url> [access-key]`, which
  posts fixture clients and documents through the API (the real pipeline, no
  OpenAI calls at startup). The OpenAI key and the access key live only in
  `.env` on the instance. The image is built by a multi-stage Dockerfile on
  `eclipse-temurin:21-jre` with `curl` installed for the compose
  healthcheck (buildpack and distroless images have no `curl`).

## 2026-12-17: Persistence with jOOQ (superseded)

- Superseded by: "Persistence with Spring JdbcClient" above.
- Decision: jOOQ with generated code, schema managed by Flyway migrations.
  The pgvector `vector` column is mapped with a custom jOOQ binding
  (`float[]`); pgvector and full-text operators (`<=>`, `@@`,
  `websearch_to_tsquery`, `ts_rank_cd`) are written as jOOQ plain SQL
  templates.
- Reason: type-safe SQL that stays close to what runs in Postgres; vector and
  full-text queries are SQL-heavy.
- Rejected alternative, and why: JdbcClient (no type safety for CRUD);
  JPA/Hibernate (vector and full-text queries fight the ORM).
- Constraint this creates: code generation needs a Postgres with the pgvector
  extension at build time.

## 2026-12-17: Hybrid document search in the first submission

- Decision: document search combines vector search over chunks with
  Postgres full-text search, merged with Reciprocal Rank Fusion (k = 60,
  equal weights, ties broken by id). Vector hits are filtered by a similarity
  threshold before fusion. Full-text search uses the `english` configuration
  (`websearch_to_tsquery('english', q)`); the document's `tsvector` gives
  weight A to title, summary, document type and tags, and weight B to
  content. It is built in the INSERT, since documents are never updated.
- Reason: embeddings miss exact strings (account numbers, names, codes);
  full-text search misses synonyms. RRF merges by rank, so the two
  incomparable scores never need normalizing.
- Rejected alternative, and why: vector-only search (fails on exact
  identifiers); score normalization (fragile).
- Constraint this creates: `/search` reports `matched_by` (semantic, keyword)
  instead of a raw score for documents. The fusion is a pure function with
  unit tests. If the query cannot be embedded (OpenAI unavailable), search
  falls back to keyword-only results and sets the response header
  `X-Search-Mode: keyword-only` instead of failing. The header is declared on
  `/search` in springdoc and described in the README.

## 2026-12-17: Enrich documents at indexing time

- Decision: on document creation, one LLM call with structured output returns
  `summary`, `document_type` and 3-8 `tags` (what the document can serve as,
  for example "proof of address"). Summary, type and tags form one extra
  "profile" chunk with its own embedding, and are included in the full-text
  vector with weight A.
- Reason: the brief's example ("address proof" must find "utility bill")
  relies on domain knowledge the raw text may not carry. Expanding the
  document once is cheaper than expanding every query. It also covers the
  optional summary.
- Rejected alternative, and why: query expansion or HyDE per search (an LLM
  call and latency on every query); one embedding per tag (short tags score
  far above content chunks and skew ranking; generic tags cause false
  positives).
- Constraint this creates: if enrichment fails, the document is saved without
  summary, type, tags and profile chunk, and stays searchable by content. If
  the profile chunk proves too diluted, split it into a summary vector and a
  short type-plus-tags vector.

## 2026-12-17: Chunked embeddings

- Decision: documents are split into chunks of about 400 tokens with about 50
  tokens overlap, each prefixed with the document title, stored in a
  `document_chunks` table. A document's score is its best chunk. Search takes
  the 50 nearest chunks through the HNSW index, then groups by document. The
  search sets `hnsw.ef_search` to 100 for its transaction with
  `set_config('hnsw.ef_search', CAST(? AS text), true)`, since `SET LOCAL`
  takes no bind parameter and `set_config` takes only text.
- Reason: one vector per document dilutes meaning and loses everything past
  the model's input limit; the best chunk also gives a snippet that shows why
  the document matched. `hnsw.ef_search` is the size of the candidate list
  an HNSW search keeps; at its default of 40 it is smaller than the 50
  candidates asked for, so a larger list gives better recall. (Changed on
  2026-12-18 with the human's approval. The earlier reason said 40 caps an
  index scan at 40 rows. That holds only with iterative scans off: pgvector
  1.0.0, the pinned version, defaults `hnsw.iterative_scan` to
  `strict_order` and returns all 50 rows; checked on a temporary table, 50
  rows at ef_search 40, 40 with iterative scans off.)
- Rejected alternative, and why: one vector per document, truncated (diluted,
  loses the tail); grouping over the whole table (bypasses the HNSW index).
- Constraint this creates: the similarity threshold is in config and is
  calibrated on the recorded fixture data.

## 2026-12-17: External embedding API (OpenAI)

- Decision: embeddings from OpenAI `text-embedding-3-small` (1536
  dimensions) and enrichment from a small OpenAI chat model, both through
  Spring AI.
- Reason: Nevis asks for a simple solution; an external API is the simplest
  to build and gives better quality than a small local model. The
  assignment's contact confirmed on 2026-12-17 that an external provider is fine.
- Rejected alternative, and why: a local ONNX model in the JVM via Spring AI
  Transformers (heavier image, weaker quality, chunk length limits).
- Constraint this creates: running the project needs an API key (via `.env`,
  never committed), and document text is sent to OpenAI. The README gives the
  production path for client data: keep it inside the company's own cloud
  account (for example Bedrock embeddings in AWS, behind the same Spring AI
  interface), a zero-data-retention agreement with the provider, or a
  self-hosted embedding model. Tests run on recorded outputs (see above).
  Without a key the app still starts: compose passes
  `${OPENAI_API_KEY:-not-set}`, so a missing or empty key becomes the
  placeholder `not-set`; the gateways treat a blank key the same way and fail
  fast without calling OpenAI; client creation
  and keyword-only search work, and document creation returns 503 with a
  message that the key is not set. The README points to the demo for trying
  everything without a key. The `demo` profile refuses to start with a blank
  or `not-set` key. Tests set the key to `test` so the gateways reach the
  recorded fakes.

## 2026-12-17: API surface limited to the brief

- Decision: only `POST /clients`, `POST /clients/{id}/documents` and
  `GET /search`. Creation returns 201 with the created object in the body, no
  `Location` header, no extra GET endpoints. JSON is snake_case; errors use
  `ProblemDetail` (RFC 9457), including Spring MVC's own 400s. Document creation is synchronous and takes
  seconds (one LLM call plus embedding calls).
- Reason: the brief defines these endpoints and values simplicity.
- Rejected alternative, and why: adding GET endpoints so `Location` points to
  a real resource (scope the brief did not ask for).
- Constraint this creates: document creation first checks the content
  length (400) and that the client exists (404), both before any OpenAI
  call, then runs enrichment and embeddings,
  then writes everything in one transaction; if embedding fails it returns
  503 and nothing is saved. Content longer than 100,000 characters (the
  config default) returns 400; `DocumentService` checks it, since `@Size`
  cannot read a configured value, and the README and tests use the same
  limit. Email is stored as given, with a unique index on `lower(email)`, so
  a duplicate in any letter case returns 409; only a unique violation
  (`DuplicateKeyException`) is reported as 409. A missing or null
  `social_links` is stored as an empty list, and its items must be non-blank
  strings (`[null]` returns 400). A malformed UUID in the path and
  other invalid input return 400.

## 2026-12-17: Client search is lexical

- Decision: every whitespace-separated word of `q` must match at least one of
  first name, last name, email or description (case-insensitive ILIKE; `\`,
  `%` and `_` escaped, backslash first, with an explicit `ESCAPE`), so
  "John NevisWealth" finds John at `neviswealth.com`. No typo tolerance.
- Reason: the brief asks for matches in these fields ("NevisWealth" finds
  `john.doe@neviswealth.com`), not semantic matching.
- Rejected alternative, and why: matching `q` as one substring (multi-word
  queries find nothing); `pg_trgm` typo tolerance (listed in the README as a
  next step).
- Constraint this creates: every search scans the clients table, which is
  fine at demo scale. A `pg_trgm` GIN index speeds up ILIKE without changing
  results, so it is both the scaling fix and the base for typo tolerance.

## 2026-12-17: Stack

- Decision: Java 21, Gradle Kotlin DSL, Spring Boot 4.2, Spring AI 2.1.0,
  springdoc-openapi 3.x (Swagger from code), Spring Boot Actuator (health
  check for compose and the demo), Postgres with pgvector, Flyway,
  JUnit 5, ArchUnit (boundary checks from `ARCHITECTURE.md`), Testcontainers
  (`pgvector/pgvector` image), JaCoCo (a coverage report as a guide, with no
  threshold gate), Spotless, Gradle dependency locking, GitHub Actions
  running `./gradlew check`.
- Reason: Spring AI 2.1.0 is the current stable line and requires Spring
  Boot 4.2; springdoc 3.x is the line for Boot 4.
- Rejected alternative, and why: Spring Boot 4.1 with Spring AI 2.0.x (still
  supported, but the older line of both); Spring Boot 4.0 (open-source
  support ends on 2026-12-31, during the review); Spring Boot 3.5 with
  Spring AI 1.1 (open-source support ended on 2026-06-30).
- Constraint this creates: the init session confirms a springdoc 3.x release
  that works with Boot 4.2. If there is none, fall back to Boot 4.1 with
  Spring AI 2.0.x and record that as a new entry. Move to a newer Boot line
  only once Spring AI lists it as supported.

## 2026-12-17: Full harness-rules process

- Decision: the repo follows the MeetClient harness-rules in full: an init
  session that writes no feature code, then one feature per session from
  `feature_list.json`. `CLAUDE.md`, `ARCHITECTURE.md`, `PROGRESS.md`,
  `DECISIONS.md`, `feature_list.json` and `init.sh` stay in the public repo.
- Reason: Nevis encourages using LLMs; a disciplined agent workflow is part of
  the submission and a topic for the functional interview.
- Rejected alternative, and why: T1 only, just `CLAUDE.md` (no cross-session
  state for nine features built over several sessions).
- Constraint this creates: the README stays the reviewer's entry point. It
  leads with the API and the two brief examples; ranking details and the
  harness come after them.
  `feature_list.json` is the only source of scope; testing conventions live
  in `docs/TESTING.md`, and the definition of done and human-only actions
  in `CLAUDE.md`. Claude Code runs locally with Docker (Testcontainers), and
  `.claude/settings.json` denies reading `.env`, SSH, force-push and the
  fixture recorder. Features, one session each: F1 create client; F2 access
  key and `demo` profile; F3 CI image and skeleton deploy; F4 AI gateways,
  chunker and recorded fixtures; F5 document creation; F6 client search; F7
  keyword document search; F8 semantic leg, RRF and calibration; F9 README,
  Swagger, seed script and final deploy. `scripts/e2e.sh` starts with F1 and
  grows with each feature.
