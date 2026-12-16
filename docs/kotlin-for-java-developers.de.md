# Kotlin für Java-Entwickler

Das Panel ist in Kotlin geschrieben. Wenn du Java und Spring kennst, kennst du das meiste schon: Kotlin
läuft auf derselben JVM, nutzt dieselben Bibliotheken (Spring Boot, Hibernate, Jackson, JDA) und
dieselben Annotationen. Diese Seite behandelt die Handvoll Dinge, die dir in fast jeder Datei dieses
Projekts begegnen. Lies sie einmal durch und lass sie offen, während du an deiner ersten Änderung arbeitest.

Zum Weiterlesen: [Kotlin für Java-Entwickler](https://kotlinlang.org/docs/java-to-kotlin-idioms-strings.html)
in der offiziellen Dokumentation und [Spring Boot mit Kotlin](https://spring.io/guides/tutorials/spring-boot-kotlin).

## Werkzeuge

- **IntelliJ IDEA** (die Community-Edition reicht) versteht Kotlin von Haus aus. **Code → Convert Java
  File to Kotlin File** macht aus einem Java-Schnipsel Kotlin — ein guter Weg zum Lernen: in Java
  schreiben, umwandeln, dann aufräumen. Fügst du Java-Code in eine `.kt`-Datei ein, bietet IntelliJ
  dieselbe Umwandlung an.
- **Tools → Kotlin → Show Kotlin Bytecode → Decompile** zeigt, was aus einem Kotlin-Konstrukt in Java wird.
- Build und Tests laufen mit ganz normalem Gradle: `./gradlew build`. Eine eigene Kotlin-Installation
  brauchst du nicht.

## Die zehn Dinge, die du überall siehst

### 1. `val` und `var`, Typen hinter dem Namen

```kotlin
val name: String = "Anna"   // final String name = "Anna";
var count = 0               // int count = 0;  (Typ wird abgeleitet)
```

Nimm bevorzugt `val`. Typen werden abgeleitet, wenn sie offensichtlich sind.

### 2. Null-Sicherheit

Ein Typ ohne `?` kann nie `null` sein; das prüft der Compiler. Mit `?` darf er `null` sein, und du musst
das behandeln, bevor du ihn benutzt.

```kotlin
val user: User? = repository.findByDiscordId(id)

user?.name                    // null, wenn user null ist (keine NullPointerException)
user?.name ?: "unknown"       // „Elvis": ein Standardwert, wenn die linke Seite null ist
user ?: return "redirect:/users"   // früh aussteigen, wenn es keinen user gibt
user!!.name                   // „Ich bin sicher, dass es nicht null ist" – vermeiden; wirft, wenn du dich irrst
```

`?.let { … }` führt den Block nur aus, wenn der Wert nicht `null` ist, mit dem Wert als `it`:

```kotlin
block?.let { model.addAttribute("block", it) }
```

Werte aus Java-Code (JDA, Spring) haben „Plattformtypen": Der Compiler kann nicht wissen, ob sie `null`
sind. Behandle sie als nullable, wenn die Java-Dokumentation sagt, dass sie es sein können.

### 3. Klassen, Konstruktoren und Spring-Injection

Der primäre Konstruktor ist Teil des Klassenkopfs. Spring injiziert seine Parameter — das ist die
Konstruktor-Injection, die du in Java von Hand schreiben würdest:

```kotlin
@Service
class ReportService(
    private val reports: IngameReportRepository,
    private val audit: PanelAuditEntryRepository,
) {
    fun latest(discordId: Long): List<IngameReport> = reports.findLatest(discordId)
}
```

Es gibt kein `@Autowired`, keine Felder zum Deklarieren und kein `new`: `ReportService(a, b)` erzeugt ein
Objekt. Klassen und Methoden sind standardmäßig `final`; der Gradle-Build öffnet Spring- und JPA-Klassen
für dich.

### 4. `data class`

Eine Data Class bekommt `equals`, `hashCode`, `toString` und `copy` geschenkt — wie ein Java-`record`,
nur dürfen ihre Properties auch `var` sein:

```kotlin
data class SampleRow(val name: String, val identifiers: String, val at: LocalDateTime?)

val changed = row.copy(name = "Clara")   // eine Kopie mit einem geänderten Feld
```

JPA-Entities sind in diesem Projekt normale Klassen (keine Data Classes), weil Hibernate veränderliche
Objekte mit Identität braucht.

### 5. Standard- und benannte Argumente

Statt Überladungen und Buildern:

```kotlin
fun search(filter: CharacterFilter, limit: Int, offset: Int = 0): List<GameCharacter>

search(filter, limit = 50)              // offset nimmt seinen Standardwert
IngameReport(reporterDiscordId = 7, topic = "RDM")   // nenne die Argumente, die du setzt
```

### 6. `when` statt `switch`

`when` ist ein Ausdruck und prüft, dass jeder Fall eines Enums oder einer Sealed Class behandelt ist:

```kotlin
val label = when (status) {
    ReportStatus.TICKET -> "Ticket opened"
    ReportStatus.REJECTED -> "Rejected"
    else -> "Saved"
}
```

### 7. `object`, `companion object` und Top-Level-Funktionen

Es gibt kein `static`. Nimm stattdessen eines davon:

```kotlin
object Paging {                      // ein Singleton: Paging.offset(page, size)
    fun offset(page: Int, size: Int): Int = …
}

class ItemImages {
    companion object {               // „statische" Mitglieder der Klasse
        const val PATH = "/item-images"
    }
}

fun slugOf(name: String) = …         // eine Funktion in einer Datei, keine Klasse nötig
```

### 8. Collections

Listen sind standardmäßig nur lesbar (`List`); `MutableList` lässt sich ändern. Die Standardbibliothek
hat die Stream-Operationen direkt an der Collection, ohne `.stream()` und `collect`:

```kotlin
val names = players.filter { it.online }.map { it.name }.sorted()
val byJob = characters.groupBy { it.job }
val total = rows.sumOf { it.amount }
```

`it` ist der implizite Name des einzigen Lambda-Parameters.

### 9. String-Templates und mehrzeilige Strings

```kotlin
"Report #$id from ${report.reporterName}"
"""
    SELECT id FROM ingame_report
    WHERE created_at > ?
""".trimIndent()
```

Bau nie SQL mit Templates aus Nutzereingaben: Werte gehen als Parameter hinein, Tabellen- und
Spaltennamen nur über die Schema-Zuordnung oder `SqlIdentifier.of(...)` ([Sicherheit](security.de.md)).

### 10. Extension Functions und Scope Functions

Eine Extension Function fügt einem bestehenden Typ eine Methode hinzu, ohne ihn zu ändern:

```kotlin
fun String.isDiscordId() = length in 17..20 && all { it.isDigit() }

"123456789012345678".isDiscordId()
```

Die Scope Functions `let`, `apply`, `also`, `run` und `with` führen einen Block auf einem Wert aus.
Meist brauchst du zwei: `?.let { }` (siehe Null-Sicherheit) und `apply { }`, um Properties direkt nach
dem Erzeugen eines Objekts zu setzen:

```kotlin
val server = GameServer().apply {
    name = "Test"
    kind = GameServerKind.TEST
}
```

## Exceptions und `runCatching`

Kotlin hat keine Checked Exceptions: Nichts zwingt dich, eine `IOException` zu fangen. Fang sie dort, wo
du etwas Sinnvolles tun kannst. `runCatching { … }` verpackt einen Aufruf in ein `Result`:

```kotlin
val version = runCatching { github.latestRelease() }.getOrNull()
```

## Tests

Tests nutzen JUnit 5 wie in Java. Funktionsnamen dürfen in Backticks Leerzeichen enthalten — das nutzt
dieses Projekt für lesbare Testnamen —, und die Assertions kommen aus `kotlin.test`:

```kotlin
@Test
fun `a rejected template survives the session`() {
    assertEquals(template, roundTrip(template))
}
```

## Templates und JavaScript

Thymeleaf-Templates und das JavaScript unter `src/main/resources/static/js` sind dieselben wie in jedem
Java-Projekt. Thymeleaf liest Kotlin-Properties wie Java-Getter: `${user.name}` ruft `getName()` auf.

## Wo du anfängst

- Ein kleiner Service mit seinem Test ist die beste erste Lektüre, z. B. `utils/Paging.kt`,
  `utils/SafePath.kt`, `discord/templates/TemplateRenderer.kt` und ihre Tests unter `src/test`.
- Wenn du nicht weißt, wie du etwas in Kotlin schreibst, schreib es in Java und wandle es in IntelliJ um —
  im Review hilft man dir, es idiomatisch zu machen. Eine funktionierende Änderung in nicht ganz perfektem
  Kotlin ist willkommen.
