package com.nevis.searchservice.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import java.util.Arrays;

/**
 * The hard dependency rules from ARCHITECTURE.md. Main classes only, so test fakes that implement
 * Spring AI interfaces are not checked.
 */
@AnalyzeClasses(
    packages = ArchitectureTest.ROOT,
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  static final String ROOT = "com.nevis.searchservice";

  private static final String[] DOMAINS = {"client", "document", "search"};

  /** The domains that own tables; search reads through the other two. */
  private static final String[] DOMAINS_WITH_TABLES = {"client", "document"};

  /** Spring's JDBC support and the JDK's own, so no interface or DataSource slips past. */
  private static final String[] JDBC_PACKAGES = {
    "org.springframework.jdbc..", "java.sql..", "javax.sql.."
  };

  @ArchTest
  static final ArchRule layers =
      layeredArchitecture()
          .consideringOnlyDependenciesInLayers()
          .withOptionalLayers(true)
          .layer("Web")
          .definedBy(ROOT + ".*.web..")
          .layer("Service")
          .definedBy(ROOT + ".*.service..")
          .layer("Repository")
          .definedBy(ROOT + ".*.repository..")
          .layer("Ai")
          .definedBy(ROOT + ".ai..")
          .whereLayer("Web")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Service")
          .mayOnlyBeAccessedByLayers("Web", "Service")
          .whereLayer("Repository")
          .mayOnlyBeAccessedByLayers("Service")
          .whereLayer("Ai")
          .mayOnlyBeAccessedByLayers("Service")
          .because(
              "dependencies point web -> service -> repository, and only services call ai, so"
                  + " no repository can hold a transaction open across an OpenAI call. FIX: move"
                  + " the call into the domain's service and pass plain values down");

  @ArchTest
  static final ArchRule springAiOnlyInAi =
      noClasses()
          .that()
          .resideOutsideOfPackage(ROOT + ".ai..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.springframework.ai..")
          .because(
              "swapping the model provider must be a change inside the ai package. FIX: add or"
                  + " extend a gateway in "
                  + ROOT
                  + ".ai and call it from a service");

  @ArchTest
  static final ArchRule leavesDependOnNoDomain =
      noClasses()
          .that()
          .resideInAnyPackage(ROOT + ".common..", ROOT + ".ai..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(domainPackages())
          .because(
              "common and ai are leaves that every domain uses; a dependency back creates a"
                  + " cycle. FIX: define a base type in common (for example a base exception) and"
                  + " subclass it in the domain");

  @ArchTest static final ArchRule repositoriesOnlyFromOwnService = ownServiceOnly();

  @ArchTest
  static final ArchRule domainDirection =
      CompositeArchRule.of(
              noClasses()
                  .that()
                  .resideInAPackage(ROOT + ".client..")
                  .should()
                  .dependOnClassesThat()
                  .resideInAnyPackage(ROOT + ".document..", ROOT + ".search.."))
          .and(
              noClasses()
                  .that()
                  .resideInAPackage(ROOT + ".document..")
                  .should()
                  .dependOnClassesThat()
                  .resideInAPackage(ROOT + ".search.."))
          .because(
              "domains depend only along search -> document -> client. FIX: call the service of"
                  + " a domain further down that chain, or move the logic to the domain that owns"
                  + " the data");

  @ArchTest
  static final ArchRule noCycles =
      slices()
          .matching(ROOT + ".(*)..")
          .should()
          .beFreeOfCycles()
          .because(
              "a cycle between top-level packages breaks the domain direction. FIX: remove the"
                  + " dependency that points back up the chain");

  @ArchTest
  static final ArchRule jdbcOnlyInRepositories =
      noClasses()
          .that()
          .resideOutsideOfPackage(ROOT + ".*.repository..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(JDBC_PACKAGES)
          .because(
              "SQL lives in repositories only, where integration tests cover every query. FIX:"
                  + " move the query into the domain's repository");

  @ArchTest
  static final ArchRule transactionsOnlyInRepositories =
      noClasses()
          .that()
          .resideOutsideOfPackage(ROOT + ".*.repository..")
          .should()
          .dependOnClassesThat()
          .haveNameMatching(
              "org\\.springframework\\.transaction\\.annotation\\.Transactional"
                  + "|jakarta\\.transaction\\.Transactional"
                  + "|org\\.springframework\\.transaction\\.support\\.Transaction(Template|Operations)"
                  + "|org\\.springframework\\.transaction\\.PlatformTransactionManager")
          .because(
              "a transaction opened in a service would stay open across OpenAI calls that take"
                  + " seconds. FIX: open it in one repository method that does all the writes");

  @ArchTest
  static final ArchRule domainRecordsArePlainValues =
      noClasses()
          .that()
          .resideInAnyPackage(domainRootPackages())
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(plus(JDBC_PACKAGES, "org.springframework.."))
          .because(
              "the records in a domain's root package are plain values that every layer and other"
                  + " domains share. FIX: map from JDBC or Spring types in the repository or the"
                  + " web layer, and keep the record to JDK types");

  @ArchTest static final ArchRule webCallsOnlyOwnService = webOwnServiceOnly();

  private static ArchRule webOwnServiceOnly() {
    CompositeArchRule rule = null;
    for (String domain : DOMAINS) {
      String[] otherServices =
          Arrays.stream(DOMAINS)
              .filter(other -> !other.equals(domain))
              .map(other -> ROOT + "." + other + ".service..")
              .toArray(String[]::new);
      ArchRule domainRule =
          noClasses()
              .that()
              .resideInAPackage(ROOT + "." + domain + ".web..")
              .should()
              .dependOnClassesThat()
              .resideInAnyPackage(otherServices);
      rule = rule == null ? CompositeArchRule.of(domainRule) : rule.and(domainRule);
    }
    return rule.because(
        "an endpoint calls only its own domain's service; that service calls other domains. FIX:"
            + " add a method to the own domain's service that calls the other one");
  }

  private static String[] domainRootPackages() {
    return Arrays.stream(DOMAINS).map(domain -> ROOT + "." + domain).toArray(String[]::new);
  }

  private static String[] plus(String[] packages, String extra) {
    String[] all = Arrays.copyOf(packages, packages.length + 1);
    all[packages.length] = extra;
    return all;
  }

  private static ArchRule ownServiceOnly() {
    CompositeArchRule rule = null;
    for (String domain : DOMAINS_WITH_TABLES) {
      ArchRule domainRule =
          classes()
              .that()
              .resideInAPackage(ROOT + "." + domain + ".repository..")
              .should()
              .onlyHaveDependentClassesThat()
              .resideInAnyPackage(
                  ROOT + "." + domain + ".service..", ROOT + "." + domain + ".repository..");
      rule = rule == null ? CompositeArchRule.of(domainRule) : rule.and(domainRule);
    }
    return rule.because(
        "a domain's tables are reached only through its own service. FIX: call that domain's"
            + " service instead of its repository");
  }

  private static String[] domainPackages() {
    String[] packages = new String[DOMAINS.length];
    for (int i = 0; i < DOMAINS.length; i++) {
      packages[i] = ROOT + "." + DOMAINS[i] + "..";
    }
    return packages;
  }
}
