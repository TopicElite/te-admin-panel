plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.spring") version "2.4.21"
    kotlin("plugin.jpa") version "2.4.21"
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "de.topicelite"
version = (findProperty("version") as String?)?.takeIf { it != "unspecified" } ?: "1.1.0-SNAPSHOT"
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
    implementation("net.dv8tion:JDA:6.7.0")

    // Twitch (Helix + ClientHelper-Polling für Live-/Titel-Events)
    implementation("com.github.twitch4j:twitch4j:1.27.0")
    // JDA 6 zieht okhttp-jvm:5.x, twitch4j dagegen okhttp:4.12 — beide Jars enthalten die
    // okhttp3-Klassen, im Fat-Jar gewinnt sonst zufällig eines davon. Ab 5.x ist "okhttp" nur
    // noch ein Wrapper auf "okhttp-jvm", damit liegt jede Klasse wieder genau einmal vor.
    // Die BOM zieht auch logging-interceptor & Co. auf denselben Stand.
    // Version = mindestens die okhttp-jvm-Version, die JDA mitbringt (JDA 6.7.0 → 5.5.0); als
    // Plattform hebt die BOM okhttp-jvm mit an (heute 5.5.1). Bleibt die BOM dahinter, landen
    // okhttp-jvm (aus JDA) und der Wrapper "okhttp" (BOM-Stand) auf verschiedenen Versionen —
    // beim nächsten JDA-Update also mit anheben.
    implementation(platform("com.squareup.okhttp3:okhttp-bom:5.5.1"))
    implementation("com.squareup.okhttp3:okhttp")

    // User guide under /docs: the Markdown of docs/handbook/, rendered with escaped HTML (handbook/HandbookMarkdown.kt)
    implementation("org.commonmark:commonmark:0.33.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.33.0")

    //JSON Formatter
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")

    // Panel-DB: MariaDB, MySQL oder PostgreSQL — erkannt an spring.datasource.url (docs/database.md)
    runtimeOnly("com.mysql:mysql-connector-j")
    runtimeOnly("org.mariadb.jdbc:mariadb-java-client")
    runtimeOnly("org.postgresql:postgresql")
    // Schema der Panel-DB: src/main/resources/db/changelog/
    implementation("org.springframework.boot:spring-boot-starter-liquibase")

    // Game database queries built from the per-server schema mapping (gameschema/, docs/game-database.md).
    // Only the library: no Spring auto-configuration, every server gets its own DSLContext and dialect.
    implementation("org.jooq:jooq")

    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.hibernate.orm:hibernate-envers")
    implementation("org.springframework.session:spring-session-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.security:spring-security-oauth2-client")
    // ID-Token-Prüfung (Signatur über JWKS, iss, aud, nonce) für OIDC-Login-Anbieter (docs/login-providers.md)
    implementation("org.springframework.security:spring-security-oauth2-jose")
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter")
    implementation("org.apache.httpcomponents.client5:httpclient5")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    // Zeilen-Diff für den Verlauf der txAdmin-Configs (services/txadmin/TxAdminConfigService)
    implementation("io.github.java-diff-utils:java-diff-utils:4.18")
    // File access on game servers over SFTP (gameserver/ssh/SftpConnector): no shell or GNU tools needed on the server,
    // so the OpenSSH server of Windows works too. Ed25519 keys (the usual host and user keys) need the EdDSA provider.
    implementation("org.apache.sshd:sshd-sftp:2.20.1")
    implementation("net.i2p.crypto:eddsa:0.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")

    developmentOnly("org.springframework.boot:spring-boot-devtools")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test")
    // Schema-Tests gegen echte Datenbanken (src/test/.../persistence/)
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
    // with the default 512 MB the later database tests ran out of memory. Older contexts are closed instead.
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
