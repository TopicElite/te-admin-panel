# Kotlin for Java developers

The panel is written in Kotlin. If you know Java and Spring, you already know most of it: Kotlin runs
on the same JVM, uses the same libraries (Spring Boot, Hibernate, Jackson, JDA) and the same
annotations. This page covers the handful of things you meet in almost every file of this project.
Read it once, then keep it open while you work on your first change.

Further reading: [Kotlin for Java developers](https://kotlinlang.org/docs/java-to-kotlin-idioms-strings.html)
in the official documentation, and [Spring Boot with Kotlin](https://spring.io/guides/tutorials/spring-boot-kotlin).

## Tooling

- **IntelliJ IDEA** (Community is enough) understands Kotlin out of the box. **Code → Convert Java
  File to Kotlin File** turns a Java snippet into Kotlin, which is a good way to learn: write it in
  Java, convert it, then tidy it up. Pasting Java code into a `.kt` file offers the same conversion.
- **Tools → Kotlin → Show Kotlin Bytecode → Decompile** shows what a Kotlin construct becomes in Java.
- Build and tests are plain Gradle: `./gradlew build`. You do not need a separate Kotlin install.

## The ten things you see everywhere

### 1. `val` and `var`, types after the name

```kotlin
val name: String = "Anna"   // final String name = "Anna";
var count = 0               // int count = 0;  (type inferred)
```

Prefer `val`. Types are inferred when they are obvious.

### 2. Null safety

A type without `?` can never be `null`; the compiler checks it. With `?` it may be `null`, and you have
to handle that before you use it.

```kotlin
val user: User? = repository.findByDiscordId(id)

user?.name                    // null if user is null (no NullPointerException)
user?.name ?: "unknown"       // "elvis": a default when the left side is null
user ?: return "redirect:/users"   // leave early when there is no user
user!!.name                   // "I am sure it is not null" – avoid; it throws if you are wrong
```

`?.let { … }` runs the block only when the value is not `null`, with the value as `it`:

```kotlin
block?.let { model.addAttribute("block", it) }
```

Values from Java code (JDA, Spring) have "platform types": the compiler cannot know whether they are
`null`. Treat them as nullable when the Java documentation says they can be.

### 3. Classes, constructors and Spring injection

The primary constructor is part of the class header. Spring injects its parameters — this is the
constructor injection you would write by hand in Java:

```kotlin
@Service
class ReportService(
    private val reports: IngameReportRepository,
    private val audit: PanelAuditEntryRepository,
) {
    fun latest(discordId: Long): List<IngameReport> = reports.findLatest(discordId)
}
```

There is no `@Autowired`, no fields to declare and no `new`: `ReportService(a, b)` creates an object.
Classes and methods are `final` by default; the Gradle build opens Spring and JPA classes for you.

### 4. `data class`

A data class gets `equals`, `hashCode`, `toString` and `copy` for free — like a Java `record`, but its
properties may also be `var`:

```kotlin
data class SampleRow(val name: String, val identifiers: String, val at: LocalDateTime?)

val changed = row.copy(name = "Clara")   // a copy with one field changed
```

JPA entities in this project are normal classes (not data classes), because Hibernate needs mutable
objects with identity.

### 5. Default and named arguments

Instead of overloads and builders:

```kotlin
fun search(filter: CharacterFilter, limit: Int, offset: Int = 0): List<GameCharacter>

search(filter, limit = 50)              // offset uses its default
IngameReport(reporterDiscordId = 7, topic = "RDM")   // name the arguments you set
```

### 6. `when` instead of `switch`

`when` is an expression and checks that every case of an enum or sealed class is handled:

```kotlin
val label = when (status) {
    ReportStatus.TICKET -> "Ticket opened"
    ReportStatus.REJECTED -> "Rejected"
    else -> "Saved"
}
```

### 7. `object`, `companion object` and top-level functions

There is no `static`. Use one of these instead:

```kotlin
object Paging {                      // a singleton: Paging.offset(page, size)
    fun offset(page: Int, size: Int): Int = …
}

class ItemImages {
    companion object {               // "static" members of the class
        const val PATH = "/item-images"
    }
}

fun slugOf(name: String) = …         // a function in a file, no class needed
```

### 8. Collections

Lists are read-only by default (`List`); `MutableList` can change. The standard library has the stream
operations directly on the collection, without `.stream()` and `collect`:

```kotlin
val names = players.filter { it.online }.map { it.name }.sorted()
val byJob = characters.groupBy { it.job }
val total = rows.sumOf { it.amount }
```

`it` is the implicit name of the single lambda parameter.

### 9. String templates and multi-line strings

```kotlin
"Report #$id from ${report.reporterName}"
"""
    SELECT id FROM ingame_report
    WHERE created_at > ?
""".trimIndent()
```

Never build SQL with templates from user input: values go in as parameters, table and column names only
through the schema mapping or `SqlIdentifier.of(...)` ([security](security.md)).

### 10. Extension functions and scope functions

An extension function adds a method to an existing type without changing it:

```kotlin
fun String.isDiscordId() = length in 17..20 && all { it.isDigit() }

"123456789012345678".isDiscordId()
```

The scope functions `let`, `apply`, `also`, `run` and `with` run a block on a value. You mostly need
two: `?.let { }` (see null safety) and `apply { }` to set properties right after creating an object:

```kotlin
val server = GameServer().apply {
    name = "Test"
    kind = GameServerKind.TEST
}
```

## Exceptions and `runCatching`

Kotlin has no checked exceptions: nothing forces you to catch an `IOException`. Catch where you can do
something useful. `runCatching { … }` wraps a call in a `Result`:

```kotlin
val version = runCatching { github.latestRelease() }.getOrNull()
```

## Tests

Tests use JUnit 5 like in Java. Function names may contain spaces in backticks, which this project
uses for readable test names, and assertions come from `kotlin.test`:

```kotlin
@Test
fun `a rejected template survives the session`() {
    assertEquals(template, roundTrip(template))
}
```

## Templates and JavaScript

Thymeleaf templates and the JavaScript under `src/main/resources/static/js` are the same as in any
Java project. Thymeleaf reads Kotlin properties like Java getters: `${user.name}` calls `getName()`.

## Where to start

- A small service with its test is the best first read, e.g. `utils/Paging.kt`, `utils/SafePath.kt`,
  `discord/templates/TemplateRenderer.kt` and their tests under `src/test`.
- If you are unsure how to write something in Kotlin, write it in Java and convert it in IntelliJ —
  the reviewer will help you make it idiomatic. A working change in imperfect Kotlin is welcome.
