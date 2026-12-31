# Changelog

All notable changes to this project will be documented in this file.

This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [0.5.3] - 2026-12-31

### Security

This release fixes several ways in which input from sources an application does not control could make the library or the command-line tool use far more memory, time or stack than the size of the input suggests, and one way in which the names of files could change what the command-line tool prints. It concerns:

- reading SnakeYAML data with codecs and types, and reading deeply nested data of any format with codecs;
- reading keys of maps and elements of sets with the `yaml-snakeyaml` format of the command-line tool, and copying them and writing them as text with `SnakeYamlOps`;
- file names in the output of the command-line tool;
- the Jackson libraries that the command-line tool bundles, which are updated for two vulnerabilities fixed upstream (see Dependencies below).

All users of 0.5.2 and earlier versions should upgrade to 0.5.3, in particular when they read YAML from sources they do not control, or run the command-line tool on files that others made. 0.5.3 changes no public API. It adds only parts that are no API and are marked `@ApiStatus.Internal`: the package `api.internal`, the method `SnakeYamlOps.newTally` with the interface `SharedReads.Source` that `SnakeYamlOps` now implements, the members `Conversions.MAX_MIXED_KEYS`, `Conversions.checkMixedKeys` and `Materialized.newTally` of the internal package `codec.internal`, and the class `TerminalText` of the command-line tool. Of the library modules, the code of `aether-datafixers-api` and `aether-datafixers-codec` changes; the POMs of the modules that declare Jackson name the new version (see Dependencies below).

### Fixed

- `Codecs.list` counts the list that it reads, and `fieldOf`, `optionalFieldOf`, record codecs and types count the value of each field that they read, for SnakeYAML data, wrapped by `SnakeYamlOps.wrap` or not, before they read it; the counts of one `parse`, and of one `decode` of a codec of this library such as a record codec, a pair or an alternative, add up. If reading the lists and maps at all their places would exceed `SnakeYamlOps.MAX_REPEATED_VALUES` and `MAX_REPEAT_FACTOR`, the limits of a conversion into Gson or Jackson, if the data is nested deeper than `SnakeYamlOps.MAX_DEPTH`, or if a list or map contains itself, the read returns an error result that names the limit before it builds anything. Documents that use aliases for a few shared values are read as before.
- `Codecs.list`, `fieldOf` and `optionalFieldOf` read lists and maps nested up to 128 levels inside each other, in any format. A deeper read returns an error result that names the limit, and so does every later read of a list, or of a field that is present, of the same `parse` or `decode`: `either` and `orElse` return this error instead of trying their alternative, and `optional` returns an error in place of an empty value. The same holds when the counts of SnakeYAML data exceed their limits. The default stack of a thread holds 128 levels for the common codecs of the library. On a thread with a smaller stack, or with codecs that wrap each level in many more codecs, the stack can end before 128 levels; then the read returns an error result where the library can catch the overflow, as a last resort, and otherwise the `StackOverflowError` reaches the caller (see `SECURITY.md`). When the stack is so close to its end that the error leaves the read, the next read on that thread still starts afresh and is not refused because of the earlier one. This holds for codecs of an application that refer to themselves to read a tree. Data nested deeper than 128 levels, which 0.5.2 read as long as the stack lasted, is refused.
- `SnakeYamlOps.createMap` writes a key that is a set, which SnakeYAML makes of a `!!set`, without calling itself for each level and counts its text against the 10,000,000 characters of the keys of one call, as a key that is a list or map. `SnakeYamlOps.wrap`, `unwrap`, `set` and the merge methods copy a set, and copy its elements as they copy the keys of a map, so that a set in a key counts against the limits of keys of the copy.
- The `yaml-snakeyaml` format of the command-line tool refuses a map or set with more than 100 keys or elements that share one hash code and that Java cannot order. The keys that merge keys bring into a map count for that map. The limit is checked before the map or set is built, and the message names its line and column, but no content of the file.
- `SnakeYamlOps.wrap`, `unwrap`, `set` and `remove` refuse a map with more than 100 keys that share one hash code and that Java cannot order with an `IllegalArgumentException`, and `mergeToMap` returns an error result for it. `wrap`, `unwrap`, `set`, the merge methods and a conversion of SnakeYAML data into SnakeYAML refuse a set with more than 100 such elements. A conversion writes map keys as text, so it builds no map of such keys.
- `migrate` and `validate` print each control character in the names of files, and in the messages of errors that name files, as their codes, a backslash, `u` and four hexadecimal digits in upper case, such as `\u001B` for an escape character: the C0 and C1 controls, DEL, the line and paragraph separators and the controls of the direction of text. This holds for their lines of output, the report of `migrate`, the stack traces of `--verbose` and the errors in the arguments that picocli prints. Exit codes are unchanged.

### Dependencies

- Jackson is updated from 2.19.0 to 2.22.4. The `fat` jar of the command-line tool contains Jackson, and two vulnerabilities that Jackson has fixed reach the tool: CVE-2026-85278 (GHSA-7vh9-hpf2-3qw2) in `jackson-dataformat-toml`, through the `toml-jackson` format, and CVE-2026-68498 (GHSA-649p-m576-vr99) in `jackson-core`, through the `json-jackson` format. `aether-datafixers-codec` and the Spring Boot starter declare Jackson as optional, so applications that use them choose their own Jackson version. `aether-datafixers-testkit` declares Jackson at compile scope, so its users get Jackson 2.22.4 on their test classpath unless they choose another version.
- With this update, the `toml-jackson` format of the command-line tool refuses a key longer than 50,000 characters. It refuses TOML nested deeper than 256 levels, the parts of dotted keys and table headers included, already in the parser, with the message of Jackson; the limit is still 256 levels. Keys of `yaml-jackson`, and the names of elements and attributes of `xml-jackson`, are read as before; `json-jackson` already refused names longer than 50,000 characters.

### Documentation

- `SECURITY.md` has a new section *Security Model*. It says which inputs are untrusted, which entry points protect against them, which limits hold there and what stays with the application, and that reports are judged against it. The table of supported versions lists the latest release candidate of 1.0.0.

---

## [0.5.2] - 2026-12-30

### Security

This release bounds two more ways in which a small YAML file made the `yaml-snakeyaml` format of the command-line tool use far more memory or time than its size suggests: merge keys such as `<<: *defaults`, and keys of maps that are lists, maps or sets. The limits are listed under Fixed below. In addition, `migrate` and `validate` go on with the next file when one file needs more memory or stack than the JVM has.

All users of the command-line tool of 0.5.1 and earlier versions should upgrade to 0.5.2, in particular when they migrate or validate YAML from sources they do not control. 0.5.2 changes no public API. Of the library modules, only `aether-datafixers-codec` changes, in the conversion of SnakeYAML data described under Fixed.

### Fixed

- The `yaml-snakeyaml` format of the command-line tool refuses a document whose merge keys, such as `<<: *defaults`, bring more than 262,144 entries into its maps and more than 2 times the entries that the document holds without them. A merge key copies every entry of the merged map, so that a few of them make a document many times as large as its text. Each merged map counts with all its entries, also when the merging map replaces some of them. Files with a few merges of small maps are read as before.
- The `yaml-snakeyaml` format of the command-line tool refuses a document in which the keys of maps and the elements of sets that are lists, maps or sets hold more than 1,000 values together, these lists, maps and sets included. This holds at any depth, for the elements of a `!!set` and for the keys of an `!!omap`. Reading many such keys, or long ones, took far longer than reading other data of the same size. Keys and elements that are texts, numbers, booleans, dates or null are not counted.
- Both limits are checked before any value of the document is built, and their messages name the limit, but no content of the file.
- `migrate` and `validate` report an `OutOfMemoryError` or a `StackOverflowError` that one file causes as the error of this file, for example `Not enough memory to process the file (Java heap space)`, and go on with the files after it. Until now, such a file ended the run without a summary, and the files after it were not processed.
- `convertTo` of `SnakeYamlOps` into `SnakeYamlOps` keeps a set, such as SnakeYAML reads for a `!!set`, as a set of the converted elements, null elements included. Until now, it became `null`. A migration converts the data that a fix leaves as it is, so the `yaml-snakeyaml` format of the command-line tool wrote every `!!set`, empty or not, as an empty object with the name of a Java class, and the elements were lost.
- The `yaml-snakeyaml` format of the command-line tool writes the null of `SnakeYamlOps`, which a migration puts where the data held `null`, as `null`. Until now, it wrote it as an empty object with the name of a Java class, which it could not read again.

---

## [0.5.1] - 2026-12-29

### Security

This release fixes the problems described in two security advisories, GHSA-gx87-5wwq-25c4 and GHSA-hr4x-mqh2-ggcv. Both concern data whose lists and maps occur in many places, as YAML aliases can make them, or are nested very deeply. All walks over data now keep their own stack and follow at most `MAX_DEPTH` levels, copies and conversions count the values of lists and maps that occur in several places before they build anything, and the command-line tool bounds what it reads and writes. The limits are listed under Changed and Fixed below.

All users of 0.5.0 and earlier versions should upgrade to 0.5.1, in particular applications that migrate YAML, JSON, TOML, or XML from sources they do not control. 0.5.1 changes no public API; it only adds the constants `MAX_DEPTH` of `GsonOps`, `JacksonJsonOps`, `JacksonYamlOps`, `JacksonTomlOps`, `JacksonXmlOps` and `SnakeYamlOps`, and `MAX_REPEATED_VALUES` and `MAX_REPEAT_FACTOR` of `SnakeYamlOps`, and the package `codec.internal`, which is no API. There is no configuration that gives the same protection on an older version.

### Changed

- A `maxSnapshotLength` of 0 in `DiagnosticOptions` now stands for a default length of at most 1,048,576 characters instead of no limit, for bounded output. The default of 10,000 characters is unchanged. A text, list or map that occurs in many places of the data could make a snapshot far longer than the data in memory.
- `SnakeYamlOps.wrap`, `SnakeYamlOps.unwrap`, the copies that `set` and the merge methods of `SnakeYamlOps` make, and `convertTo` of SnakeYAML data into SnakeYAML first count the values of the data written out in full. A list or map that occurs several times in the input, such as the target of a YAML alias or one default map that a fix puts into many entries, is copied for each place, as in 0.5.0, while the data written out in full holds at most `SnakeYamlOps.MAX_REPEATED_VALUES` (10,000,000) values or `SnakeYamlOps.MAX_REPEAT_FACTOR` (4) times its distinct values. Beyond that, as with nested aliases, it is copied or converted once and occurs several times in the result as one object, so that time and memory grow with the number of distinct lists and maps; `Yaml.dump` writes such a result with anchors and aliases, and serializing it to a format without aliases writes it once per occurrence. The result never shares a list or map with the input. Texts, numbers and other values that are no lists or maps stay shared as well, until the data is serialized. Keys of maps that are lists or maps are copied and converted at each place. `convertTo` of such data into the Gson, Jackson JSON, YAML, TOML and XML adapters builds a tree, as before: each place of a list or map gets a copy of its own, since programs change these trees in place. Before it builds anything, the conversion counts the values of the tree at every place, each list and map, empty ones included, and each value in them. The tree may hold at most `SnakeYamlOps.MAX_REPEATED_VALUES` (10,000,000) values, or `SnakeYamlOps.MAX_REPEAT_FACTOR` (4) times the distinct values of the input if that is more; otherwise the conversion ends in an `IllegalArgumentException` that names the limit. Nested aliases are so refused before the tree grows far beyond the input. Arrays and objects of Gson and Jackson trees, whose parsers never share them, are converted and copied at each place, as before.
- The `yaml-snakeyaml` format of the command-line tool writes lists, maps, texts, numbers and binary values that occur in several places in full at each place, as before, unless the document written in full would be longer than about 1,048,576 characters and more than 16 times as long as the document written with each of them once, as a short input with many aliases can make it. Then every list and map that occurs in several places is written once with an anchor and referred to by aliases at its further places. Texts, numbers and binary values are written in the same way, the ones that repeat the most first, when they would repeat more than about 33,554,432 characters. This is decided before the document is built in memory. Readers that do not resolve aliases read such a document differently. The repeated size is estimated from the written values, with their escapes, separators and indentation. Before, lists and maps that occurred in several places were always written with anchors and aliases.
- The `yaml-snakeyaml` format of the command-line tool refuses a key of a map that is a list or map and contains an alias, with a message that names no content, before the keys are compared; comparing such keys took time that grows with the key written out in full.
- The `yaml-jackson` format of the command-line tool refuses a document with an alias, with a message that names its place and the `yaml-snakeyaml` format, as Jackson would read the alias as the text of its name and change the data without notice. Use the `yaml-snakeyaml` format for such documents.
- The formats of the command-line tool write a document nested deeper than 32 levels of lists and maps compact, also when pretty output is asked for: JSON and XML without indentation, YAML in flow style on one line. Indentation by depth made the output of deep data far larger than the input.

### Fixed

- The error messages of the getters and merge methods of all format adapters, including the deprecated `codec.gson.GsonOps` and `codec.jackson.JacksonOps`, name the kind of a value instead of its content, for example `Not a number: string` or `Not an array: object`. Converting nested data no longer builds text that nobody reads.
- `convertTo` of all format adapters follows at most `MAX_DEPTH` (65,536) levels of nested lists and maps, published as `MAX_DEPTH` of each adapter. Deeper data ends in an `IllegalArgumentException` instead of a `StackOverflowError`, also when a rule converts data of its own format. The limit lies far above the depth that the conversions handled on a default stack before, so data that was converted before is not refused.
- `SnakeYamlOps.wrap`, `SnakeYamlOps.unwrap` and the copies that `set` and the merge methods of `SnakeYamlOps` make tell lists and maps apart by identity. A list or map that contains itself and nesting deeper than `MAX_DEPTH` end in an `IllegalArgumentException`; the merge methods return it as an error result. Keys of a map that are lists or maps are copied at each place, also the keys of `other` in `mergeToMap(map, other)`; the lists and maps inside such a key may be nested at most 512 levels deep, as the map computes the hash code of the key by calling itself for each level, and the keys of one copy may hold at most 10,000,000 elements and entries together. Before, a list or map that contains itself ended in a `StackOverflowError`, and a list or map as a key in a `ClassCastException`.
- `convertTo` of all format adapters applies the same limits to data of SnakeYAML that was not passed through `SnakeYamlOps.wrap`: a list or map that contains itself ends in an `IllegalArgumentException`, and the lists and maps inside a key may be nested at most 512 levels deep.
- `convertTo` of all format adapters counts the text that keys of maps which are no texts take up when the target format writes them as texts: every list or map that is a key, at each place, and every key that is a long number. More than 10,000,000 characters of such keys in one conversion end in an `IllegalArgumentException` before the text is built. `SnakeYamlOps.createMap` writes a key that is a list or map without calling itself for each level and refuses keys of one call that are longer than 10,000,000 characters together. Both limits apply to each call. A value that an alias puts into such a key many times, such as a long text or number, made the key text far longer than the data in memory. Texts, numbers and other values that are no lists or maps and that stand in many places as values are shared and not counted, so a fix that writes one value into very many entries is converted as before.
- `GsonOps.createMap`, and so `convertTo` of `GsonOps`, ends in an `IllegalArgumentException` for a key that Gson cannot write as text, such as a map, `null` or a list of other than one element. Until now, it ended in an `UnsupportedOperationException` or `IllegalStateException` of Gson.
- `set`, `remove` and the merge methods of the Gson, Jackson JSON, YAML, TOML and XML adapters copy the object or array they change, with everything below it, without recursion, instead of with the `deepCopy` of the library, which called itself for each level and ended in a `StackOverflowError` for deep data. The result is the same as before and shares no object or array with the object or array it changes; a value that is put in is taken over without a copy, as before. An object or array that contains itself and nesting deeper than `MAX_DEPTH` end in an `IllegalArgumentException`; the merge methods return it as an error result. An object or array that occurs in several places of the tree, such as one default object that a fix sets in many entries, is copied at each place, as `deepCopy` did.
- The snapshots of a migration report (`DiagnosticOptions.captureSnapshots`) are written as compact JSON through the ops of the data, and writing stops at `maxSnapshotLength`. Before, the whole value was turned into text with `toString` and cut afterwards, which for deeply nested data or data that holds the same list in many places could fail or take very long. Snapshots of SnakeYAML data are now JSON as well instead of the text of Java maps and lists. Values that are none of the kinds of JSON are written as texts, such as dates, characters and enums by their `toString`, binary values in Base64 and binary nodes of Jackson by their text, a missing node of Jackson as `null`, and sets and arrays of objects as lists; `NaN` and the infinities are written as texts, so that a snapshot stays JSON. Texts are escaped as in JSON, with `\b`, `\f`, `\u2028` and `\u2029`, and other control characters as `\u001f` in lower case; the escapes can differ from those of the library of the data.
- The messages of `Codecs.either` and `Codecs.list` keep at most about 1,000 characters of each nested message: a longer one keeps its first 600 and its last 400 characters, so that both the outermost field and the innermost cause stay visible, and names the number of characters left out between them. A list keeps the errors of its elements up to 1,000 characters and names the number of errors it leaves out. Until now, they contained every nested message in full.
- `Rules.flattenField` merges the fields of the nested object into the root at once. Until now, it set them one by one, and each step copied the root with the Gson and Jackson adapters, so the time grew with the square of the number of fields.
- The messages of `Codecs.intRange`, `Codecs.floatRange` and `Codecs.doubleRange` name the range but no longer the value that lies outside of it, and a tagged choice names an unknown tag by its length, for example `Unknown tag value: a text of 12 characters`, instead of quoting it. The values come from the data, and messages are often logged.
- The number codecs of `Codecs` and the number getters of `Dynamic`, such as `asInt`, return an error result `Number cannot be converted to int` when the number of the data cannot be converted, for example a number of Gson such as `1e10000`. Until now, the `NumberFormatException` of Gson, whose message holds the number, left the method.
- The error line that `DefaultMigrationService` of the Spring Boot starter logs for a failed migration names the class of the exception, the length of its message and the classes of its causes instead of the message, which can quote the migrated data. The line has no stack trace any more; the whole exception with its stack trace and causes is logged at debug level.
- When the command-line tool cannot parse its input, the message names the kind of the error and its line and column instead of the message of the parser, which quotes tokens, numbers and lines of the input. Messages of a limit of the parser, which hold no content, are kept. With `--verbose`, the printed stack trace still holds the message of the parser.
- When the version field of an input is no number, the `migrate` and `validate` commands of the command-line tool name its kind, such as `a map` or `a text of 12 characters`, instead of printing its value. A list or map that aliases put in many places, or that contains itself, made the message far longer than the input or ended in a `StackOverflowError`.
- The `yaml-snakeyaml` and `yaml-jackson` formats of the command-line tool read a text that consists of white space which YAML does not count as white space, such as U+2000, U+3000 or U+1680. The writer writes such a text without quotes, and reading it back ended in `Cannot parse empty or whitespace-only content`. A document of nothing but the line breaks U+0085, U+2028 and U+2029 of YAML 1.1 is refused with that message.
- The `yaml-snakeyaml` format of the command-line tool refuses an integer scalar of more than 4,300 characters, such as one marked `!!int`, which SnakeYAML converts in a time that grows with the square of its length. The `toml-jackson` format reads arrays and tables nested at most 256 levels deep, as the TOML parser of Jackson calls itself for each level; tables nested by dotted keys, such as `a.b.c = 1` or `[a.b.c]`, count as well and are checked after reading. The writer of the `toml-jackson` format, which writes nested tables as dotted keys with the whole path at each value, refuses a document whose dotted keys would take up more than 16,777,216 characters.
- `SnakeYamlOps.wrap` and `SnakeYamlOps.unwrap` keep keys of a map that are not texts, such as the number in `1: a`, as they are. Until now, `wrap` ended in a `ClassCastException` for such a key. `set` and the merge methods keep these keys too, also `mergeToMap(map, other)` for the keys of `other`, which ended in a `ClassCastException`, and `convertTo` of the other adapters writes them as texts.
- The `--pretty` option of the `migrate` command turns pretty output on, as its name says, and `--no-pretty` or `--pretty=false` turn it off. Pretty output stays the default. Until now, giving `--pretty` turned it off.
- `convertTo` of all format adapters and the copies of `SnakeYamlOps` (`wrap`, `unwrap`, `set` and the merge methods) keep their own list of the open lists and maps instead of calling themselves for each level. Data nested up to `MAX_DEPTH` levels is converted and copied with the same small amount of stack at every depth, also on threads with a small stack, where it ended in a `StackOverflowError` before. The six adapters share this code in the package `codec.internal`, which is no API.
- Snapshots of a migration report are written with the same small amount of stack at every depth, also on threads with a small stack.

---

## [0.5.0] - 2026-01-16

### API Freeze

This release marks the **API freeze** for Aether Datafixers. The public API is now stable and no breaking changes are expected before v1.0.0.

### Added

#### SchemaValidator Fix Coverage Integration (`aether-datafixers-schema-tools`)

The `SchemaValidator.validateFixCoverage()` method now performs actual coverage analysis using `MigrationAnalyzer`:

- **Full MigrationAnalyzer integration** — Detects missing DataFixes for schema changes
- **Automatic version range detection** — Scans the entire schema registry to determine version bounds
- **Field-level coverage gaps** — Reports issues for added, removed, or modified fields without fixes
- **Detailed context** — Issues include type, field name, version range, and gap reason

**Usage:**
```java
ValidationResult result = SchemaValidator.forBootstrap(bootstrap)
    .validateFixCoverage()
    .validate();

for (ValidationIssue issue : result.warnings()) {
    System.out.println(issue.message());
    // "Missing DataFix for type 'player' field 'health': FIELD_ADDED"
}
```

#### MigrationService.withOps() Implementation (`aether-datafixers-spring-boot-starter`)

The Spring Boot `MigrationService` now fully supports custom `DynamicOps` for format conversion:

- **Format conversion during migration** — Convert input data to specified format before migration
- **Seamless API integration** — Works with the existing fluent builder API
- **All formats supported** — Gson, Jackson JSON, YAML (both), TOML, and XML

**Usage:**
```java
// Convert Gson data to Jackson YAML format during migration
MigrationResult result = migrationService
    .migrate(gsonData)
    .from(100)
    .to(200)
    .withOps(JacksonYamlOps.INSTANCE)
    .execute();

// Result data is now in Jackson YAML format
Dynamic<JsonNode> yamlResult = (Dynamic<JsonNode>) result.getData();
```

#### Functional Tests Module (`aether-datafixers-functional-tests`)

New module with comprehensive end-to-end and integration tests:

- **Cross-format migration tests** — Verify migrations work identically across all DynamicOps implementations
- **Error recovery tests** — Test graceful handling of malformed data and fix failures
- **Field transformation E2E tests** — Validate rename, add, remove, and group operations

**Running:**
```bash
mvn verify -Pit
```

#### CLI Format Handlers for YAML, TOML, and XML (`aether-datafixers-cli`)

Extended the CLI with four new built-in format handlers:

**YAML Support:**
- `YamlSnakeYamlFormatHandler` — Format ID `yaml-snakeyaml`, uses SnakeYAML with native Java types
- `YamlJacksonFormatHandler` — Format ID `yaml-jackson`, uses Jackson YAML with JsonNode

**TOML Support:**
- `TomlJacksonFormatHandler` — Format ID `toml-jackson`, uses Jackson TOML with JsonNode

**XML Support:**
- `XmlJacksonFormatHandler` — Format ID `xml-jackson`, uses Jackson XML with JsonNode

**Usage Examples:**
```bash
# Migrate YAML files
aether-cli migrate --format yaml-snakeyaml --to 200 --type config input.yaml

# Migrate TOML configuration
aether-cli migrate --format toml-jackson --to 200 --type config config.toml

# Migrate XML data
aether-cli migrate --format xml-jackson --to 200 --type player data.xml
```

**New CLI Dependencies:**
```xml
<dependency>
    <groupId>org.yaml</groupId>
    <artifactId>snakeyaml</artifactId>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.dataformat</groupId>
    <artifactId>jackson-dataformat-yaml</artifactId>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.dataformat</groupId>
    <artifactId>jackson-dataformat-toml</artifactId>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.dataformat</groupId>
    <artifactId>jackson-dataformat-xml</artifactId>
</dependency>
```

#### Testkit Format Factory Methods (`aether-datafixers-testkit`)

Added new factory methods to `TestData` for all supported formats:

| Method            | Format | Data Type     | DynamicOps Used     |
|-------------------|--------|---------------|---------------------|
| `jacksonJson()`   | JSON   | `JsonNode`    | `JacksonJsonOps`    |
| `snakeYaml()`     | YAML   | `Object`      | `SnakeYamlOps`      |
| `jacksonYaml()`   | YAML   | `JsonNode`    | `JacksonYamlOps`    |
| `jacksonToml()`   | TOML   | `JsonNode`    | `JacksonTomlOps`    |
| `jacksonXml()`    | XML    | `JsonNode`    | `JacksonXmlOps`     |

**Usage:**
```java
// YAML test data with SnakeYAML
Dynamic<Object> yamlData = TestData.snakeYaml().object()
    .put("name", "test")
    .put("value", 42)
    .build();

// TOML test data
Dynamic<JsonNode> tomlData = TestData.jacksonToml().object()
    .put("key", "value")
    .build();

// XML test data
Dynamic<JsonNode> xmlData = TestData.jacksonXml().object()
    .put("element", "content")
    .build();
```

**New Testkit Dependencies:**
```xml
<dependency>
    <groupId>org.yaml</groupId>
    <artifactId>snakeyaml</artifactId>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.dataformat</groupId>
    <artifactId>jackson-dataformat-yaml</artifactId>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.dataformat</groupId>
    <artifactId>jackson-dataformat-toml</artifactId>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.dataformat</groupId>
    <artifactId>jackson-dataformat-xml</artifactId>
</dependency>
```

#### Comprehensive Format Handler Tests (`aether-datafixers-cli`)

Added test classes for all new format handlers with full coverage:

- `YamlSnakeYamlFormatHandlerTest` — 21 tests for SnakeYAML handler
- `YamlJacksonFormatHandlerTest` — 20 tests for Jackson YAML handler
- `TomlJacksonFormatHandlerTest` — 19 tests for Jackson TOML handler
- `XmlJacksonFormatHandlerTest` — 20 tests for Jackson XML handler

Tests cover parsing, serialization, error handling, and round-trip consistency.

### Deprecated

#### `TestData.jackson()` (`aether-datafixers-testkit`)

The `TestData.jackson()` method is deprecated and will be removed in version 1.0.0.

**Reason:** With the addition of multiple Jackson-based format handlers (JSON, YAML, TOML, XML), explicit format naming is required for clarity.

**Migration:**
```java
// Before (deprecated)
Dynamic<JsonNode> data = TestData.jackson().object().build();

// After
Dynamic<JsonNode> data = TestData.jacksonJson().object().build();
```

### Documentation

- Updated [Format Handlers](docs/cli/format-handlers.md) with all new built-in handlers
- Updated [Test Data Builders](docs/testkit/test-data-builders.md) with new factory methods and deprecation notice
- Added version 0.5.0 section to [Documentation Changelog](docs/appendix/changelog.md)

---

## [0.4.0] - 2026-01-10

### Breaking Changes

#### Package Restructuring in `aether-datafixers-codec`

The codec module has been restructured to use a format-first package organization. This is a **breaking change** that requires updating import statements.

**Old Package Structure:**
```
de.splatgames.aether.datafixers.codec.gson.GsonOps
de.splatgames.aether.datafixers.codec.jackson.JacksonOps
```

**New Package Structure:**
```
de.splatgames.aether.datafixers.codec.json.gson.GsonOps
de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps
de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps
de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps
de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps
de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps
```

**Migration Steps:**
1. Update imports from `codec.gson.GsonOps` to `codec.json.gson.GsonOps`
2. Update imports from `codec.jackson.JacksonOps` to `codec.json.jackson.JacksonJsonOps`
3. Rename `JacksonOps` references to `JacksonJsonOps`

### Added

#### Multi-Format DynamicOps Implementations (`aether-datafixers-codec`)

New DynamicOps implementations for YAML, TOML, and XML formats:

**YAML Support:**
- `SnakeYamlOps` — Uses native Java types (`Map`, `List`, primitives) via SnakeYAML 2.x
- `JacksonYamlOps` — Uses `JsonNode` via Jackson YAML dataformat module

**TOML Support:**
- `JacksonTomlOps` — Uses `JsonNode` via Jackson TOML dataformat module
- Note: TOML requires top-level tables and doesn't support null values

**XML Support:**
- `JacksonXmlOps` — Uses `JsonNode` via Jackson XML dataformat module
- Note: XML requires a root element and has different structural semantics

**New Dependencies (all optional):**
```xml
<dependency>
    <groupId>org.yaml</groupId>
    <artifactId>snakeyaml</artifactId>
    <version>2.2</version>
    <optional>true</optional>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.dataformat</groupId>
    <artifactId>jackson-dataformat-yaml</artifactId>
    <optional>true</optional>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.dataformat</groupId>
    <artifactId>jackson-dataformat-toml</artifactId>
    <optional>true</optional>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.dataformat</groupId>
    <artifactId>jackson-dataformat-xml</artifactId>
    <optional>true</optional>
</dependency>
```

#### Spring Boot Starter Module (`aether-datafixers-spring-boot-starter`)

New module providing seamless Spring Boot integration with auto-configuration, fluent migration API, and observability features.

**Auto-Configuration (`spring.autoconfigure`):**
- `AetherDataFixersAutoConfiguration` — Main entry point coordinating all sub-configurations
- `DynamicOpsAutoConfiguration` — Auto-configures `GsonOps` and `JacksonOps` beans based on classpath
- `DataFixerAutoConfiguration` — Creates `AetherDataFixer` beans from `DataFixerBootstrap` definitions
- `MigrationServiceAutoConfiguration` — Configures the `MigrationService` with metrics integration
- `ActuatorAutoConfiguration` — Configures health indicators, info contributors, and custom endpoints
- Conditional activation via `aether.datafixers.enabled` property (default: `true`)
- Version resolution from properties, bootstrap `CURRENT_VERSION` constant, or global default

**Configuration Properties (`spring.config`):**
- `AetherDataFixersProperties` — Root configuration with `aether.datafixers.*` prefix
- `DataFixerDomainProperties` — Per-domain configuration (version, primary, description)
- `DynamicOpsFormat` — Enum for selecting default serialization format:
  - `GSON` — JSON via Google Gson
  - `JACKSON` — JSON via Jackson Databind
  - `JACKSON_YAML` — YAML via Jackson dataformat
  - `SNAKEYAML` — YAML via SnakeYAML (native Java types)
  - `JACKSON_TOML` — TOML via Jackson dataformat
  - `JACKSON_XML` — XML via Jackson dataformat
- `ActuatorProperties` — Control schema/fix detail exposure in actuator responses
- `MetricsProperties` — Configure timing, counting, and domain tag name

**Migration Service (`spring.service`):**
- `MigrationService` — High-level interface with fluent builder API
- `MigrationService.MigrationRequestBuilder` — Builder for configuring migrations
- `DefaultMigrationService` — Thread-safe implementation with metrics integration
- `MigrationResult` — Immutable result object with success/failure, data, versions, duration, error
- Fluent API: `.migrate(data).from(version).to(version).execute()`
- Domain selection: `.usingDomain("game")` for multi-domain setups
- Latest version resolution: `.toLatest()` resolves at execution time
- Async execution: `.executeAsync()` returns `CompletableFuture<MigrationResult>`
- Custom DynamicOps: `.withOps(ops)` for custom serialization

**Multi-Domain Support (`spring.autoconfigure`):**
- `DataFixerRegistry` — Thread-safe registry for managing multiple DataFixer instances
- Support for `@Qualifier` annotated bootstrap beans
- `createQualifiedFixer()` factory method for domain-specific DataFixer creation
- Domain availability checking via `hasDomain()` and `getAvailableDomains()`
- Default domain ("default") for single-bootstrap setups

**Actuator Integration (`spring.actuator`):**
- `DataFixerHealthIndicator` — Reports UP/DOWN/UNKNOWN based on DataFixer operational status
- `DataFixerInfoContributor` — Adds `aether-datafixers` section to `/actuator/info`
- `DataFixerEndpoint` — Custom endpoint at `/actuator/datafixers` with domain details
- Per-domain health status and version information
- Domain-specific endpoint: `/actuator/datafixers/{domain}`
- Fail-fast on first domain error with detailed error message

**Micrometer Metrics (`spring.metrics`):**
- `MigrationMetrics` — Records migration metrics using Micrometer
- `aether.datafixers.migrations.success` — Counter for successful migrations (tagged by domain)
- `aether.datafixers.migrations.failure` — Counter for failed migrations (tagged by domain, error_type)
- `aether.datafixers.migrations.duration` — Timer for migration execution time
- `aether.datafixers.migrations.version.span` — Distribution summary of version spans
- Automatic metric recording in `DefaultMigrationService`
- Thread-safe meter caching per domain

### Documentation

#### Codec Formats Documentation
- Added new `docs/codec/` section with comprehensive format documentation
- [Codec Overview](docs/codec/index.md) — Format comparison, package structure, dependency guide
- [JSON Support](docs/codec/json.md) — GsonOps and JacksonJsonOps usage, examples, comparison
- [YAML Support](docs/codec/yaml.md) — SnakeYamlOps and JacksonYamlOps usage, examples, comparison
- [TOML Support](docs/codec/toml.md) — JacksonTomlOps usage, configuration file examples
- [XML Support](docs/codec/xml.md) — JacksonXmlOps usage, XML-to-JsonNode mapping
- Updated [Dynamic System](docs/concepts/dynamic-system.md) with all DynamicOps implementations table
- Updated [Codec System](docs/concepts/codec-system.md) with links to format-specific docs
- Updated [How-To Index](docs/how-to/index.md) with Format Integration section
- Updated [Custom DynamicOps Tutorial](docs/tutorials/custom-dynamicops.md) with built-in implementations reference

#### Spring Boot Integration Documentation
- Added comprehensive Spring Boot Integration documentation
- Quick Start Guide with complete code examples
- Configuration Reference for all `aether.datafixers.*` properties
- MigrationService API documentation with sync/async patterns
- Multi-Domain Setup guide with `@Qualifier` examples
- Actuator Integration guide with security recommendations
- Metrics Integration guide with PromQL queries, Grafana dashboard, and alerting rules
- Updated main documentation with Spring Boot module links

---

## [0.3.0] - 2026-01-08

### Added

#### Schema Tools Module (`aether-datafixers-schema-tools`)

New module for schema analysis, validation, and migration coverage checking.

**Schema Diffing (`schematools.diff`):**
- `SchemaDiffer` — Fluent API for comparing two schemas
- `SchemaDiff` — Immutable result with added/removed/common types
- `TypeDiff` — Field-level changes for types present in both schemas
- `FieldDiff` — Individual field change (ADDED, REMOVED, MODIFIED, UNCHANGED)
- `DiffKind` — Enumeration of change types
- Optional field-level diffing via `includeFieldLevel(true)`
- Type filtering via `ignoreTypes(...)`

**Migration Analysis (`schematools.analysis`):**
- `MigrationAnalyzer` — Fluent API for analyzing migration paths
- `MigrationPath` — Complete migration sequence with all steps
- `MigrationStep` — Single version transition with optional DataFix and SchemaDiff
- `FixCoverage` — Analysis result showing fix coverage for schema changes
- `CoverageGap` — Represents a schema change without corresponding DataFix
- Coverage gap reasons: TYPE_ADDED, TYPE_REMOVED, TYPE_MODIFIED, FIELD_ADDED, FIELD_REMOVED, FIELD_TYPE_CHANGED
- Orphan fix detection (fixes without schema changes)

**Schema Validation (`schematools.validation`):**
- `SchemaValidator` — Fluent API for validating schemas
- `ValidationResult` — Immutable collection of validation issues
- `ValidationIssue` — Single issue with severity, code, message, location, context
- `IssueSeverity` — ERROR, WARNING, INFO levels
- `StructureValidator` — Validates schema structure (cycles, version ordering, parent chains)
- `ConventionChecker` — Validates naming conventions for types, fields, classes
- `ConventionRules` — Configurable naming rules (STRICT, RELAXED, NONE, or custom)
- Schema class prefix/suffix validation (e.g., "Schema" prefix for Schema100, Schema200)
- Fix class prefix/suffix validation (e.g., "Fix" suffix for PlayerNameFix)
- Predefined patterns for snake_case, camelCase
- Custom validators via `customTypeValidator()` and `customFieldValidator()`

**Type Introspection (`schematools.introspection`):**
- `TypeIntrospector` — Utility for analyzing type structures
- `TypeStructure` — Normalized, comparable representation of a Type
- `FieldInfo` — Field metadata (name, path, optionality, type)
- `TypeKind` — Classification (PRIMITIVE, LIST, OPTIONAL, PRODUCT, SUM, FIELD, etc.)
- Recursive field extraction with hierarchical paths
- Structural equality comparison

#### CLI Module (`aether-datafixers-cli`)

New command-line interface for data migration without writing Java code.

**Commands:**
- `migrate` — Migrate data files from one schema version to another
- `validate` — Check if files need migration without modifying them
- `info` — Display version info, available formats, and bootstrap details

**Core Features:**
- Batch processing of multiple files with shell glob expansion
- Auto-detection of source version from configurable data field path
- In-place file modification with automatic `.bak` backup
- Output to stdout, file, or directory
- Pretty-printed or compact JSON output
- Migration reports in text or JSON format
- Verbose mode with detailed progress and stack traces
- Fail-fast or continue-on-error modes
- CI/CD friendly exit codes (0=success, 1=error, 2=migration needed)

**Format Handler System:**
- `FormatHandler<T>` — SPI for pluggable serialization formats
- `FormatRegistry` — ServiceLoader-based handler discovery
- `json-gson` — JSON format using Google Gson (default)
- `json-jackson` — JSON format using Jackson Databind

**Utilities:**
- `BootstrapLoader` — Reflective loading of DataFixerBootstrap implementations
- `VersionExtractor` — Extract version from nested JSON paths (dot notation)
- `ReportFormatter` — Text and JSON migration report formatting
- `TextReportFormatter` — Human-readable single-line reports
- `JsonReportFormatter` — Machine-readable JSON reports

**Exceptions:**
- `BootstrapLoadException` — Bootstrap class loading failures
- `FormatParseException` — Input parsing failures

### Documentation

- Added comprehensive Schema Tools documentation (diffing, analysis, validation, introspection)
- Added CLI module documentation (commands, format handlers, examples)
- Updated glossary with Schema Tools terminology
- Updated installation guide with new modules

---

## [0.2.0] - 2026-01-07

### Added

#### Testkit Module (`aether-datafixers-testkit`)
- **TestData** — Fluent builders for creating test data (`TestData.gson().object()...`)
- **AetherAssertions** — Custom AssertJ assertions for `Dynamic`, `DataResult`, `Typed`
- **DataFixTester** — Test harness for isolated DataFix testing with fluent API
- **MigrationTester** — Test harness for full migration chain testing
- **SchemaTester** — Test harness for schema validation
- **QuickFix** — Factory methods for common fix patterns (rename, add, remove, transform)
- **MockSchemas** — Mock schema utilities for testing
- **RecordingContext** — Context that records warnings for test verification

#### Migration Diagnostics
- **DiagnosticContext** — Opt-in diagnostic context for capturing migration reports
- **DiagnosticOptions** — Configurable options (snapshots, rule details, pretty print)
- **MigrationReport** — Structured report with timing, applied fixes, and touched types
- **FixExecution** — Per-fix execution details with before/after snapshots
- **RuleApplication** — Per-rule application details

#### Extended Rewrite Rules
- `Rules.renameFields(ops, map)` — Batch rename multiple fields
- `Rules.removeFields(ops, fields...)` — Batch remove multiple fields
- `Rules.groupFields(ops, target, fields...)` — Group flat fields into nested object
- `Rules.flattenField(ops, field)` — Flatten nested object to root level
- `Rules.moveField(ops, source, target)` — Move field between paths
- `Rules.copyField(ops, source, target)` — Copy field to new location
- `Rules.transformFieldAt(ops, path, fn)` — Transform at nested path
- `Rules.renameFieldAt(ops, path, newName)` — Rename at nested path
- `Rules.removeFieldAt(ops, path)` — Remove at nested path
- `Rules.addFieldAt(ops, path, value)` — Add at nested path
- `Rules.ifFieldExists(ops, field, rule)` — Conditional on field existence
- `Rules.ifFieldMissing(ops, field, rule)` — Conditional on field absence
- `Rules.ifFieldEquals(ops, field, value, rule)` — Conditional on field value

#### High-Performance APIs
- **BatchTransform** — Builder for batching multiple field operations
- `Rules.batch(ops, builder)` — Apply multiple operations in single encode/decode cycle
- `Rules.conditionalTransform(ops, predicate, transform)` — Single-pass conditional transform
- `Rules.ifFieldExists(ops, field, transform)` — Single-pass version (Function overload)
- `Rules.ifFieldMissing(ops, field, transform)` — Single-pass version (Function overload)
- `Rules.ifFieldEquals(ops, field, value, transform)` — Single-pass version (Function overload)

### Changed

#### Performance Optimizations
- Path parsing now uses character-based parsing instead of regex with memoization cache
- `DataFixRegistry.getFixes()` pre-allocates result list and avoids second copy
- `DataFixerImpl` removes redundant validation in hot path (moved to registration time)
- Fix version ordering validated once at registration instead of per-application

### Documentation
- Added comprehensive how-to guides for all extended rules
- Added migration diagnostics usage guide
- Updated quick reference with new APIs (including Testkit module)

---

## [0.1.0] - 2025-12-22

### 🎉 Initial Release

- First stable release of the project.
