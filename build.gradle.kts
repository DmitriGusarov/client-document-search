plugins {
	java
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
	id("com.diffplug.spotless") version "8.12.0"
	jacoco
}

group = "com.nevis"
version = "0.0.1-SNAPSHOT"
description = "Search API across clients and their documents"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

repositories {
	mavenCentral()
}

extra["springAiVersion"] = "2.1.0"

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-jdbc")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.flywaydb:flyway-database-postgresql")
	implementation("org.springframework.ai:spring-ai-starter-model-openai")
	implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.3.0")
	implementation("com.pgvector:pgvector:0.1.6")
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-jdbc-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.springframework.ai:spring-ai-spring-boot-testcontainers")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
	testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

dependencyManagement {
	imports {
		mavenBom("org.springframework.ai:spring-ai-bom:${property("springAiVersion")}")
	}
}

tasks.withType<Test> {
	useJUnitPlatform()
	// Environment variables outrank every properties file, so a developer's exported
	// .env would switch on the access key or the demo profile inside the tests.
	environment.remove("APP_SECURITY_ACCESS_KEY")
	environment.remove("SPRING_PROFILES_ACTIVE")
}

spotless {
	java {
		target("src/**/*.java")
		googleJavaFormat("2.0.0")
		removeUnusedImports()
	}
}

// A coverage report to read, with no threshold gate (DECISIONS.md, "Stack").
tasks.test {
	finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
	dependsOn(tasks.test)
	reports {
		html.required = true
		xml.required = false
	}
}

// feature_list.json is the only source of scope; the harness rules for it are
// enforced here, not remembered (harness-rules STA-06 to STA-08).
val checkFeatureList by tasks.registering {
	description = "Validates feature_list.json against the harness rules."
	group = "verification"
	val featureFile = layout.projectDirectory.file("feature_list.json").asFile
	inputs.file(featureFile)
	doLast {
		val states = listOf("not_started", "active", "blocked", "passing")
		val required = listOf("id", "behavior", "verification", "state", "evidence")
		val problems = mutableListOf<String>()
		fun problem(what: String, why: String, fix: String) {
			problems += "ERROR: $what\nWHY:   $why\nFIX:   $fix\n"
		}
		fun isBlank(value: Any?) = when (value) {
			null -> true
			is String -> value.isEmpty()
			is Collection<*> -> value.isEmpty()
			is Map<*, *> -> value.isEmpty()
			else -> false
		}

		val data = try {
			groovy.json.JsonSlurper().parse(featureFile)
		} catch (e: Exception) {
			throw GradleException(
				"ERROR: cannot read $featureFile: ${e.message}\n" +
					"WHY:   the feature list must be valid, machine-readable JSON (STA-06)\n" +
					"FIX:   restore the file from git or fix the JSON syntax",
			)
		}
		val features = (data as? Map<*, *>)?.get("features") as? List<*>
		if (features.isNullOrEmpty()) {
			throw GradleException(
				"ERROR: no \"features\" array found\n" +
					"WHY:   the feature list is the single source of scope (STA-06)\n" +
					"FIX:   use the shape {\"features\": [{...}, ...]}",
			)
		}

		val seen = mutableSetOf<Any>()
		val active = mutableListOf<Any>()
		features.forEachIndexed { index, item ->
			if (item !is Map<*, *>) {
				problem(
					"feature #${index + 1} is not an object",
					"every feature needs id, behavior, verification, state, evidence (STA-06)",
					"replace it with an object that has those five fields",
				)
				return@forEachIndexed
			}
			val id = item["id"]?.takeUnless { isBlank(it) } ?: "#${index + 1}"
			for (field in required) {
				if (field !in item) {
					problem(
						"feature $id has no \"$field\" field",
						"a feature without behavior, verification and state cannot be scheduled or judged (STA-06)",
						"add \"$field\" to feature $id",
					)
				}
			}
			if (!seen.add(id)) {
				problem("duplicate feature id $id", "evidence and handoffs refer to features by id", "give each feature a unique id")
			}
			if (isBlank(item["behavior"])) {
				problem(
					"feature $id has an empty behavior",
					"the behavior is what tells the agent what to build (STA-06)",
					"describe the user-visible behavior in one sentence",
				)
			}
			if (isBlank(item["verification"])) {
				problem(
					"feature $id has no verification",
					"without a verification the agent invents its own meaning of \"done\" (STA-06)",
					"add the exact command or steps that prove the behavior",
				)
			}
			val state = item["state"]
			if (state != null && state !in states) {
				problem("feature $id has state \"$state\"", "only four states exist (STA-07)", "use one of: ${states.joinToString()}")
			}
			if (state == "active") active += id
			if (state == "passing" && isBlank(item["evidence"])) {
				problem(
					"feature $id is passing with no evidence",
					"passing is allowed only after verification ran and was recorded (STA-08)",
					"run the verification for $id, record the result in \"evidence\", or set the state back to \"active\"",
				)
			}
			if (state == "blocked" && isBlank(item["notes"])) {
				problem("feature $id is blocked with no explanation", "the next session needs to know what the blocker is", "describe the blocker in \"notes\"")
			}
		}
		if (active.size > 1) {
			problem(
				"${active.size} features are active: ${active.joinToString()}",
				"only one feature may be in progress at a time (STA-07)",
				"finish or block the current feature; set the others back to \"not_started\"",
			)
		}
		if (problems.isNotEmpty()) {
			throw GradleException("feature_list.json is invalid:\n\n" + problems.joinToString("\n"))
		}
		val counts = states.joinToString { state -> "${features.count { (it as Map<*, *>)["state"] == state }} $state" }
		logger.lifecycle("OK: feature_list.json: ${features.size} features ($counts)")
	}
}

// Human only: calls OpenAI with the key in OPENAI_API_KEY and costs money (docs/TESTING.md).
// Rewrites the recordings that the test fakes serve; run it after any change to chunking,
// the enrichment prompt, a model or the corpus, then run ./gradlew check.
tasks.register<JavaExec>("recordFixtures") {
	group = "verification"
	description = "Records real OpenAI outputs for the test corpus (needs OPENAI_API_KEY; costs money)."
	classpath = sourceSets["test"].runtimeClasspath
	mainClass.set("com.nevis.searchservice.fakeai.FixtureRecorder")
	args(
		"src/test/resources/fixtures/corpus.json",
		"src/test/resources/fixtures/openai-recordings.json",
	)
	// -PmissingOnly: keep every recorded answer, record only texts that have none (a new query).
	if (providers.gradleProperty("missingOnly").isPresent) {
		args("--missing-only")
	}
}

tasks.check {
	dependsOn(tasks.jacocoTestReport, checkFeatureList)
}

// Every resolved version is pinned in gradle.lockfile. After changing a
// dependency, refresh it with: ./gradlew resolveAndLockAll --write-locks
dependencyLocking {
	lockAllConfigurations()
}

tasks.register("resolveAndLockAll") {
	description = "Resolves every configuration so --write-locks records all of them."
	notCompatibleWithConfigurationCache("resolves configurations at execution time")
	doFirst {
		require(gradle.startParameter.isWriteDependencyLocks) {
			"run it as: ./gradlew resolveAndLockAll --write-locks"
		}
	}
	doLast {
		configurations.filter { it.isCanBeResolved }.forEach { it.resolve() }
	}
}
