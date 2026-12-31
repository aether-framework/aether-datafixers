# Security Policy

## Supported Versions

We provide security updates for the following versions:

| Version | Support Status    | End of Support |
|--------|--------------------|----------------|
| 1.0.x  | 🔜 Planned LTS     | TBD (1 year)   |
| 1.0.0-rc.x | 🔒 Latest release candidate only | Until 1.0.0 |
| 0.5.x  | 🔒 Security fixes  | February 2027  |
| 0.4.x  | ❌ End of Life     | -              |
| 0.3.x  | ❌ End of Life     | -              |
| 0.2.x  | ❌ End of Life     | -              |
| 0.1.x  | ❌ End of Life     | -              |

0.5.x receives fixes for security vulnerabilities only, until the end of February 2027. Bug fixes and new features go into 1.0.x.

If you are using an older version, we **strongly recommend upgrading** to the latest stable release.

---

## Security Model

This section is the security policy of Aether Datafixers. It says which inputs we treat as untrusted, which entry points protect against them, what we guarantee there, and what stays with the application.

**How we judge a report.** We judge a report against the security model in the `SECURITY.md` of the release that the report concerns; for this release, that is this section. A report that shows a guarantee below failing on a protected entry point is a vulnerability. Behaviour that this section names as not guaranteed, or as the application's task, is documented behaviour. Where this section is silent, we judge by what users may reasonably expect of a library and a tool of this kind: the implicit security policy in the CVE Program's definition of a vulnerability.

**How to read this section.** It covers two lines of releases:

- **[0.5]** marks text that applies only to the 0.5 line, from 0.5.3 on.
- **[1.0]** marks text that applies only to the 1.0 line, from 1.0.0-rc.3 on.
- Text without a marker applies to both lines, from 0.5.3 and from 1.0.0-rc.3.
- A marker stands before the text it qualifies and reaches up to the next marker, and no further than this: when it begins a list item, a paragraph or a table cell, to the end of it; when it begins a sentence inside one, to the end of that sentence; when it stands inside a sentence, to the end of its parenthesis, or else to the next semicolon or the end of the sentence.

Releases before 0.5.3 and before 1.0.0-rc.3 have no security model in their `SECURITY.md`. They are described by the advisories that fixed them. A report against such a release is judged by sections 2, 5 and 7 of this section and by the implicit policy, and is fixed in the supported releases. The guarantees of section 4, its limits and its other guarantees alike, apply from 0.5.3 and 1.0.0-rc.3 on; an earlier release does not bypass a guarantee that it did not have yet. Part of the implicit policy is that the products do not pass untrusted text into a terminal or a log in a form that can change what it shows (terminal and log injection). This is why control characters from untrusted data that reach the messages of the command-line tool or the warnings of rules are a vulnerability in earlier releases as well. The entry points of section 3 are numbered for this section only; the numbered lists in our advisories are their own.

### 1. Scope

**Products.** All artifacts with the group ID `de.splatgames.aether.datafixers` that we publish on Maven Central:

| Artifact | What it is | Takes untrusted input |
|---|---|---|
| `aether-datafixers-api` | Types, codecs, rules, `Dynamic` | Yes, the data it reads |
| `aether-datafixers-core` | `AetherDataFixer`, diagnostics | Yes, the data it migrates |
| `aether-datafixers-codec` | The `DynamicOps` adapters for Gson, Jackson (JSON, YAML, TOML, XML) and SnakeYAML | Yes, the data it converts |
| `aether-datafixers-cli` | The command-line tool (`migrate`, `validate`, `info`), also as the `fat` jar | Yes, the files it reads |
| `aether-datafixers-spring-boot-starter` | Spring Boot integration, `MigrationService`, actuator endpoint | Yes, through `MigrationService` |
| `aether-datafixers-schema-tools` | Analysis and validation of schemas | No, it reads schemas that code defines |
| `aether-datafixers-testkit` | Test helpers | No, it is meant for tests |
| `aether-datafixers-bom` | Bill of materials | No code |
| `aether-datafixers` | Parent POM, build configuration | No code |

The examples, the functional tests and the benchmarks are not published and are not in scope.

**Versions.** The versions in the table "Supported Versions" above, including the latest release candidate of 1.0.0 (row `1.0.0-rc.x`). We fix a supported line when its latest release is affected. An issue that only earlier releases have is still judged by this section, and named in an advisory if it is a vulnerability. We also name end-of-life versions as affected in an advisory when they contain the issue, but we fix supported lines only.

**Release candidates of 1.0.0.** They are public releases and in scope. A vulnerability in a release candidate gets an advisory and a CVE and is fixed in the next release candidate or in 1.0.0. Earlier release candidates get no fix.

**Dependencies.** Gson, Jackson and SnakeYAML are other projects. A weakness inside them is theirs: please report it to them. When they release a fix for a weakness that reaches our products, we update the dependency in the next release of each supported line; a fix that does not reach our products is taken in a regular release. A weakness in how Aether Datafixers uses them is ours. The `fat` jar of the command-line tool contains these libraries. When one of them has a vulnerability that reaches the tool, we release the tool with the fixed version and name the upstream CVE.

### 2. Trust Boundaries

**Trusted:**

- **The application and its code.** This includes the fixes, schemas, types, codecs and rules it registers, its own `DynamicOps`, and its configuration of the library (`DiagnosticOptions`, Spring properties).
- **The objects the application builds.** These are its parsers and mappers (`Yaml`, `ObjectMapper`, `TomlMapper`, `XmlMapper`, `Gson`), the Java values it encodes, and the versions it passes to `update`. When the application takes that version from a document, the version comes from the author of the document, and checking it is the application's task (section 6).
- **The operator of the command-line tool.** This includes the command line, its options, the bootstrap class and jars it names, and the folders and files it names.
- **Whoever can create, replace or remove entries in a folder that the command-line tool reads or writes.** That permission chooses which entries the tool reads and writes: whether an entry is a regular file, a link, a device or a named pipe, which file a link points to, and whether an entry changes during a run. We treat these choices as the operator's own, also when the entries and links of a folder come from others (for example a checkout of a pull request): the operator decides to check out that folder and to run the tool on it. The names of the entries are still untrusted text (see below).
- **The build.** Maven, the dependencies the application resolves, and the classpath.

**Untrusted:**

- **The author of a document.** This is everyone who wrote any part of a document that reaches the library: its content in every format (JSON, YAML, TOML, XML), its structure, nesting, aliases, merge keys, keys, tags, numbers and text, and the data version written in it.
- **The author of a regular file that the command-line tool reads.** That author controls the content of the file.
- **The names of the entries in a folder that the command-line tool processes.** They are untrusted text: the tool writes their control characters as codes when it prints them (4.6). Which entries there are, and where links point, stays with whoever can create entries (above).
- **[1.0] The author of a field name in data.** Rules write such names in warnings (4.7).

The library does not open network connections and does not read files by itself. The application decides where documents come from. We assume the worst case: they come from anyone, over the network.

### 3. Protected Entry Points

Untrusted documents reach the products only through these entry points. They are protected: the guarantees in section 4 hold for them with any untrusted document.

**Library** (`api`, `core`, `codec`):

1. `AetherDataFixer.update`, `decode` and `encode` (and `DataFixer.update`), with every rule from `Rules` and every fix that the library runs.
2. `Dynamic.convert` and `DynamicOps.convertTo` of every adapter: `GsonOps`, `JacksonJsonOps`, `JacksonYamlOps`, `JacksonTomlOps`, `JacksonXmlOps`, `SnakeYamlOps`, and [0.5] the deprecated `codec.gson.GsonOps` and `codec.jackson.JacksonOps`.
3. The other methods of these adapters on document data: the getters (`getStringValue`, `getNumberValue`, `getBooleanValue`, `getList`, `getMapEntries`, `getMapValues`, `get`), `set`, `remove`, `mergeToList`, `mergeToMap` and `createMap`, and the methods of `Dynamic` that call them.
4. `SnakeYamlOps.wrap` and `SnakeYamlOps.unwrap`.
5. Decoding: `Codec.parse`, `Decoder.parse`, `decode` of the codecs of the library (`Codecs`, `fieldOf`, `optionalFieldOf`, `RecordCodecBuilder`, `xmap`, `pair`, `either`, `orElse` and the other combinators), codecs built from them, including a codec that refers to itself through them, and `Type.read`.
6. Diagnostic snapshots (`DiagnosticOptions.captureSnapshots`).
7. [1.0] The mapper of `JacksonTomlOps.INSTANCE` (`JacksonTomlOps.INSTANCE.mapper()`), with its readers and copies.

**Spring Boot starter:**

8. `MigrationService.migrate(...)...execute()` and `executeAsync()`. They run entry point 1.

**Command-line tool:**

9. `migrate` and `validate`, with every format: `json-gson`, `json-jackson`, `yaml-snakeyaml`, `yaml-jackson`, `toml-jackson` and `xml-jackson`. This covers the content and the names of every regular input file.

**Not entry points for documents.** `info` reads no documents. The schema tools and the testkit read no untrusted input. The actuator endpoint `datafixers` of the starter, its selector (`/actuator/datafixers/{domain}`) and the health indicator read no documents: the selector looks up a name among the domains that the application registered. Whoever the application lets reach them can reach them; securing them is the application's task (section 6). The mappers of the other adapters (`JacksonJsonOps.INSTANCE.mapper()` and the like) are Jackson's defaults; reading text with them is reading with the application's parser (section 5). [0.5] The same holds for the mapper of `JacksonTomlOps.INSTANCE`, which is Jackson's `TomlMapper` with its defaults.

### 4. Guarantees

These guarantees hold on the protected entry points, with the default configuration, for every untrusted document. Each limit below, with its value, is part of this policy, whether or not it is also a public constant or listed in the documentation. Beyond a limit, the operation refuses the input as the item says. In the library that is an `IllegalArgumentException`, or an error result where the method returns a `DataResult`, unless the item names another outcome: some items share, shorten or anchor in place of refusing, and [1.0] the TOML mapper throws the exception of its parser.

**4.1 No stack overflow from nesting.**

- Conversions, the copies of `set`, `remove` and the merge methods, `wrap` and `unwrap` walk a document with a stack of their own, not with the Java stack. They follow at most `MAX_DEPTH` levels (a constant of each adapter; [0.5] the deprecated adapters use the limit of the adapter they hand their calls to).
  - [0.5] `MAX_DEPTH` is 65,536.
  - [1.0] `MAX_DEPTH` is 1,000, the depth that Jackson's parsers accept by default.
- Snapshots walk a document with a stack of their own as well. [0.5] They follow at most 65,536 levels. [1.0] They have no depth limit; their length is bounded by `maxSnapshotLength` (4.2).
- Codecs read nested data to a bounded depth. `Codecs.list`, `fieldOf` and `optionalFieldOf` each count one level, and they make at most 128 nested reads in any format; a field that holds a list counts as 2. This holds for codecs of the application built from them, including a codec that refers to itself to read a tree. Deeper data gives an error result. The default stack of a thread, that is the JVM's default thread stack size for the platform ("the default stack" in this section), holds this depth for the common codecs of the library.
- If the stack of the thread ends before that depth, the library catches the overflow at the outermost read where it can and returns an error result. This is a last resort, not a guarantee: on a thread with less stack than the default, with codecs that wrap each level in many more codecs than those of the library, or for a read that starts with little stack left, the overflow can end inside other code that runs at that moment. Such a read gets an error result where the library catches the overflow; otherwise the `StackOverflowError` reaches the caller (section 5).
- A refusal of a limit is final for the read. Once a read is refused for its depth, for the stack of the thread, or for the counts of 4.3, every later read of a list, or of a field that is present, inside the same outermost read returns that refusal. `Codecs.either` (also through `Codec.either` and the types of `DSL.or`) and `Codec.orElse` return it and do not try their other alternative, and `Codecs.optional` returns an error in place of an empty value, so data beyond a limit never decodes to another value. The refusal ends with the outermost read: the next read on the same thread starts afresh, also after a read that a `StackOverflowError` ended. [1.0] Recursive types keep their refusals the same way.
- [1.0] Recursive types (`DSL.recursive`) pass through their self-reference at most `TypeFamily.MAX_RECURSION_DEPTH` (128) times. If the stack ends first, the result is an error. [0.5] Recursive types from `DSL.recursive` cannot be used on this line.
- A list, map or set that contains itself is refused.

**4.2 Memory in proportion to the document, not to its size times its depth.**

- Error messages of the adapters, codecs and types name the kind of a value (for example `Not a number: string`), not its content.
- Nested error messages of `Codecs.either` and `Codecs.list` keep at most 1,000 characters of each nested message ([1.0] `Codecs.MAX_NESTED_MESSAGE_LENGTH`).
- Snapshots stop at `maxSnapshotLength` characters. The default is 10,000 (`DiagnosticOptions.DEFAULT_MAX_SNAPSHOT_LENGTH`). A length of 0 stands for 1,048,576 characters, not for "no limit".
- [1.0] `Dynamic.convert` returns the same `Dynamic` when it already has the requested `DynamicOps`.
- [1.0] A rule that writes over an existing value compares the old and the new value without recursion and at most `Rules.MAX_COMPARED_VALUES` (10,000) of their values. Beyond that, it treats them as different and warns.

**4.3 Values in several places (YAML aliases) are bounded.** SnakeYAML loads an alias as a second reference to the same object. These limits apply to SnakeYAML data, whether it passed through `wrap` or not:

- A list or map that occurs in several places is copied once by `wrap`, by the copies and by a conversion into SnakeYAML, and that copy takes all its places. [0.5] This happens once the count below is exceeded; within it, each place gets its own copy.
- An operation that must make a value for each place counts the values first. It makes at most `SnakeYamlOps.MAX_REPEATED_VALUES` (10,000,000) values again, or `SnakeYamlOps.MAX_REPEAT_FACTOR` (4) times the distinct values if that is more. Beyond that:
  - a conversion into the Gson and Jackson adapters is refused;
  - a read with codecs or types (entry point 5) returns an error result before it builds anything;
  - `unwrap` keeps one copy for all places.
- The counts of reads add up as follows:
  - [0.5] All reads inside one `parse`, and inside one `decode` of a codec of the library that reads other codecs (record codecs, pairs, alternatives, lists), add up and are refused together.
  - [1.0] Each outermost read counts its whole input. `fieldOf` and `optionalFieldOf` count the whole map they read from, so fields that refer to the same data count together.
- Map keys that are lists, maps or sets are written as text where a map needs text keys: [1.0] in `createMap`, `getMapEntries`, conversions and the copies of `SnakeYamlOps`; [0.5] in `createMap` and conversions (`wrap` and the copies keep such keys as lists, maps or sets, and count them against the same limit). All such texts of one copy, one conversion, or one call together have at most 10,000,000 characters ([1.0] `SnakeYamlOps.MAX_KEY_TEXT`), also on data that did not pass through `wrap`. This includes keys that are sets, which SnakeYAML makes of `!!set`.

**4.4 No quadratic time from keys of one hash code.** Java keeps keys of one hash code apart quickly only if it can order them. These limits stop a map or set with many keys of one hash code that Java cannot order from being built by the library:

- [0.5] `wrap`, `unwrap`, `set` and `remove` refuse a map with more than 100 such keys; `mergeToMap` returns an error result for it. `wrap`, `unwrap`, `set` and the merge methods copy a set and refuse a set with more than 100 such elements, and so does a conversion of SnakeYAML data into SnakeYAML. A conversion writes map keys as text, so it builds no map of such keys.
- [1.0] `wrap`, `unwrap` and the copies of `SnakeYamlOps` refuse a set with more than 100 such elements. Map keys become text in these copies, so maps need no such limit.

**4.5 TOML.**

[1.0] The mapper of `JacksonTomlOps.INSTANCE` refuses a text nested deeper than `JacksonTomlOps.MAX_NESTING_DEPTH` (128) levels with Jackson's `StreamConstraintsException`, as soon as its parser reaches that depth. The table of the document, the parts of dotted keys and table headers, arrays and inline tables count as levels. Its readers and copies have the same limit. Up to the limit, a document is read on a thread with a stack of 256 KB or more; threads with less stack are outside this guarantee.

[1.0] This holds with a Jackson that has the fix of CVE-2026-85278 (GHSA-7vh9-hpf2-3qw2): 2.22.2 or later, or 2.21.6 or 2.18.10 or a later patch release of these lines. This release depends on 2.22.4. With a Jackson without that fix that the application resolves, the parts of dotted keys and table headers are not counted, and this guarantee does not hold.

[0.5] The library has no nesting limit of its own for TOML. TOML is parsed by Jackson's parser with its defaults (section 5).

**4.6 Command-line tool.** For every regular input file of `migrate` and `validate`:

- **Isolation.** An `OutOfMemoryError` or `StackOverflowError` that one file causes is reported as the error of that file, as far as the JVM can go on after such an error. The run goes on with the next file; `migrate` stops instead when `--fail-fast` is given.
- **What it reads.**
  - [1.0] At most 104,857,600 bytes (100 MiB) of each file. A larger file is reported as an error after at most one byte more is read. The tool also reports every entry that is not a regular file, also through a link, as `Not a file` before it reads it; this check helps the operator and is not a guarantee (section 2, section 5).
  - [0.5] Every path it is given, without a size limit and without a check of the entry type (see section 5).
- **What it writes.** Output goes only to the places the operator names:
  - standard output, when there is one input file and no `-o`;
  - the file or folder of `-o` (folder plus the name of the input file);
  - with several input files and no `-o`, the input file itself, which is replaced, with a backup:
    - [1.0] `NAME.bak.<UTC timestamp>`, unless `--no-backup` or `--backup=false` is given;
    - [0.5] `NAME.bak`, which replaces an existing file of that name, unless `--backup=false` or the bare `--backup` is given (on 0.5 the bare flag turns the backup off);
  - the file of `--report-file`.

  [1.0] The tool writes each output file first to a temporary file `migrate_….tmp` in the same folder and then moves it into place; the temporary file is deleted if the write fails. Its name does not come from the content of a file.

  No name of an output file comes from the content of a file. A link among the inputs is followed for reading and for writing in place: the file it points to is the input file (section 2, section 5).
- **What it prints.** In the tool's own messages (not in the migrated output), control characters are printed as their codes (`\u001B`): C0 and C1 controls, DEL, U+2028, U+2029 and the controls of the direction of text. This holds:
  - [0.5] for file names, in every line, report, stack trace and error message that names a file, and in the errors in the arguments that picocli prints;
  - [1.0] for file names, and for parser messages and the messages of errors, which can quote the content of a file, in every line, report, stack trace and error message, and in the errors in the arguments that picocli prints.

  Values that the operator types on the command line, such as option values and format names, come from the operator (section 2) and are not covered: the tool can print them as given.
- **Parser messages.** [0.5] They name only the kind of error and its line and column; a limit of the parser is named with its message, which holds no content of the file. [1.0] They keep at most `FormatParseException.MAX_CAUSE_MESSAGE_LENGTH` (200) characters.
- **Version field.** A version field that holds no whole number is named by its kind, not by its content.
- **Indentation.** Data nested deeper than 32 levels is written without indentation, also with `--pretty`.
- **`yaml-snakeyaml`:**
  - No Java object of a class named in the file is created. Global tags such as `!!java.io.File` are refused.
  - A map key that is a list or map and holds an alias or an anchor is refused before SnakeYAML compares keys.
  - Keys and set elements that are lists, maps or sets hold at most 1,000 values together with these.
  - The merge keys of a document (`<<: *a`) bring at most 262,144 entries into its maps, or 2 times the entries of the document without them if that is more.
  - A map or set with more than 100 keys or elements of one hash code that Java cannot order is refused before it is built. Merged keys count for the map they are merged into.
  - Whole numbers marked `!!int` have at most [0.5] 4,300 or [1.0] 10,000 characters. [1.0] Decimals marked `!!float` have at most 10,000 characters.
  - Values in several places:
    - [0.5] Lists and maps in several places are written in full while the whole text stays within 1,048,576 characters, or within 16 times the text with each of them written once. Beyond that, they are written once with an anchor. Texts, numbers and binary values in several places are written once with an anchor when their further places would take more than 33,554,432 characters.
    - [1.0] Lists and maps in several places are written in full while that adds at most 1,048,576 characters. Beyond that, they are written once with an anchor if that needs at most 50 aliases. If it needs more, they are written in full while the text stays within 3,145,728 characters; otherwise the file is refused. Texts, numbers, binary values and dates in several places are written once with an anchor when their further places add more than 1,048,576 characters and more than the data written once. The tool never writes more than 50 aliases of lists and maps.
  - [1.0] Every file passes through `SnakeYamlOps.wrap`.
- **`yaml-jackson`:** a file with an alias is refused.
- **`toml-jackson`:**
  - [0.5] It refuses a text nested deeper than 256 levels. With the Jackson that the tool depends on (2.22.4, also in the `fat` jar), its parser refuses such a text as soon as it reaches that depth; the table of the document, the parts of dotted keys and table headers, arrays and inline tables count as levels. The tool also counts the levels of the tree it has read, without recursion. Its writer refuses a document whose dotted keys would take more than 16,777,216 characters together.
  - [1.0] It reads with the mapper of `JacksonTomlOps.INSTANCE` (4.5, 128 levels). Its writer refuses a text longer than 16 times the migrated data written as compact JSON, or 1,048,576 characters if that is more.
- **`xml-jackson`:** no DTD is processed and no external entity is loaded. [1.0] The reader switches both off itself. [0.5] The reader is Jackson's default `XmlMapper`, which does not process DTDs.

**4.7 Field names in warnings.**

[1.0] When a rule writes over a value, it warns with the name of the field. Such a name can come from data (for example through `Rules.flattenField`). The warning writes its control characters as their codes and keeps at most 100 of its characters.

[0.5] Rules write no warnings.

### 5. Not Guaranteed, by Design

- **The library does not parse documents.** In the library, the application's parser runs before Aether Datafixers sees any data: `Yaml.load`, `Gson`, an `ObjectMapper` or a `TomlMapper` of its own, or the mapper of an adapter ([1.0] other than `JacksonTomlOps.INSTANCE`). What that parser accepts, and what it costs, is the parser's. Examples:
  - SnakeYAML resolves aliases and merge keys while it loads. It computes hash codes of keys over every place.
  - SnakeYAML spends time that grows with the square of the number of keys of one hash code that Java cannot order.
  - Jackson's TOML parser without the fix of CVE-2026-85278 (fixed in 2.18.10, 2.21.6 and 2.22.2) counts only arrays and inline tables as levels. With the fix, it counts the parts of dotted keys and table headers as well, against `maxNestingDepth` (default 1,000), and that depth can need more stack than a thread has.

  The guarantees of section 4 start when the data reaches a protected entry point. [1.0] The only parser that we configure in the library is the mapper of `JacksonTomlOps.INSTANCE` (4.5). [0.5] The library configures no parser; this includes TOML, whose nesting the library does not limit on this line.
- **There is no size limit in the library.** Memory and time grow in proportion to the document. A large document needs a large heap. [0.5] The command-line tool has no size limit either.
- **The limits are bounds, not zero cost.** Within the limits of 4.3, one operation can still make up to 10,000,000 values from a short file with aliases. [0.5] This applies to `wrap`, the copies and the conversion before each rule as well. Indented output of the command-line tool can be about 35 times as large as compact output, for data nested close to 32 levels.
- **TOML needs much more memory than its size.** Jackson builds a node for every part of a dotted key or table header. TOML that is accepted can need about 250 bytes of heap per byte of text in the `toml-jackson` format of the command-line tool, and [1.0] in the mapper of `JacksonTomlOps.INSTANCE`. This cost grows in proportion to the size of the text: it is the cost of a large document ("no size limit" above), not a missing limit. In the command-line tool, a file that needs more memory than the JVM has fails alone (isolation, 4.6). Limit the size of TOML text from others (section 6).
- **The stack backstop of 4.1 is a last resort.** 4.1 guarantees reading to its depth without a `StackOverflowError` on threads with at least the default stack and for the common codecs of the library. On a thread with less stack, with codecs that wrap each level in many more codecs, or for a read that starts with little stack left, a read gets an error result where the library catches the overflow; otherwise the `StackOverflowError` reaches the caller. The overflow can also end inside other code that runs at that moment.
- **Shared data is not cheap to serialize.** After `wrap`, a text, and a list or map ([0.5] once the count of 4.3 is exceeded), that aliases put in several places stay one object in all of them. A serializer of the application, a format without aliases, or `Yaml.dump` with `DumperOptions.setDereferenceAliases(true)` writes every place in full.
- **`equals`, `hashCode` and `toString` of data are not bounded.** They are the methods of Java's collections and of the Gson and Jackson trees. `Dynamic` is a record, so its methods are those of its value. They walk the whole value, with recursion and at every place of a shared list or map. The library does not call them on lists or maps of data, apart from map keys and set elements of SnakeYAML data, which SnakeYAML has already hashed while loading.
- **The data version is not checked.** The version written in a document chooses the fixes that run. `update` refuses a version above the target version with an `IllegalArgumentException`; a version below the oldest fix runs every fix from there. A false version within the range of the fixer gives wrong values in that one document. The library does not validate the result against a schema.
- **Content is not kept secret.** Diagnostic reports and snapshots contain the data before and after each fix, by design. Error messages name kinds and not content to bound memory (4.2), not as a promise of confidentiality. `--verbose` prints stack traces with paths and class names.
- **Text that the application or its fixes log from data is the application's.** The products' own messages and warnings follow 4.6, 4.7 and the implicit policy (see the start of this section).
- **Migrated output is data.** The command-line tool writes it as the format's writer encodes it. Control characters inside values are not replaced there; for example, JSON writers leave C1 controls as they are. Do not print output from others to a terminal unchecked.
- **The command-line tool trusts the folders it works on** (section 2). It follows links for reading and for writing in place, so whoever can place links in a folder that is migrated in place chooses which files are rewritten, as long as their content parses in the format. It does not defend against entries that change during a run: [1.0] a file that is replaced by a named pipe between the check and the read is not refused. [0.5] The tool reads devices and named pipes it is given, and a named pipe without a writer blocks the run.
- **Use across threads against the documentation is the caller's bug.** Using a component from several threads against its documentation is not a vulnerability. A race in a component documented as thread-safe is judged like any other report.

### 6. What Is on the Application

- **Limit the size of what you accept**, on the bytes, before parsing. Set the limits of your parser:
  - Jackson: `StreamReadConstraints` (`maxNestingDepth`, `maxDocumentLength`, `maxStringLength`).
  - Gson 2.11 and later: `JsonReader.setNestingLimit`.
  - SnakeYAML: `LoaderOptions.setCodePointLimit`, `setNestingDepthLimit`, `setMaxAliasesForCollections`.
- **Use safe parsers.** Load YAML from others with `new Yaml(new SafeConstructor(loaderOptions))`. Keep external entities and DTDs switched off in an `XmlMapper` of your own. Reject aliases before loading if you do not need them: go through `new Yaml(options).parse(reader)` and refuse at the first `AliasEvent`.
- **TOML from others.** A `TomlMapper` with Jackson's defaults has only Jackson's limit: without the fix of CVE-2026-85278 (section 5) it does not count dotted keys and table headers at all; with the fix, it allows 1,000 levels, which a small thread stack may not hold.
  - [1.0] Read TOML from others with the mapper of `JacksonTomlOps.INSTANCE`, and resolve a Jackson with that fix (4.5), also where dependency management (for example of Spring Boot) chooses the Jackson version.
  - [0.5] Limit the size of TOML text from others before you parse it, and parse it on a thread with the default stack or more.
- **Pass loaded YAML through `SnakeYamlOps.wrap`**, and call `SnakeYamlOps.unwrap` before `Yaml.dump`.
- **Call your outermost codec with `parse`.** Then all reads inside it are counted together (4.3). A codec of your own, not built from the combinators of the library, that takes list elements or field values out of the data itself and decodes each part with `decode`, makes each part a read of its own, counted on its own.
- **Read untrusted data on threads with at least the default stack.** The error result that a read returns when the stack ends (4.1) is a last resort: a stack that ends can also end inside other code that runs at that moment.
- **Your own code is yours.** This covers fixes, codecs written without the combinators of the library, recursion, pretty-printing, logging, serialization, and calls of `equals`, `hashCode` or `toString` on data. Expect every type for every value.
- **Check the version and the result.** Accept only versions between the oldest you support and the current one. Check the migrated values, for example by reading them into a record.
- **Limit parallel work.** Run imports of untrusted documents with a bounded number of parallel jobs, ideally in a process that can be restarted.
- **Protect diagnostic reports, logs and the actuator endpoint.** Switch snapshots off for data from others (`DiagnosticOptions.minimal()`) unless you need them. Spring Boot exposes only `health` over HTTP by default. If you expose the `datafixers` endpoint, secure it.
- **Command-line tool:** run it only on files and folders you mean to process. Do not migrate a folder in place when others can create entries or links in it; check the links of a folder that comes from others, or write to `-o`. Check the size of files from others first, of TOML files in particular (section 5). [0.5] Give it regular files only. Do not show `--verbose` output to others, and do not print migrated output from others to a terminal unchecked.

### 7. How We Classify Reports

We follow the CVE Program's rules for deciding what a vulnerability is (CNA Operational Rules, section 4.1).

| Vulnerability (in scope) | Not a vulnerability (bug, hardening or documented behaviour) |
|---|---|
| A bypass of a limit or guarantee of section 4 through a protected entry point. Example: a short YAML file that makes a codec build more values than `MAX_REPEATED_VALUES` allows; [1.0] TOML deeper than 128 levels through the mapper of `JacksonTomlOps.INSTANCE`, with a Jackson that has the fix of 4.5. | Cost inside the application's own parser, before the data reaches the library. The parser is an object of the application (section 2), and the weakness is in the parser's product, not in ours: report it there (rule 4.2.16.6). Example: alias expansion inside `Yaml.load`, a `TomlMapper` of your own, [0.5] the nesting of TOML in Jackson's parser, [1.0] the mapper of `JacksonTomlOps.INSTANCE` with a Jackson without the fix of 4.5. |
| A `StackOverflowError` that escapes a protected entry point outside the last-resort cases of 4.1 and section 5, or an `OutOfMemoryError` from memory out of proportion to the size of the document (see the next row), on a document that the parser of its format accepts with its default settings (Gson, Jackson or SnakeYAML in the versions this release depends on; for the command-line tool, its own readers). | One document that is simply large: memory in proportion to its size is documented behaviour (section 5, "no size limit"; section 6, "limit the size"), for example a TOML file that needs about 250 bytes of heap for each of its bytes (section 5). Many documents at once: brute-force resource exhaustion (rule 4.1.5). |
| Memory or time that grows faster than the size of the document through a protected entry point (size times depth, exponential through aliases, quadratic through keys). | A cost that stays within a documented bound. Example: 10,000,000 values from aliases, or indented output about 35 times compact output. |
| A protected entry point that lacks a defence that is common for its kind of input (depth, aliases or amplification, keys of one hash code, length of numbers), so that a small input costs far more than its size: a missing common defence (rule 4.1.5, CWE-770). | Hardening suggestions: a smaller limit, a limit on a path that the application owns, faster counting (OpenSSF guide). |
| A default configuration that leads to such an impact (rule 4.1.3). Example: before 0.5.1 and 1.0.0-rc.2, `DiagnosticOptions.defaults()`, which `DiagnosticContext.create()` uses, captured snapshots and turned the whole document into text before cutting it to `maxSnapshotLength`. | A non-default configuration or runtime choice that the application made and that this section documents (rule 4.1.3.5). Example: a `maxSnapshotLength` that the application raises, snapshots switched on for data from others, or a read on a thread with less stack than the default (4.1, 4.5, section 5). |
| Command-line tool: one regular file whose content stops or disturbs the processing of the other files (beyond `--fail-fast`); control characters from a file name or from file content that reach the tool's own messages where 4.6 says they do not; a write outside the places of 4.6; a Java object created from a YAML tag; an external entity loaded from XML. | Command-line tool: values the operator types (they are trusted); the entry type of an input (link, device, named pipe) and the target of a link, which are the operator's (section 2); a file swapped during a run; `--verbose` output; control characters in the migrated data that the tool writes as output. |
| | Code of the application: its fixes, its own codecs that split data and decode the parts with `decode`, codecs that wrap each level in many more codecs than those of the library (4.1), its calls of `equals`, `hashCode` or `toString`, its logging, and its serializer settings such as `DumperOptions.setDereferenceAliases(true)`. |
| | The actuator endpoint, its selector and the health indicator, when the application exposes them without protection (section 6). |
| | Wrong values from a false data version, or data that is valid for the migration but not for the application. |
| | A weakness inside Gson, Jackson or SnakeYAML. Report it to them. Updating a dependency is not a vulnerability of ours (rule 4.1.11). |
| | Functional bugs: wrong output, lost formatting, an exception on legal input, use across threads against the documentation. |

Separate weaknesses that can be fixed independently get separate advisories (rules 4.1.9 and 4.2.11); this rule comes first. Conditions that only together cause an issue are one vulnerability (rule 4.1.10). A report of an incomplete fix of an earlier advisory updates that advisory when it has the same root cause and cannot be fixed independently of it.

---

## Security Features

### Automated Security Scanning

This project uses multiple automated security tools:

- **GitHub CodeQL** - Static Application Security Testing (SAST)
- **OWASP Dependency-Check** - Known vulnerability detection in dependencies
- **GitHub Dependency Review** - Pull request dependency analysis
- **Dependabot** - Automated dependency updates

All scans are executed automatically in CI pipelines on every pull request and release build.

---

## Supply Chain Security

### Artifact Integrity & Signing

All official release artifacts of **Aether Datafixers** are **cryptographically signed** to guarantee integrity and authenticity.

- All release artifacts are **GPG signed**
- Signatures are generated during the release pipeline
- Each published artifact is accompanied by a corresponding `.asc` signature file
- Consumers can verify artifacts before usage

Example verification flow:

```
gpg --verify artifact.jar.asc artifact.jar
```

Unsigned or modified artifacts **must not be trusted**.

---

### Signing Keys

- A **dedicated GPG key** is used for automated GitHub releases and deployments
- Release signing keys are **separate from personal developer keys**
- Private key material is **never committed** to the repository
- Keys are stored securely using CI secret management

The signing process is fully automated and enforced during release builds.

---

## Reporting a Vulnerability

If you discover a security vulnerability in **Aether Datafixers**, please report it **privately**.

### Contact

- **Email:** `security@splatgames.de`
- **GitHub Security Advisories:**  
  https://github.com/aether-framework/aether-datafixers/security/advisories/new
- **GitHub Issues:**  
  Do **not** report security vulnerabilities in public issues.

---

## Disclosure Process

1. Report the issue privately
2. Acknowledgment and fix within the times in the [Response Time SLA](#response-time-sla) table below
3. Security advisory published after resolution

---

## Response Time SLA

| Severity                 | Acknowledgment | Fix Timeline |
|--------------------------|----------------|--------------|
| Critical (CVSS 9.0-10.0) | 24 hours       | 72 hours     |
| High (CVSS 7.0-8.9)      | 48 hours       | 14 days      |
| Medium (CVSS 4.0-6.9)    | 48 hours       | 30 days      |
| Low (CVSS 0.1-3.9)       | 72 hours       | Next release |

---

## Security Best Practices

- Always use the **latest release** of a supported line (see *Supported Versions*)
- Verify **GPG signatures** of all downloaded artifacts
- Enable automated dependency updates
- Validate input data at system boundaries
- Follow *What Is on the Application* in the security model above
- Avoid sensitive data in logs
- Review the attached **SBOM** for dependency transparency

---

## Vulnerability Disclosure Policy

We follow a **coordinated disclosure** process:

1. Private disclosure
2. Fix development
3. Advisory preparation
4. Coordinated release
5. Public disclosure when the fixed releases are available on Maven Central

---

## Security Audits

Security audits are welcome.

- Contact `security@splatgames.de` before starting
- Follow responsible disclosure practices
- Researchers may be credited with permission

---

## PGP Key

For encrypted communication and release verification:

- **Key Purpose:** Release artifact signing
- **Key ID:** 37B59B93DC756EE8
- **Fingerprint:** C6BE25BF2A4639A67A491EBD37B59B93DC756EE8
- **Accessable in repository:** `KEYS`

Contact: **security@splatgames.de**

---

Thank you for helping keep **Aether Datafixers** secure.