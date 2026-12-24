plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.spring") version "2.4.21"
    kotlin("plugin.jpa") version "2.4.21"
    id("org.springframework.boot") version "4.2.1"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "de.topicelite"
version = (findProperty("version") as String?)?.takeIf { it != "unspecified" } ?: "1.2.0-rc.1"
description = "TE Admin Panel"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("net.dv8tion:JDA:6.8.0")

    // Twitch (Helix + ClientHelper polling for live and title events)
    implementation("com.github.twitch4j:twitch4j:1.27.0")
    // JDA 6 pulls okhttp-jvm:5.x, twitch4j pulls okhttp:4.12 - both jars contain the okhttp3
    // classes, and in the fat jar one of them would win at random. From 5.x on "okhttp" is only a
    // wrapper around "okhttp-jvm", so every class is there exactly once.
    // The BOM also aligns logging-interceptor and friends.
    // Version = at least the okhttp-jvm version JDA brings; as a platform the BOM raises okhttp-jvm
    // too. If the BOM falls behind, okhttp-jvm (from JDA) and the wrapper "okhttp" (BOM version)
    // end up on different versions - so raise it with every JDA update.
    implementation(platform("com.squareup.okhttp3:okhttp-bom:5.5.1"))
    implementation("com.squareup.okhttp3:okhttp")

    // User guide under /docs: the Markdown of docs/handbook/, rendered with escaped HTML (handbook/HandbookMarkdown.kt)
    implementation("org.commonmark:commonmark:0.33.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.33.0")

    // JSON formatter
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")

    // Panel database: MariaDB, MySQL or PostgreSQL, detected from spring.datasource.url (docs/database.md)
    runtimeOnly("com.mysql:mysql-connector-j")
    runtimeOnly("org.mariadb.jdbc:mariadb-java-client")
    runtimeOnly("org.postgresql:postgresql")
    // Schema of the panel database: src/main/resources/db/changelog/
    implementation("org.springframework.boot:spring-boot-starter-liquibase")

    // Game database queries built from the per-server schema mapping (gameschema/, docs/game-database.md).
    // Only the library: no Spring auto-configuration, every server gets its own DSLContext and dialect.
    implementation("org.jooq:jooq")

    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.hibernate.orm:hibernate-envers")
    implementation("org.springframework.session:spring-session-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.security:spring-security-oauth2-client")
    // ID token check (signature via JWKS, iss, aud, nonce) for OIDC login providers (docs/login-providers.md)
    implementation("org.springframework.security:spring-security-oauth2-jose")
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter")
    implementation("org.apache.httpcomponents.client5:httpclient5")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    // Line diff for the history of the txAdmin configs (services/txadmin/TxAdminConfigService)
    implementation("io.github.java-diff-utils:java-diff-utils:4.18")
    // File access on game servers over SFTP (gameserver/ssh/SftpConnector): no shell or GNU tools needed on the server,
    // so the OpenSSH server of Windows works too. Ed25519 keys (the usual host and user keys) need the EdDSA provider.
    implementation("org.apache.sshd:sshd-sftp:2.21.0")
    implementation("net.i2p.crypto:eddsa:0.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")
    // Build attestations of release files before a one-click update (services/update/ArtifactVerifier): Sigstore
    // bundles as GitHub stores them, certificate identity = the release workflow at its tag.
    implementation("dev.sigstore:sigstore-java:2.4.0")

    developmentOnly("org.springframework.boot:spring-boot-devtools")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test")
    // Schema tests against real databases (src/test/.../persistence/)
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-mariadb")
    testImplementation("org.testcontainers:testcontainers-mysql")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Script modules (docs/modules.md#script-modules): every folder script-modules/<module>/ adds its sources,
// resources and tests to the one panel JAR. No subproject; a missing folder (the public export ships only some)
// is simply not built. The user guide pages in script-modules/<module>/docs/handbook/ go into the JAR's handbook/.
val scriptModuleDirs: List<File> = file("script-modules").listFiles { f: File -> f.isDirectory }?.sortedBy { it.name }.orEmpty()

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
        freeCompilerArgs.addAll("-Xjsr305=strict")
        // Every Kotlin compilation (main, test, and with them the script modules) fails on a warning. A warning that
        // has to stay gets a @Suppress on the smallest element with a reason.
        allWarningsAsErrors.set(true)
    }
    sourceSets.named("main") { kotlin.srcDirs(scriptModuleDirs.map { it.resolve("src/main/kotlin") }) }
    sourceSets.named("test") { kotlin.srcDirs(scriptModuleDirs.map { it.resolve("src/test/kotlin") }) }
}

sourceSets {
    main { resources.srcDirs(scriptModuleDirs.map { it.resolve("src/main/resources") }) }
    test { resources.srcDirs(scriptModuleDirs.map { it.resolve("src/test/resources") }) }
}

tasks.withType<JavaCompile> {
    options.release.set(25)
}

tasks.withType<Test> {
    useJUnitPlatform()
    // Every @SpringBootTest with its own configuration keeps a whole panel context in Spring's test cache;
    // with the default 512 MB the later database tests run out of memory. Older contexts are closed instead.
    maxHeapSize = "1g"
    systemProperty("spring.test.context.cache.maxSize", "4")
    // Like the panel (AdminPanelApplication): computed and stored in UTC, whatever the machine says.
    systemProperty("user.timezone", "UTC")
}

tasks.bootJar {
    archiveFileName.set("te-admin-panel.jar")
}

tasks.processResources {
    // The user guide of the website (docs/handbook/*.md) ships in the JAR, so /docs shows the guide of this version.
    from("docs/handbook") {
        into("handbook")
    }
    scriptModuleDirs.map { it.resolve("docs/handbook") }.filter { it.isDirectory }.forEach { pages ->
        from(pages) { into("handbook") }
    }
    filesMatching("application.properties") {
        filter<org.apache.tools.ant.filters.ReplaceTokens>(
            "tokens" to mapOf("version" to project.version.toString())
        )
    }
}
