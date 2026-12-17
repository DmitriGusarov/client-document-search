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
}

spotless {
	java {
		target("src/**/*.java")
		googleJavaFormat()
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
// enforced here, not remembered (STA-06 to STA-08).
val checkFeatureList by tasks.registering(Exec::class) {
	description = "Validates feature_list.json against the harness rules."
	group = "verification"
	inputs.files("feature_list.json", "scripts/check-feature-list.py")
	outputs.upToDateWhen { false }
	commandLine("python3", "scripts/check-feature-list.py", "feature_list.json")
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
