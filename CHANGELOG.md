# Changelog

All notable changes to this project will be documented in this file.

This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [1.0.0-rc.3] - 2026-12-31

### Security

- Decoding SnakeYAML data with codecs and types, wrapped by `SnakeYamlOps.wrap` or not, bounds the values it reads with the limits of a conversion into Gson or Jackson (`SnakeYamlOps.MAX_REPEATED_VALUES`, `MAX_REPEAT_FACTOR` and `MAX_DEPTH`). Beyond them, `Codecs.list`, `fieldOf`, `optionalFieldOf`, record codecs and the codecs of types return an error result, with the message of the conversion, before they build anything. Data within the limits decodes as before.
- Map keys that are lists, maps or sets share `SnakeYamlOps.MAX_KEY_TEXT` for all keys of one call of `SnakeYamlOps`, such as `getMapEntries` or `createMap`, also on data that did not pass through `SnakeYamlOps.wrap`. Until now, the limit applied to each key of such a call on its own.
- `Codecs.list`, `fieldOf` and `optionalFieldOf` read lists and maps nested up to 128 levels inside each other, in any format. A deeper read returns an error result that names the limit. For the common codecs of the library, the default stack of a thread holds this depth. On a thread with a smaller stack, or with codecs that wrap each level in many more codecs, the stack can end before it; then the read returns an error result where the library can catch the overflow, as a last resort, and otherwise the `StackOverflowError` reaches the caller (see `SECURITY.md`). A refusal for this limit, the stack or the count of SnakeYAML data is final until the outermost read ends: every later read of a list, or of a field that is present, inside the same read returns it; `Codecs.either`, `Codec.either`, `Codec.orElse` and the types of `DSL.or` return it instead of trying another way; `Codecs.optional` returns the error of its codec instead of an empty value; and the recursive types of `DSL` keep their refusals the same way, so such data never decodes to another value. The next read on the thread starts without this state, also after a read that ended with a `StackOverflowError`.
- The `yaml-snakeyaml` format of the command-line tool limits the keys of one map, and the elements of one set, that Java cannot keep apart quickly, to the number on the limits page. A file beyond it is refused before the map or set is built; the message names its line and column, but no content of the file.
- `SnakeYamlOps.wrap`, `unwrap`, and the copies of `SnakeYamlOps` limit the elements of one set that Java cannot keep apart quickly in the same way, and refuse a set beyond it with an `IllegalArgumentException`.
- The command-line tool writes control characters as their codes, such as `\u001B` for an escape character, in the text it prints that can come from files: the names of files, and the messages of parsers and of errors, which can quote the content of a file, in the lines of `validate`, the errors, `--verbose` lines, stack traces and the text report of `migrate`, and the messages about input and output files. It does the same in the errors in the arguments that picocli prints and for option values in the error messages about them, such as an unknown format or type. Other values that the operator types, such as the bootstrap class that `info` prints, are printed as given. This covers the C0 and C1 control characters, DEL, U+2028, U+2029, and the characters that change the direction of text. Until now, such characters reached the terminal or log as they were, and could change what the output showed.
- The warning of a rule that replaces an existing value writes the name of the field with each control character as its code, and names a field of more than 100 characters by its start and its length. This holds for the names that `Rules.flattenField` writes. The same characters are written as codes as in the command-line tool.

### Fixed

#### Command-line tool (`aether-datafixers-cli`)

- `migrate` and `validate` read only regular files, also through a link. A device, a named pipe, or a link to one of them is reported as `Not a file` before anything is read, and the files after it are processed. Until now, such an input was read without the size limit of 100 MB, or the tool waited for it without end. The read of a file also stops one byte after the limit, so a file that grows while it is read is refused as well.

### Documentation

- The options of the command-line tool say how much larger indented output of deeply nested data can be, and that `--no-pretty` writes it compact.
- `SECURITY.md` has a new section *Security Model*. It says which inputs are untrusted, which entry points protect against them, which limits hold there and what stays with the application, and that reports are judged against it. The table of supported versions lists the latest release candidate of 1.0.0.

---

## [1.0.0-rc.2] - 2026-12-29

### Security

This release fixes the problems described in two security advisories, GHSA-gx87-5wwq-25c4 and GHSA-hr4x-mqh2-ggcv. Both concern data whose lists and maps occur in many places, as YAML aliases can make them, or are nested very deeply. All walks over data now keep their own stack and follow at most `MAX_DEPTH` levels, lists and maps that occur in several places are copied once within SnakeYAML and for each place only within limits, conversions into Gson and Jackson count their copies before they build anything, and the command-line tool bounds what it reads and writes. The limits are listed under Fixed below and on the page "Limits and defaults" of the documentation.

All users of 1.0.0-rc.1 and earlier versions should upgrade to 1.0.0-rc.2, in particular applications that migrate YAML, JSON, TOML, or XML from sources they do not control. There is no configuration that gives the same protection on an older version.

### Breaking Changes

These changes need changes in code, builds, or scripts that use them:

| Changed | What to do |
|---------|------------|
| Spring Boot starter: the enum `DynamicOpsFormat`, the classes `AetherDataFixersProperties.ActuatorProperties` and `MetricsProperties`, and the properties `default-format`, `actuator.*`, `metrics.*`, and `primary` and `description` of a domain are gone. They had no effect (#341) | Delete them |
| Spring Boot starter: the six beans `defaultGsonOps`, `defaultJacksonOps`, `defaultJacksonYamlOps`, `defaultSnakeYamlOps`, `defaultJacksonTomlOps`, and `defaultJacksonXmlOps` are gone (#341) | Inject the ops by their class, for example `GsonOps` |
| CLI: `--backup` and `--pretty` keep the default on. Until now, they switched it off (#333) | Use `--no-backup` and `--no-pretty` |
| CLI: a wrong command line ends with exit code 1. Code 2 only means that `validate` found files to migrate (#338) | Adapt scripts that test for 2 |
| CLI: an unknown type, target version, or report format is an error, and so is a `--format` that does not fit the fixes. Nothing is written then (#336, #337) | Correct the arguments |
| CLI: a target version inside a fix, such as 150 for a fix from 100 to 200, is an error, and nothing is written | Pass a version at which a fix starts or ends |
| CLI: `migrate` writes the new version into the version field (#332) | Remove a step that did this after the command |
| CLI: `ReportFormatter.forFormat` throws an exception for an unknown name | Pass a name from `ReportFormatter.availableFormats()` |
| BOM: it manages only the modules of Datafixers, no third-party libraries (#396) | If your build took the version of Gson, Jackson, or another library from the BOM, name it yourself |
| Examples, benchmarks, and functional tests are no longer published (#347) | Remove dependencies on them |

Some results change without a compiler error:

- `INT`, `LONG`, `SHORT`, and `BYTE` codecs reject fractions and numbers out of range (#362). `floatRange` and `doubleRange` reject NaN (#363).
- A record codec rejects data that is not an object, also if all of its fields are optional (#395).
- A rule never replaces a text, a number, or a list by an object to write a field into it (#356).
- `Rules.ifFieldEquals` compares numbers by value: 5 equals 5.0, but not 5.7. A value of an unsupported type is rejected when the rule is created (#361).
- An empty segment in a path, such as `a..b`, is an `IllegalArgumentException` (#349).
- `prettyPrintSnapshots` is on by default and now has an effect: a snapshot spans several lines. `maxSnapshotLength` counts the printed text (#360).
- A `maxSnapshotLength` of 0 in `DiagnosticOptions` stands for the largest length of 1,048,576 characters instead of no limit, as in 0.5.1. A text, list, or map that occurs in many places of the data could make a snapshot far longer than the data in memory. The default of 10,000 characters is unchanged.
- `FixCoverage.isFullyCovered()` and `isCovered(type)` are `false` if a type could not be checked, for example one declared with `DSL.remainder()` alone (#370).
- `null` in TOML data is left out instead of becoming an empty text, and `null` in a list is an error (#378).
- A type made with `DSL.and` reads only an object. If all its parts are absent, it writes an empty object instead of `null`.
- A tagged choice lists its variants sorted by tag, so its description is the same in every run.
- `Rules.seq`, `seqAll`, `choice`, `Fixes.composite`, `DSL.and`, and `DSL.or` reject a `null` element when they are built, and `Iso.set` rejects a `null` source.
- `DataFixRegistry.getFixes` and `hasFixesInRange` return an empty result for a range whose start lies after its end, instead of throwing.
- `help` with a wrong command line ends with exit code 1, like every other command.
- In the command-line tool, `YamlSnakeYamlFormatHandler.parse` returns a `BigDecimal` for a decimal that a `double` cannot hold, and `TomlJacksonFormatHandler.parse` returns an empty object for empty text instead of throwing (#405, #414).
- The testkit compares numbers by value in all six formats: with Jackson, SnakeYAML, TOML, and XML data, a comparison of 5 with 5L or 5.0 passes instead of failing. A text is still never equal to a number.
- With all adapters, the results of `set`, `remove`, the merge methods, the rules, and `DataFixer.update` share the parts they did not change with their input; until now, only some operations of `SnakeYamlOps` did. If you change a result in place, for example with `ObjectNode.put`, copy it first with `ops.convertTo(ops, value)`, or the input changes too.
- `SnakeYamlOps`: `wrap`, the copies that `set`, `mergeToList`, and `mergeToMap` make, and a conversion into SnakeYAML copy each list, map, or set of their input once, so that time and memory grow with the distinct ones, however often they occur. A list or map that occurs several times in the input, through YAML aliases, a tree built in Java, or a fix that puts one default map into many entries, occurs as one object several times in the result, never as the object of the input. A change to it in place shows in all its places. Until now, each place got a copy of its own. `unwrap`, which makes the objects for `Yaml.dump`, still gives each place a copy of its own, so that the file has no aliases and `Yaml.load` with the default `LoaderOptions` reads it. Only where that would make more values again than `MAX_REPEATED_VALUES` and `MAX_REPEAT_FACTOR` allow, as nested aliases can, does `unwrap` keep one copy for all places, and `Yaml.dump` writes it once with an anchor and then aliases. Do not set `DumperOptions.setDereferenceAliases(true)` for such data: it writes every place in full again.
- `Codecs.optional`, `Codec.optionalOf`, `Type.optional`, and `DSL.optional` read only `null` as empty. A value of the wrong type is an error instead of an empty optional, which the next save dropped. An optional part of an object, such as `DSL.optional(DSL.field("b", ...))` inside `DSL.and`, is empty while none of its fields is there, and an error while one of them does not fit (#406).

### Fixed

#### Rules and fixes (`aether-datafixers-api`, `aether-datafixers-core`)

- Fixes with rules work with schemas that declare fields or a tagged choice, also with the rules of `Fixes` (#350).
- A rule that writes over a field that holds a value, such as `renameField` to a name that is taken, compares the old and the new value without recursion and at most the new constant `Rules.MAX_COMPARED_VALUES` (10,000) of their values. Larger values count as different, and the rule warns.
- The cache of parsed paths of rules keeps at most 1,024 paths of at most 256 characters, also when many threads add paths at once. A full cache is emptied; longer paths are parsed each time.
- A number in a path reads and writes an entry of a list, where the rule replaced the list by an object before. `removeFieldAt` takes the entry out (#349).
- `moveField` between two entries of one list moves the entry to the target index and replaces nothing: `[1,2,3]` with `l.0` to `l.1` becomes `[2,1,3]`, where the value landed one index too low and overwrote another entry. The target path counts without the moved entry, also for a target inside a later entry of the same list.
- `groupFields` without any of its source fields no longer writes an empty object (#357).
- `flattenField` moves all fields of the nested object in one step, instead of copying the outer object once for each field.
- Reports list the field operations of rules inside every wrapper, such as conditions and the rules of `Fixes` (#359).
- `everywhere`, `topDown`, and `bottomUp` visit the value of a named type once instead of twice (#354).
- Rules reach the values inside lists, optionals, and pairs of a field (#354).
- `DiagnosticContextImpl.clear()` also resets the report, and an update between equal versions gives a report (#358).
- An `Error` in a fix reaches the caller, and the report stays readable (#358).
- A snapshot cut by `maxSnapshotLength` no longer ends in half a surrogate pair.
- Snapshots stop printing soon after `maxSnapshotLength` instead of printing the whole document before the cut, also without `prettyPrintSnapshots`. A snapshot in one line has the form of JSON for every format, like a snapshot over several lines. A date, binary data, `NaN`, an infinity, and other values that JSON has not are written as text. The printer keeps its own stack instead of the Java stack, so very deep data gives a snapshot instead of a `StackOverflowError`, also on a thread with a small stack.
- The default context fills each `{}` of a message with the next argument, and never a `{}` inside an argument.

#### Types, codecs, and optics (`aether-datafixers-api`)

- Writing a product of fields keeps every field and the remainder (#351). An optional field that was emptied does not come back from the remainder.
- Recursive types can refer to themselves (#352).
- Reading or writing data of a recursive type passes through its self-reference at most `TypeFamily.MAX_RECURSION_DEPTH` (128) times. Deeper data is an error of the result instead of a `StackOverflowError`, and so is data that needs more stack than the thread has. The count belongs to the thread, so a read that starts inside another read on the same thread shares the limit with it, as the JavaDoc of the constant describes.
- `Dynamic.convert` returns the same `Dynamic` for its own ops instead of a copy, so a rule no longer copies data that already has the ops of the rule. The result shares its value with the original; use `convertTo` of the ops for a copy.
- Error messages of codecs and types name the kind of a value instead of its content, for example `Expected an object, but found: a list`. Numbers outside the range of a codec and unknown tags are named by the range and by the length of the tag, not by their digits or text, for example `Value outside of range [6, 72]`, `Number is out of range for int`, or `Unknown tag value: a text of 7 characters, expected one of: preview, terminal`.
- `Codecs.either` and `Codecs.list` shorten nested error messages to `Codecs.MAX_NESTED_MESSAGE_LENGTH` characters, half from the beginning and half from the end, where the innermost cause stands, so that the message of two alternatives that both fail stays short on deeply nested data. The JavaDoc of `Codecs.either` and `DSL.or` describes the running time of two alternatives that both read a nested value.
- `Codecs.pair` writes two field codecs into one object. For two plain values, it reports an error instead of dropping the first one (#353).
- An exception from the constructor of a record becomes an error of the codec. `decode` and `encode` throw `DecodeException` and `EncodeException` with the cause (#364).
- A tagged choice writes the changed tag instead of the old one (#365).
- A composed `Iso` can be composed again (#366).
- Combining two results never passes on a partial value of the wrong type. The error message of a record names every field that does not fit (#387).
- `Finder.field(..).set` leaves data that is not an object unchanged (#394).
- Error messages of optics name the kind, the id, and the path (#386).
- `Finder.remainder` accepts a field name more than once, and `Finder.identity()` is neutral on the right of `then`.
- `Codecs.optional` and `Type.optional` no longer turn a value of the wrong type into an empty optional, so reading and writing data once keeps that value or reports it (#406).

#### Format adapters (`aether-datafixers-codec`)

- Error messages of the six adapters name the kind of a value instead of its content, for example `Not a number: string` or `Not an array: object`. Messages about deeply nested data stay small, also when a rule of one format converts data of another. Two keys of a YAML map that become the same string are named by the positions of their entries and the length of the text.
- A conversion between formats, and the copy that `convertTo` makes within one format, follow lists and maps up to `MAX_DEPTH` (1000) levels, a constant of each adapter and the depth that Jackson's parsers accept by default. Deeper data ends in an `IllegalArgumentException` instead of a `StackOverflowError`, also for a rule of one format on data of another.
- A conversion between formats converts a list or map that occurs more than once in its input once, such as SnakeYAML aliases that did not pass through `SnakeYamlOps.wrap` or one default map that a fix put into many entries. Into SnakeYAML, this one result takes all its places. Into Gson or Jackson, each further place gets a copy; these copies may have at most `SnakeYamlOps.MAX_REPEATED_VALUES` (10,000,000) values, or `SnakeYamlOps.MAX_REPEAT_FACTOR` (4) times as many values as occur once in the input if that is more; each element of a list, an empty list or map included, and each entry of a map counts as one value. A conversion from SnakeYAML counts them before it builds anything and otherwise ends with an `IllegalArgumentException` that names the limit. A list or map that contains itself is refused the same way. A tree of Gson or Jackson is not counted: their parsers never put one node in several places, so such a node comes from a program, such as a fix that writes one default object into every entry, and it is converted at each place.
- `SnakeYamlOps`: `mergeToList` and `mergeToMap` report a value nested deeper than `MAX_DEPTH` as an error result, and `set` throws an `IllegalArgumentException`, as documented. Until now, all three threw an `IllegalStateException`. All of them count the list or map that the value is put into, so that a value with `MAX_DEPTH` levels is an error in each of them.
- `SnakeYamlOps.wrap`, `unwrap`, and the copies of the adapter end with an `IllegalArgumentException` for a list, map, or set that contains itself, such as `a: &a [*a]`. They follow at most `MAX_DEPTH` levels. Until now, a list that contains itself ended in a `StackOverflowError`. The texts of keys of maps that are lists, maps, or sets count towards `MAX_KEY_TEXT`. The messages of these limits name lists, maps, and sets instead of YAML aliases.
- Gson, Jackson JSON, YAML, TOML, and XML: `mergeToList`, `mergeToMap`, `set`, and `remove` return a new outer object or array that holds the values of the given one, as `SnakeYamlOps` does, instead of a copy of every level made by the library. A change takes time in the number of fields of the outer object, and data below an unchanged field is not walked. The value they put in is copied with the same limits as `convertTo` within one format: up to `MAX_DEPTH` levels, counting the list or map it is put into, with recursion over a few levels only, so writing deeply nested data on a thread with a small stack ends in an error of the result. `mergeToList` and `mergeToMap` report a copy beyond the limits as an error result, and `set` throws an `IllegalArgumentException`.
- Gson, Jackson JSON, YAML, TOML, and XML: the copies within one format refuse a list or map that contains itself, with an `IllegalArgumentException` or an error result of the merge methods. A node that a program put in several places is copied at each place.
- Conversions between formats, the copies within one format, and `SnakeYamlOps.wrap`, `unwrap`, and its copies keep the lists and maps they walk on a stack of their own instead of the Java stack. Data up to `MAX_DEPTH` levels converts on a thread with a small stack, and deeper data ends in an `IllegalArgumentException`.
- `SnakeYamlOps`: an alias to a text, a number, or a binary value of 48 bytes or more is made once by `wrap`, `unwrap`, the copies of the adapter, and a conversion to another format, and all places of the alias share the result. A date and a shorter binary value are copied at each place. The same holds for one value in many places of a tree built in Java, such as a value that a fix writes into every entry. A key that is a list, map, or set becomes the text of its copy, made at each place of the key; all such texts of one copy or conversion end with an `IllegalArgumentException` beyond the new constant `MAX_KEY_TEXT` (10,000,000 characters). The pairs of `!!pairs` become lists.
- Converted numbers keep their kind and all digits (#369).
- TOML: whole numbers with 19 or more digits are read correctly with the mapper of `JacksonTomlOps.INSTANCE`.
- TOML: the mapper of `JacksonTomlOps.INSTANCE` refuses a number with more digits than its parser accepts without reading it first.
- TOML: the mapper of `JacksonTomlOps.INSTANCE` reads integers with up to 1000 digits whatever their sign; until now a positive integer could have 1042 digits and a negative one 1000. It reads arrays and inline tables nested up to the new constant `JacksonTomlOps.MAX_NESTING_DEPTH` (128) levels, the table of the document and the parts of dotted keys and table headers included, also on a thread with a small stack.
- TOML: the mapper of `JacksonTomlOps.INSTANCE` reads a decimal such as `-1234567890123456789.0000000000000000000000000000000000000000` (19 or more digits before the point, 40 zeros after it) as that decimal, not as a whole number. Trees built with the mapper in Java keep such a decimal too, and a `copy()` of the mapper reads long negative whole numbers correctly.
- The mapper of `JacksonYamlOps.INSTANCE` reads and writes infinity and NaN as `.inf` and `.nan` (#392).
- `asInt` and the other number methods return an error for a Gson number that Java cannot convert, such as `1e20000`, instead of an exception.
- A Java object inside a Jackson tree gives an error result if it is read as another type, and it no longer stops a migration with snapshots.
- A value or default value that a change puts into data is copied, so that it is not shared between documents (#398). Unchanged values are shared between the data and the result, as the JavaDoc of `Type.write` and `DataFixer.update` describes.
- `SnakeYamlOps`: keys that are not texts become texts (#374), and `empty()` can start a list or an object in the merge methods (#375). A date or binary value inside a key that is a list or map becomes the text it has as a key of its own, not the name of its class.
- The mapper of `JacksonYamlOps.INSTANCE` writes keys with NEL, U+2028, or U+2029 in double quotes, so they are read back unchanged.
- `JacksonJsonOps.createMap(null)` names the parameter in its exception, like the other adapters.
- Dates and binary values of SnakeYAML become texts in other formats, and sets become lists, instead of `null`. A value that no adapter knows is an `IllegalArgumentException` (#377).
- TOML: decimals such as 2.0 and 1.10 stay as they are (#378), and files without fields or with `inf` and `nan` can be read again (#392). This holds for the mapper of `JacksonTomlOps.INSTANCE`, not for a `TomlMapper` of your own. `mergeToList` accepts lists with different kinds of values (#379).

#### Command-line tool (`aether-datafixers-cli`)

- `XmlJacksonFormatHandler` checks the element names of deep data before it writes without recursion.
- Messages about a file pass on at most 200 characters of the message of the parser (the new constant `FormatParseException.MAX_CAUSE_MESSAGE_LENGTH`), shortened in the middle so that the reason and the position stay. The text of an XML element with attributes, a decimal out of range, and a long value of the version field are named by their length. With `--verbose`, the stack trace still shows the full message of the parser, which can quote the file.
- The writers leave out indentation for data nested deeper than the new constant `FormatHandler.MAX_INDENTED_DEPTH` (32) levels, also with `--pretty`: JSON and XML are written compact, YAML in flow style on one line. Indented text grows with the number of values times their depth.
- `toml-jackson` refuses to write a text that is more than `TomlJacksonFormatHandler.MAX_OUTPUT_GROWTH` (16) times as long as the migrated data written as compact JSON and longer than `TomlJacksonFormatHandler.MIN_OUTPUT_LIMIT` (1,048,576) characters, because TOML writes the full path of keys in front of every nested value. Data that a fix adds counts as well.
- `yaml-snakeyaml` counts the written characters of repeated values, quotes and escape sequences included, when it decides whether to write them with an anchor, and treats dates with the same time as one value.
- A second run on migrated files changes nothing (#332).
- Bare file names work in place. Two inputs with the same output file, a missing output folder, and a folder as input are reported before anything is written (#334).
- A file that already has the target version goes to the output unchanged, and the summary counts it as skipped (#335).
- `xml-jackson` keeps the name of the root element and works without `--from` (#339). An element with both text and attributes or child elements is an error instead of broken XML (#391).
- `json-jackson` and `yaml-jackson` report a file with more than one value or document as an error. Until now, everything after the first one was lost.
- `json-gson` keeps fields with `null` and writes characters such as `<` unescaped (#384).
- `yaml-snakeyaml` keeps `null` values and keys that are numbers (#376). `json-jackson` and `yaml-jackson` keep all digits of decimals (#369).
- `yaml-snakeyaml` writes text with control characters, NEL, U+2028, or U+2029 so that it is read back unchanged, and keeps a U+FEFF at the start. `yaml-jackson` writes a zero with an exponent the same way each time.
- `yaml-snakeyaml` keeps all digits of a decimal that a `double` cannot hold, such as `1.0e+20000` or `0.1000000000000000000001`. A decimal beyond the range of Java, such as `1.0e-9999999999`, is an error instead of zero or infinity (#405). `yaml-jackson` keeps the digits of a decimal after `.nan` or `.inf`, and writes a decimal such as `6E1` as `60.0` at once, so a second run writes the same text.
- `yaml-snakeyaml` writes a value that occurs in several places in full at each place, unless the repeated texts, binary values, and numbers would add more than 1,048,576 characters (the new constant `YamlSnakeYamlFormatHandler.MAX_REPEATED_OUTPUT`) and more than the size of the data with each written once, as many YAML aliases in the input can make them. Then the values that repeat the most are written once with an anchor and referred to with an alias, so the file is written in a small multiple of the size it was read. A list or map that occurs in several places, such as one behind aliases of the input or one default map that a fix put into many entries, is written in full at each place as well, so that readers with the default limit of SnakeYAML for aliases of lists and maps can read the file. Only when writing them in full would add more than 1,048,576 characters to the text with each of them written once, each of them is written once with an anchor instead. The size of the file does not raise this limit, so a large file with a few aliases of one long list or map is written about as long as it was read.
- `yaml-snakeyaml` never writes more than 50 aliases of lists and maps (the new constant `YamlSnakeYamlFormatHandler.MAX_COLLECTION_ALIASES`), the number that it and other readers with the defaults of SnakeYAML accept. A merge key such as `<<: *defaults` puts each list of the merged map into every merging map, so a file with 20 merge keys could be written with hundreds of aliases and not be read again. If anchors would need more aliases, the lists and maps are written in full at each place, as long as the text stays within 3,145,728 characters (`MAX_FULL_OUTPUT`), the length that the reader accepts. This length is measured on the written text with its indentation: an indented text with lists and maps in full that would be longer is written with anchors, or is an error if they would need more than 50 aliases. Data that fits neither way is an error that names both limits, and the file stays as it was.
- `yaml-jackson` refuses a file with a YAML alias such as `*id001`, which Jackson reads as the text `id001`, and names `yaml-snakeyaml` for such files.
- `yaml-snakeyaml` refuses a map key that is a list or map and holds a YAML alias or anchor, such as `? [*a, *a]`, when it reads a file. The message names the line and column of the map.
- `yaml-snakeyaml` no longer logs a key that occurs twice in a map to the error stream. The last value of the key is kept, as before.
- `yaml-snakeyaml` refuses a whole number marked with `!!int` that has more than 10,000 characters (the new constant `YamlSnakeYamlFormatHandler.MAX_INTEGER_LENGTH`), as it reads plain numbers of this length as text.
- `yaml-snakeyaml` refuses a decimal marked with `!!float` that has more than 10,000 characters (the new constant `YamlSnakeYamlFormatHandler.MAX_DECIMAL_LENGTH`) in the same way. The version field and `Rules.ifFieldEquals` take a `BigDecimal` or `BigInteger` of the data as the number it is, without printing it.
- `yaml-snakeyaml` refuses a document whose merge keys, such as `<<: *defaults`, bring more than 262,144 entries into its maps (the new constant `YamlSnakeYamlFormatHandler.MAX_MERGED_ENTRIES`) and more than 2 times the entries that the document holds without them (`MAX_MERGE_GROWTH`). A merge key copies every entry of the merged map, so that a few of them make a document many times as large as its text. Each merged map counts with all its entries, also when the merging map replaces some of them.
- `yaml-snakeyaml` refuses a document in which the keys of maps and the elements of sets that are lists, maps, or sets hold more than 1,000 values together, these lists, maps, and sets included (the new constant `YamlSnakeYamlFormatHandler.MAX_KEY_COLLECTION_VALUES`). Reading many such keys, or long ones, takes far longer than reading other data of the same size. Keys that are texts or numbers are not counted.
- `yaml-snakeyaml` writes a file with a null in a `!!set`, such as `tags: !!set {~, b}`. Until now, writing it failed with a `NullPointerException`.
- `migrate` and `validate` report an `OutOfMemoryError` or a `StackOverflowError` that one file causes as the error of this file and go on with the files after it. Until now, such a file ended the run without a summary.
- `yaml-snakeyaml` reads a document that is only a space of Unicode, such as U+2000, also after writing it. Only spaces, tabs, line breaks, and a byte order mark count as an empty document.
- `toml-jackson` reads an empty file, or one with only comments, as a table without fields, so a file that `migrate` wrote empty can be migrated again (#414).
- `--from` with a `--version-field` that is no valid path is an error, as it is for reading.
- The version of a file is read exactly, and a whole number written as text is accepted (#390). A version field that holds no whole number is named by its kind, such as `a map` or `a text of 5 characters`, not by its value.
- In place, a file is replaced in one step, so an interrupted run never leaves half a file (#402). The new file keeps owner, group, and permissions (#389).
- Standard output always uses UTF-8 (#388).
- The message for a missing file, a forbidden file, or another encoding says what is wrong.
- `--version` and `info` show the version of the tool (#331), and the help texts match the behavior (#340).

#### Spring Boot starter (`aether-datafixers-spring-boot-starter`)

- `MigrationService` knows all domains with lazy initialization and while the application starts, for example in a `@PostConstruct` method (#343). The application starts without a `MeterRegistry` bean (#344).
- The application starts with a fixer bean of its own whose bootstrap is not a bean (#393).
- `jacksonOps` ignores mapper beans of other formats. Several mapper beans for one format no longer stop the start: without a primary one, the default mapper is used, and a warning says so.
- `lastDiagnostics` of the actuator endpoint does not depend on the order of the beans (#383).

#### Schema tools and testkit (`aether-datafixers-schema-tools`, `aether-datafixers-testkit`)

- The schema checks see all declared fields (#370), compare them by their path (#371), and include optional fields (#397). A switch between required and optional is a change.
- The schema checks see the tags of tagged choices and the fields of recursive types, and they ignore the order of nested fields.
- `MigrationAnalyzer` finds fixes that start between two schemas and lists fixes for unknown types in `orphanFixes()` (#372).
- The structure check reports a parent that is not registered and ends for a cycle of parents (#373).
- `hasIntField`, `hasLongField`, `hasIntValue`, and `hasLongValue` compare the exact number (#380).
- A schema from `MockSchemas` no longer changes if its builder is used again (#381).
- `MigrationTester.withFixes` works (#331).
- `TypeIntrospector.determineKind` and the `kind()` of an introspected type go by the outermost type: a sum with a product inside is `SUM`, where it was `PRODUCT` (#407).
- Two `FieldInfo`s of the same field are equal, also if its type builds a new codec on each call.
- `RecordingContext` and `AssertingContext` fill each `{}` with the next argument, and never a `{}` inside an argument.
- `DynamicAssert.atPath` fails for an empty part at the end of a path, such as `window.`.
- `DynamicAssert.isEqualTo`, `DataFixTester.verify`, and `MigrationTester.verify` compare numbers by value and exactly in all six formats: 5, 5L, 5.0, and `BigDecimal("5.00")` are equal, 1 and 1.000001 are not, and NaN equals NaN. Before, only Gson compared by value. The message names the first difference. `DataResultAssert.hasValue` and `TypedAssert.hasValue` compare a `Dynamic` the same way.

#### Build

- `aether-datafixers-core` brings `slf4j-api` along (#331).

### Added

#### Rules and fixes (`aether-datafixers-api`, `aether-datafixers-core`)

- A migration warns about versions that none of its fixes covers (#331).
- A `SchemaDataFix` warns if its rule did not match the data (#368).
- A rule that renames, moves, copies, groups, or flattens onto another existing value warns that this value is lost. A rule that cannot write a field warns as well (#331, #356).
- `RuleWarnings.warn(message)` reports a warning from a function that a rule calls (#331).
- `Fixes.walkRecursive` with the ops of the data visits nested values. The method without ops is deprecated and changes only the root (#355).
- `TypeFamily.recursive(String, Function)` describes a type that contains itself (#352).

#### Command-line tool (`aether-datafixers-cli`)

- `--no-backup` and `--no-pretty` (#333).
- `FormatHandler.serialize(data, source, pretty)` gets the text of the old file. Existing implementations work without it (#339).

#### Spring Boot starter (`aether-datafixers-spring-boot-starter`)

- Warnings for several bootstraps without a fixer bean, and for a `CURRENT_VERSION` that cannot be used (#342).

#### Schema tools (`aether-datafixers-schema-tools`)

- `FixCoverage.uncheckedTypes()`, `FixCoverage.hasUncheckedTypes()`, and the issue code `COVERAGE_NOT_CHECKED` name the types that could not be checked (#370).

### Changed

- `MigrationPath.fixCount()` counts fixes, not the steps that have one (#372).
- `FieldDiff.toString()` shows the full path of the field (#371).
- Libraries: Jackson 2.22.4, Gson 2.15.0, Guava 33.7.2, SnakeYAML 2.7, SLF4J 2.0.20, and Spring Boot 3.5.16.
- The JavaDoc of all modules is corrected: examples, defaults, and descriptions that did not match the code (#345, #367, #382).
- Property tests with generated data, fuzz tests with Jazzer for every parser, and model tests cover all modules. `mvn verify -Pfuzz` searches with new inputs.

---

## [1.0.0-rc.1] - 2026-05-12

### Release Candidate

First **release candidate** for the upcoming 1.0.0 GA. The public API has been frozen since v0.5.0 and is now hardened with field-level diagnostics, pervasive null-safety annotations, modernized Javadoc, and a stress / chaos testing framework. Deprecated APIs announced in v0.5.0 have been removed.

### Breaking Changes

The deprecated wrappers announced in v0.5.0 have been **removed**:

| Removed                                                           | Replacement                                                                                                          |
|-------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------|
| `de.splatgames.aether.datafixers.codec.gson.GsonOps`              | `de.splatgames.aether.datafixers.codec.json.gson.GsonOps`                                                            |
| `de.splatgames.aether.datafixers.codec.jackson.JacksonOps`        | `codec.json.jackson.JacksonJsonOps` (JSON) or the format-specific classes (`JacksonYamlOps`, `JacksonTomlOps`, `JacksonXmlOps`) |
| `TestData.jackson()`                                              | `TestData.jacksonJson()`                                                                                             |

These changes need changes in code that uses them:

| Changed | What to do |
|---------|------------|
| `Fixes.fixTypeEverywhere(String, Type, Function)` is now `fixTypeEverywhere(String, DynamicOps<T>, Type, Function)` | Pass the ops of your format as the second argument |
| `new DiagnosticOptions(boolean, boolean, int, boolean)` has the fifth parameter `captureFieldDetails` | Use `DiagnosticOptions.builder()`, or pass the fifth value |
| `new RuleApplication(...)` has one more parameter, the list of field operations | Use `RuleApplication.of(...)`, or pass the list |
| `ReportFormatter` (CLI) has the new abstract method `formatDiagnostic(String, String, MigrationReport)` | Implement it in your own report formats |
| `MigrationService.MigrationRequestBuilder` (Spring) has the new abstract method `withDiagnostics(DiagnosticOptions)` | Implement it in your own builders |
| `DataFixerEndpoint.DomainSummary` and `DomainDetails` (Spring) have more constructor parameters | Pass the new values; the JSON has the new fields `error` and, for a single domain, `lastDiagnostics` |

Some results change without a compiler error:

- `DataFixerContext.info` and `warn` fill `{}` only. In 0.5.0, `context.info("moved %s", x)` printed the value; now the message has no value. Replace `%s` with `{}`.
- The metric tag `error_type` holds one of `fix_error`, `decode_error`, `encode_error`, `registry_error`, `datafixer_error`, and `unknown_error` instead of the class name of the exception.
- The status of a failing domain in the actuator endpoint is `DOWN` instead of `DOWN: <message>`. The message is in the new field `error`.
- Backup files of the CLI are named `<file>.bak.<time>` instead of `<file>.bak`, so a new backup no longer replaces the old one.

### Added

#### Field-Level Diagnostics (`aether-datafixers-api`, `aether-datafixers-core`)

- New `FieldOperation` record capturing structured per-field metadata (operation type, field path, target field name, description)
- New `FieldOperationType` enum (`RENAME`, `ADD`, `REMOVE`, `TRANSFORM`, ...)
- New `FieldAwareRule` interface implemented by every field operation in `Rules`
- Field metadata propagates through `seq`, `seqAll`, `choice`, `batch`, `topDown`, and `bottomUp` combinators
- `MigrationReport` and `FixExecution` expose field operations per executed rule
- CLI `--diagnostics` flag emits field-level details in text and JSON reports
- Spring Boot Actuator `/actuator/datafixers` endpoint reports field operations per execution
- Static field-level coverage analysis available via `MigrationAnalyzer`

#### JMH Benchmark Suite (`aether-datafixers-benchmarks`)

- New module with reproducible JMH benchmarks for the core migration paths
- Shaded benchmark JAR built via `mvn package`; run via `./run-benchmarks.sh`
- Baseline results committed under `benchmark-results/`. They have been withdrawn: most of the measured fixes found no field to change

#### Stress & Chaos Tests (`aether-datafixers-functional-tests`)

- `HighConcurrencyMigrationStressIT` — 100+ concurrent migration threads
- `SustainedLoadMigrationStressIT` — minutes-long sustained throughput
- `MixedRegistryAccessStressIT` — concurrent registry read/write workloads
- `MemoryPressureStressIT` — GC pressure and memory-leak detection
- `RandomDelaysChaosIT` — random delays injected into fix execution
- `RandomFailuresChaosIT` — random failure injection in fix execution
- Reusable harness: `StressTestConfig`, `StressTestMetrics`, `ThreadOrchestrator`, `ChaosInjector`, `FailingDataFix`

#### Documentation

- Migration guide `docs/migration/v0.5-to-v1.0.md` covering breaking changes, automated migration patterns, and troubleshooting
- Operational documentation under `docs/operations/` (debugging guide, error scenarios, monitoring & alerting, recovery procedures)
- Expanded `Rules` Javadoc with comprehensive field-aware API documentation
- Field-level diagnostics documentation and examples

#### Project Hygiene

- `DCO` file added; PRs now sign off under the Developer Certificate of Origin
- `CONTRIBUTORS.md` added to recognize project contributors
- `AI_USAGE.md` added documenting AI usage guidelines
- Hardened devcontainer for Java / Python / Claude Code sandboxing
- Aether Style Guard integrated into PR and push CI workflows; opt-in `styleguard` profile wired up on every module
- Automated PR retargeting from `main` to `develop` via GitHub workflow
- Dependabot configured to target `develop` directly

### Changed

- Comprehensive Javadoc modernization across every module for 1.0.0 readiness
- Pervasive `@NotNull` / `@Nullable` annotations applied across the public API and internals
- `MigrationResult` now implements `equals` / `hashCode`
- `Finder.index()` validates non-negative indices at construction (throws `IllegalArgumentException`)
- `Typed.getAt` returns a `DataResult` error for a missing path instead of a success with `null`
- Stricter state validation in migration and fix handling
- CLI command descriptions refined; error classification improved
- `DataFixerRuntimeFactory` now logs schema registration via SLF4J
- `SchemaValidator` dynamically determines max schema version with stricter error handling
- `fixTypeEverywhere` simplified by directly returning `Optional` from `DataResult#result`

### Fixed

- 100+ targeted bug fixes across `aether-datafixers-api`, `-codec`, `-core`, `-cli`, `-testkit`, `-schema-tools`, and `-spring-boot-starter` (see merged bugfix batches in PRs #223–#274)
- `Type.equals` no longer treats objects with same `ref`/`describe` but different `codec` as equal
- `Finder.index()` rejects negative indices at construction
- Robustness of dynamic key extraction in `Rules` improved (null checks, streamlined `asString` handling)
- Javadoc typos in `TypeDiff`, `DataVersion`, optics, and format classes corrected
- `RandomFailuresChaosIT` updated to handle `FixException` instead of `ChaosException`
- `DataFixerEndpointTest` now uses a real `FixExecution` record instead of mocks

### Removed

- Deprecated `de.splatgames.aether.datafixers.codec.gson.GsonOps` wrapper class
- Deprecated `de.splatgames.aether.datafixers.codec.jackson.JacksonOps` wrapper class
- Deprecated `TestData.jackson()` factory method
- Unused `compose` method from reversed `Iso` implementation
- Unnecessary checked exceptions from `ConventionRules.Builder` and `DiagnosticOptions.Builder` constructors

### Documentation Index

- See [Documentation Changelog](https://github.com/aether-framework/aether-datafixers/blob/v1.0.0-rc.1/docs/appendix/changelog.md) for documentation-specific changes
- See [Migration Guide](https://github.com/aether-framework/aether-datafixers/blob/v1.0.0-rc.1/docs/migration/v0.5-to-v1.0.md) for the v0.5.x → 1.0.0 upgrade walkthrough

---

## [0.5.0] - 2026-01-16

### API Freeze

This release marks the **API freeze** for Aether Datafixers. The public API is now stable and no breaking changes are expected before v1.0.0.

### Added

#### SchemaValidator Fix Coverage Integration (`aether-datafixers-schema-tools`)

The `SchemaValidator.validateFixCoverage()` method now performs actual coverage analysis using `MigrationAnalyzer`:

- **Full MigrationAnalyzer integration** - Detects missing DataFixes for schema changes
- **Automatic version range detection** - Scans the entire schema registry to determine version bounds
- **Field-level coverage gaps** - Reports issues for added, removed, or modified fields without fixes
- **Detailed context** - Issues include type, field name, version range, and gap reason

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

- **Format conversion during migration** - Convert input data to specified format before migration
- **Seamless API integration** - Works with the existing fluent builder API
- **All formats supported** - Gson, Jackson JSON, YAML (both), TOML, and XML

**Usage:**
```java
// Convert Gson data to Jackson YAML format during migration
MigrationResult result = migrationService
    .migrate(gsonData)
    .from(100)
    .to(200)
    .withOps(JacksonYamlOps.INSTANCE)
    .execute();

// The data was converted to Jackson YAML before the fixes ran. The result has the
// format of the fixes, so it is Jackson YAML only if they use JacksonYamlOps.
Dynamic<?> migrated = result.getData().value();
```

#### Functional Tests Module (`aether-datafixers-functional-tests`)

New module with comprehensive end-to-end and integration tests:

- **Cross-format migration tests** - Verify migrations work identically across all DynamicOps implementations
- **Error recovery tests** - Test graceful handling of malformed data and fix failures
- **Field transformation E2E tests** - Validate rename, add, remove, and group operations

**Running:**
```bash
mvn verify -Pit
```

#### CLI Format Handlers for YAML, TOML, and XML (`aether-datafixers-cli`)

Extended the CLI with four new built-in format handlers:

**YAML Support:**
- `YamlSnakeYamlFormatHandler` - Format ID `yaml-snakeyaml`, uses SnakeYAML with native Java types
- `YamlJacksonFormatHandler` - Format ID `yaml-jackson`, uses Jackson YAML with JsonNode

**TOML Support:**
- `TomlJacksonFormatHandler` - Format ID `toml-jackson`, uses Jackson TOML with JsonNode

**XML Support:**
- `XmlJacksonFormatHandler` - Format ID `xml-jackson`, uses Jackson XML with JsonNode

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

- `YamlSnakeYamlFormatHandlerTest` - 21 tests for SnakeYAML handler
- `YamlJacksonFormatHandlerTest` - 20 tests for Jackson YAML handler
- `TomlJacksonFormatHandlerTest` - 19 tests for Jackson TOML handler
- `XmlJacksonFormatHandlerTest` - 20 tests for Jackson XML handler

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

- Updated [Format Handlers](https://github.com/aether-framework/aether-datafixers/blob/v0.5.0/docs/cli/format-handlers.md) with all new built-in handlers
- Updated [Test Data Builders](https://github.com/aether-framework/aether-datafixers/blob/v0.5.0/docs/testkit/test-data-builders.md) with new factory methods and deprecation notice
- Added version 0.5.0 section to [Documentation Changelog](https://github.com/aether-framework/aether-datafixers/blob/v0.5.0/docs/appendix/changelog.md)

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
- `SnakeYamlOps` - Uses native Java types (`Map`, `List`, primitives) via SnakeYAML 2.x
- `JacksonYamlOps` - Uses `JsonNode` via Jackson YAML dataformat module

**TOML Support:**
- `JacksonTomlOps` - Uses `JsonNode` via Jackson TOML dataformat module
- Note: TOML requires top-level tables and doesn't support null values

**XML Support:**
- `JacksonXmlOps` - Uses `JsonNode` via Jackson XML dataformat module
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
- `AetherDataFixersAutoConfiguration` - Main entry point coordinating all sub-configurations
- `DynamicOpsAutoConfiguration` - Auto-configures `GsonOps` and `JacksonOps` beans based on classpath
- `DataFixerAutoConfiguration` - Creates `AetherDataFixer` beans from `DataFixerBootstrap` definitions
- `MigrationServiceAutoConfiguration` - Configures the `MigrationService` with metrics integration
- `ActuatorAutoConfiguration` - Configures health indicators, info contributors, and custom endpoints
- Conditional activation via `aether.datafixers.enabled` property (default: `true`)
- Version resolution from properties, bootstrap `CURRENT_VERSION` constant, or global default

**Configuration Properties (`spring.config`):**
- `AetherDataFixersProperties` - Root configuration with `aether.datafixers.*` prefix
- `DataFixerDomainProperties` - Per-domain configuration (version, primary, description)
- `DynamicOpsFormat` - Enum for selecting default serialization format:
  - `GSON` - JSON via Google Gson
  - `JACKSON` - JSON via Jackson Databind
  - `JACKSON_YAML` - YAML via Jackson dataformat
  - `SNAKEYAML` - YAML via SnakeYAML (native Java types)
  - `JACKSON_TOML` - TOML via Jackson dataformat
  - `JACKSON_XML` - XML via Jackson dataformat
- `ActuatorProperties` - Control schema/fix detail exposure in actuator responses
- `MetricsProperties` - Configure timing, counting, and domain tag name

**Migration Service (`spring.service`):**
- `MigrationService` - High-level interface with fluent builder API
- `MigrationService.MigrationRequestBuilder` - Builder for configuring migrations
- `DefaultMigrationService` - Thread-safe implementation with metrics integration
- `MigrationResult` - Immutable result object with success/failure, data, versions, duration, error
- Fluent API: `.migrate(data).from(version).to(version).execute()`
- Domain selection: `.usingDomain("game")` for multi-domain setups
- Latest version resolution: `.toLatest()` resolves at execution time
- Async execution: `.executeAsync()` returns `CompletableFuture<MigrationResult>`
- Custom DynamicOps: `.withOps(ops)` for custom serialization

**Multi-Domain Support (`spring.autoconfigure`):**
- `DataFixerRegistry` - Thread-safe registry for managing multiple DataFixer instances
- Support for `@Qualifier` annotated bootstrap beans
- `createQualifiedFixer()` factory method for domain-specific DataFixer creation
- Domain availability checking via `hasDomain()` and `getAvailableDomains()`
- Default domain ("default") for single-bootstrap setups

**Actuator Integration (`spring.actuator`):**
- `DataFixerHealthIndicator` - Reports UP/DOWN/UNKNOWN based on DataFixer operational status
- `DataFixerInfoContributor` - Adds `aether-datafixers` section to `/actuator/info`
- `DataFixerEndpoint` - Custom endpoint at `/actuator/datafixers` with domain details
- Per-domain health status and version information
- Domain-specific endpoint: `/actuator/datafixers/{domain}`
- Fail-fast on first domain error with detailed error message

**Micrometer Metrics (`spring.metrics`):**
- `MigrationMetrics` - Records migration metrics using Micrometer
- `aether.datafixers.migrations.success` - Counter for successful migrations (tagged by domain)
- `aether.datafixers.migrations.failure` - Counter for failed migrations (tagged by domain, error_type)
- `aether.datafixers.migrations.duration` - Timer for migration execution time
- `aether.datafixers.migrations.version.span` - Distribution summary of version spans
- Automatic metric recording in `DefaultMigrationService`
- Thread-safe meter caching per domain

### Documentation

#### Codec Formats Documentation
- Added new `docs/codec/` section with comprehensive format documentation
- [Codec Overview](https://github.com/aether-framework/aether-datafixers/blob/v0.4.0/docs/codec/index.md) - Format comparison, package structure, dependency guide
- [JSON Support](https://github.com/aether-framework/aether-datafixers/blob/v0.4.0/docs/codec/json.md) - GsonOps and JacksonJsonOps usage, examples, comparison
- [YAML Support](https://github.com/aether-framework/aether-datafixers/blob/v0.4.0/docs/codec/yaml.md) - SnakeYamlOps and JacksonYamlOps usage, examples, comparison
- [TOML Support](https://github.com/aether-framework/aether-datafixers/blob/v0.4.0/docs/codec/toml.md) - JacksonTomlOps usage, configuration file examples
- [XML Support](https://github.com/aether-framework/aether-datafixers/blob/v0.4.0/docs/codec/xml.md) - JacksonXmlOps usage, XML-to-JsonNode mapping
- Updated [Dynamic System](https://github.com/aether-framework/aether-datafixers/blob/v0.4.0/docs/concepts/dynamic-system.md) with all DynamicOps implementations table
- Updated [Codec System](https://github.com/aether-framework/aether-datafixers/blob/v0.4.0/docs/concepts/codec-system.md) with links to format-specific docs
- Updated [How-To Index](https://github.com/aether-framework/aether-datafixers/blob/v0.4.0/docs/how-to/index.md) with Format Integration section
- Updated [Custom DynamicOps Tutorial](https://github.com/aether-framework/aether-datafixers/blob/v0.4.0/docs/tutorials/custom-dynamicops.md) with built-in implementations reference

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
- `SchemaDiffer` - Fluent API for comparing two schemas
- `SchemaDiff` - Immutable result with added/removed/common types
- `TypeDiff` - Field-level changes for types present in both schemas
- `FieldDiff` - Individual field change (ADDED, REMOVED, MODIFIED, UNCHANGED)
- `DiffKind` - Enumeration of change types
- Optional field-level diffing via `includeFieldLevel(true)`
- Type filtering via `ignoreTypes(...)`

**Migration Analysis (`schematools.analysis`):**
- `MigrationAnalyzer` - Fluent API for analyzing migration paths
- `MigrationPath` - Complete migration sequence with all steps
- `MigrationStep` - Single version transition with optional DataFix and SchemaDiff
- `FixCoverage` - Analysis result showing fix coverage for schema changes
- `CoverageGap` - Represents a schema change without corresponding DataFix
- Coverage gap reasons: TYPE_ADDED, TYPE_REMOVED, TYPE_MODIFIED, FIELD_ADDED, FIELD_REMOVED, FIELD_TYPE_CHANGED
- Orphan fix detection (fixes without schema changes)

**Schema Validation (`schematools.validation`):**
- `SchemaValidator` - Fluent API for validating schemas
- `ValidationResult` - Immutable collection of validation issues
- `ValidationIssue` - Single issue with severity, code, message, location, context
- `IssueSeverity` - ERROR, WARNING, INFO levels
- `StructureValidator` - Validates schema structure (cycles, version ordering, parent chains)
- `ConventionChecker` - Validates naming conventions for types, fields, classes
- `ConventionRules` - Configurable naming rules (STRICT, RELAXED, NONE, or custom)
- Schema class prefix/suffix validation (e.g., "Schema" prefix for Schema100, Schema200)
- Fix class prefix/suffix validation (e.g., "Fix" suffix for PlayerNameFix)
- Predefined patterns for snake_case, camelCase
- Custom validators via `customTypeValidator()` and `customFieldValidator()`

**Type Introspection (`schematools.introspection`):**
- `TypeIntrospector` - Utility for analyzing type structures
- `TypeStructure` - Normalized, comparable representation of a Type
- `FieldInfo` - Field metadata (name, path, optionality, type)
- `TypeKind` - Classification (PRIMITIVE, LIST, OPTIONAL, PRODUCT, SUM, FIELD, etc.)
- Recursive field extraction with hierarchical paths
- Structural equality comparison

#### CLI Module (`aether-datafixers-cli`)

New command-line interface for data migration without writing Java code.

**Commands:**
- `migrate` - Migrate data files from one schema version to another
- `validate` - Check if files need migration without modifying them
- `info` - Display version info, available formats, and bootstrap details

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
- `FormatHandler<T>` - SPI for pluggable serialization formats
- `FormatRegistry` - ServiceLoader-based handler discovery
- `json-gson` - JSON format using Google Gson (default)
- `json-jackson` - JSON format using Jackson Databind

**Utilities:**
- `BootstrapLoader` - Reflective loading of DataFixerBootstrap implementations
- `VersionExtractor` - Extract version from nested JSON paths (dot notation)
- `ReportFormatter` - Text and JSON migration report formatting
- `TextReportFormatter` - Human-readable single-line reports
- `JsonReportFormatter` - Machine-readable JSON reports

**Exceptions:**
- `BootstrapLoadException` - Bootstrap class loading failures
- `FormatParseException` - Input parsing failures

### Documentation

- Added comprehensive Schema Tools documentation (diffing, analysis, validation, introspection)
- Added CLI module documentation (commands, format handlers, examples)
- Updated glossary with Schema Tools terminology
- Updated installation guide with new modules

---

## [0.2.0] - 2026-01-07

### Added

#### Testkit Module (`aether-datafixers-testkit`)
- **TestData** - Fluent builders for creating test data (`TestData.gson().object()...`)
- **AetherAssertions** - Custom AssertJ assertions for `Dynamic`, `DataResult`, `Typed`
- **DataFixTester** - Test harness for isolated DataFix testing with fluent API
- **MigrationTester** - Test harness for full migration chain testing
- **SchemaTester** - Test harness for schema validation
- **QuickFix** - Factory methods for common fix patterns (rename, add, remove, transform)
- **MockSchemas** - Mock schema utilities for testing
- **RecordingContext** - Context that records warnings for test verification

#### Migration Diagnostics
- **DiagnosticContext** - Opt-in diagnostic context for capturing migration reports
- **DiagnosticOptions** - Configurable options (snapshots, rule details, pretty print)
- **MigrationReport** - Structured report with timing, applied fixes, and touched types
- **FixExecution** - Per-fix execution details with before/after snapshots
- **RuleApplication** - Per-rule application details

#### Extended Rewrite Rules
- `Rules.renameFields(ops, map)` - Batch rename multiple fields
- `Rules.removeFields(ops, fields...)` - Batch remove multiple fields
- `Rules.groupFields(ops, target, fields...)` - Group flat fields into nested object
- `Rules.flattenField(ops, field)` - Flatten nested object to root level
- `Rules.moveField(ops, source, target)` - Move field between paths
- `Rules.copyField(ops, source, target)` - Copy field to new location
- `Rules.transformFieldAt(ops, path, fn)` - Transform at nested path
- `Rules.renameFieldAt(ops, path, newName)` - Rename at nested path
- `Rules.removeFieldAt(ops, path)` - Remove at nested path
- `Rules.addFieldAt(ops, path, value)` - Add at nested path
- `Rules.ifFieldExists(ops, field, rule)` - Conditional on field existence
- `Rules.ifFieldMissing(ops, field, rule)` - Conditional on field absence
- `Rules.ifFieldEquals(ops, field, value, rule)` - Conditional on field value

#### High-Performance APIs
- **BatchTransform** - Builder for batching multiple field operations
- `Rules.batch(ops, builder)` - Apply multiple operations in single encode/decode cycle
- `Rules.conditionalTransform(ops, predicate, transform)` - Single-pass conditional transform
- `Rules.ifFieldExists(ops, field, transform)` - Single-pass version (Function overload)
- `Rules.ifFieldMissing(ops, field, transform)` - Single-pass version (Function overload)
- `Rules.ifFieldEquals(ops, field, value, transform)` - Single-pass version (Function overload)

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
