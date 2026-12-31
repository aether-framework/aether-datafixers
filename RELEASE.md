# 🚀 **Aether Datafixers v1.0.0-rc.3 - Third Release Candidate**

The third **release candidate** for the upcoming 1.0.0 GA. It changes how codecs and the command-line tool handle data from sources you do not control: codecs read nested lists and maps to a fixed depth, decoding SnakeYAML data follows the limits of the format adapters, and the command-line tool writes control characters as their codes and reads only regular files. The public API is unchanged.

> [!IMPORTANT]
> This is a **release candidate** intended for evaluation and integration testing. The public API is considered stable, but until 1.0.0 GA we reserve the right to apply corrective changes in response to RC feedback.

All users of 1.0.0-rc.2 and earlier versions should upgrade to 1.0.0-rc.3, in particular applications that decode data or run the command-line tool on files from sources they do not control.

---

## 🎯 Highlights since v1.0.0-rc.2

- ✅ **Bounded Codec Depth** - `Codecs.list`, `fieldOf` and `optionalFieldOf` read lists and maps nested up to 128 levels, in any format; deeper data is an error result
- ✅ **SnakeYAML Limits for Codecs** - Decoding SnakeYAML data with codecs and types follows the limits of a conversion into Gson or Jackson
- ✅ **Keys of Maps and Sets** - The `yaml-snakeyaml` format and `SnakeYamlOps` limit the keys and set elements that Java cannot keep apart quickly
- ✅ **Safe Terminal Output** - The command-line tool and the warnings of rules write control characters as their codes
- ✅ **Regular Files Only** - `migrate` and `validate` read only regular files, and stop reading one byte after the size limit

---

## 📦 Installation

> [!TIP]
> All Aether artifacts are published to **Maven Central** — no extra repository required.

> [!WARNING]
> Release candidates are pre-release artifacts. Pin the exact version; do **not** rely on version ranges in production code paths.

### Maven

```xml
<dependency>
  <groupId>de.splatgames.aether.datafixers</groupId>
  <artifactId>aether-datafixers-core</artifactId>
  <version>1.0.0-rc.3</version>
</dependency>
```

**Using the BOM**

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>de.splatgames.aether.datafixers</groupId>
      <artifactId>aether-datafixers-bom</artifactId>
      <version>1.0.0-rc.3</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependencies>
  <!-- No version needed -->
  <dependency>
    <groupId>de.splatgames.aether.datafixers</groupId>
    <artifactId>aether-datafixers-core</artifactId>
  </dependency>
</dependencies>
```

### Gradle (Groovy)

```groovy
dependencies {
  implementation 'de.splatgames.aether.datafixers:aether-datafixers-core:1.0.0-rc.3'
  // Or with BOM:
  implementation platform('de.splatgames.aether.datafixers:aether-datafixers-bom:1.0.0-rc.3')
  implementation 'de.splatgames.aether.datafixers:aether-datafixers-core'
}
```

### Gradle (Kotlin)

```kotlin
dependencies {
  implementation("de.splatgames.aether.datafixers:aether-datafixers-core:1.0.0-rc.3")
  // Or with BOM:
  implementation(platform("de.splatgames.aether.datafixers:aether-datafixers-bom:1.0.0-rc.3"))
  implementation("de.splatgames.aether.datafixers:aether-datafixers-core")
}
```

---

## 🆕 What's New

### 🧱 Bounded Codec Depth

`Codecs.list`, `fieldOf` and `optionalFieldOf` read lists and maps nested up to 128 levels inside each other, in any format. A deeper read returns an error result that names the limit. For the common codecs of the library, the default stack of a thread holds this depth. On a thread with a smaller stack, or with codecs that wrap each level in many more codecs, the stack can end before it; then the read returns an error result where the library can catch the overflow, as a last resort, and otherwise the `StackOverflowError` reaches the caller (see `SECURITY.md`).

Such a refusal is final until the outermost read ends, so the data never decodes to another value:

- every later read of a list, or of a field that is present, inside the same read returns it
- `Codecs.either`, `Codec.either`, `Codec.orElse` and the types of `DSL.or` return it instead of trying another way
- `Codecs.optional` returns the error of its codec instead of an empty value
- the recursive types of `DSL` keep their refusals the same way

The next read on the thread starts without this state, also after a read that ended with a `StackOverflowError`.

### 📄 SnakeYAML Limits for Codecs

Decoding SnakeYAML data with codecs and types, wrapped by `SnakeYamlOps.wrap` or not, bounds the values it reads with the limits of a conversion into Gson or Jackson (`SnakeYamlOps.MAX_REPEATED_VALUES`, `MAX_REPEAT_FACTOR` and `MAX_DEPTH`). Beyond them, `Codecs.list`, `fieldOf`, `optionalFieldOf`, record codecs and the codecs of types return an error result, with the message of the conversion, before they build anything. Data within the limits decodes as before.

Map keys that are lists, maps or sets share `SnakeYamlOps.MAX_KEY_TEXT` for all keys of one call of `SnakeYamlOps`, such as `getMapEntries` or `createMap`, also on data that did not pass through `SnakeYamlOps.wrap`.

### 🔑 Keys of Maps and Sets

The `yaml-snakeyaml` format of the command-line tool limits the keys of one map, and the elements of one set, that Java cannot keep apart quickly. A file beyond the limit is refused before the map or set is built; the message names its line and column, but no content of the file. `SnakeYamlOps.wrap`, `unwrap` and the copies of `SnakeYamlOps` apply the same limit to the elements of one set and refuse a set beyond it with an `IllegalArgumentException`.

### 🖥️ Safe Terminal Output

The command-line tool writes control characters as their codes, such as `\u001B` for an escape character, in the text it prints that can come from files: the names of files, and the messages of parsers and of errors, in the lines of `validate`, the errors, `--verbose` lines, stack traces, the text report of `migrate`, and the messages about files. It does the same in the errors in the arguments that picocli prints and for option values in the error messages about them. Other values that the operator types are printed as given. This covers the C0 and C1 control characters, DEL, U+2028, U+2029, and the characters that change the direction of text.

The warning of a rule that replaces an existing value writes the name of the field the same way, also for the names that `Rules.flattenField` writes, and names a very long field by its start and its length.

### 📂 Regular Files Only

`migrate` and `validate` read only regular files, also through a link. A device, a named pipe, or a link to one of them is reported as `Not a file` before anything is read, and the files after it are processed. The read of a file stops one byte after the size limit, so a file that grows while it is read is refused as well.

The options of the command-line tool also say how much larger indented output of deeply nested data can be, and that `--no-pretty` writes it compact.

---

## 💥 Behaviour Changes from v1.0.0-rc.2

No public API was added, removed or changed. Some results change without a compiler error:

- A codec read of lists and maps nested deeper than 128 levels returns an error result instead of a value.
- After such a refusal, `Codecs.either`, `Codec.either`, `Codec.orElse` and `DSL.or` no longer try their other way, and `Codecs.optional` returns the error instead of an empty value.
- Codecs on SnakeYAML data beyond the limits of `SnakeYamlOps` return an error result instead of a value.
- `SnakeYamlOps.MAX_KEY_TEXT` counts all keys of one call together instead of each key on its own.
- `SnakeYamlOps.wrap`, `unwrap` and its copies throw an `IllegalArgumentException` for a set beyond the new limit, and `yaml-snakeyaml` refuses such a map or set.
- The messages of the command-line tool show control characters as codes such as `\u001B`. Rule warnings show them the same way.
- `migrate` and `validate` refuse inputs that are not regular files, such as a named pipe or a device, with `Not a file`.

---

## 📝 Changelog

**New in 1.0.0-rc.3**

- `Codecs.list`, `fieldOf` and `optionalFieldOf` read lists and maps nested up to 128 levels; a refusal is final for the rest of the read and is never replaced by another way or an empty value
- Codecs and types on SnakeYAML data follow the limits of a conversion into Gson or Jackson
- `SnakeYamlOps.MAX_KEY_TEXT` applies to all keys of one call together
- `yaml-snakeyaml` and `SnakeYamlOps` limit the keys and set elements that Java cannot keep apart quickly
- The command-line tool writes control characters as their codes in the text it prints from files and parsers, and in the errors about arguments and options
- Rule warnings write control characters in field names as their codes and shorten very long names
- `migrate` and `validate` read only regular files and stop one byte after the size limit
- The help of `--pretty` says how much larger indented output of nested data can be
- `SECURITY.md` describes the security model: untrusted inputs, protected entry points, their limits, and how reports are judged

See [CHANGELOG.md](https://github.com/aether-framework/aether-datafixers/blob/v1.0.0-rc.3/CHANGELOG.md) for the full list of changes.

**Full Changelog:** [v1.0.0-rc.2...v1.0.0-rc.3](https://github.com/aether-framework/aether-datafixers/compare/v1.0.0-rc.2...v1.0.0-rc.3)

---

## 🔄 Migration from v1.0.0-rc.2

### Breaking Changes

None in the API. See [Behaviour Changes from v1.0.0-rc.2](#-behaviour-changes-from-v100-rc2) for results that change without a compiler error.

### Recommended Steps

1. Update Maven / Gradle coordinates to `1.0.0-rc.3`
2. If you rely on `Codecs.either`, `Codec.orElse` or `DSL.or` to try another way for deeply nested data, handle the error result instead
3. Pass the command-line tool regular files instead of named pipes or devices
4. Adapt scripts that read the output of the command-line tool if file names or values can contain control characters
5. If your own data nests lists and maps deeper than 128 levels, please tell us in the RC feedback

Coming from 1.0.0-rc.1? Read the [1.0.0-rc.2 section of the CHANGELOG](https://github.com/aether-framework/aether-datafixers/blob/v1.0.0-rc.3/CHANGELOG.md#100-rc2---2026-12-29) first: it lists breaking changes in the Spring Boot starter, the command-line tool and the BOM.

---

## 🧪 RC Feedback

Please file RC feedback as GitHub issues against the [aether-datafixers repository](https://github.com/aether-framework/aether-datafixers/issues). Any blocker reported during the RC window will be considered for inclusion in the 1.0.0 GA.

---

## 🗺️ Roadmap

### v1.0.0 (GA)

- Promote the last release candidate to `1.0.0` after the RC feedback window
- Final documentation polish and tutorial coverage
- Semantic-versioning guarantees activated for the 1.0.x line

### Post-1.0.0

- Extended cookbook and video tutorials
- Additional codec integrations driven by community demand

---

## 📜 License

**MIT** - see `LICENSE`.
