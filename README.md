<div align="center">

<img src="docs/images/logo.svg" width="96" alt="Aether Datafixers">

<h1>Aether Datafixers</h1>

<p><strong>New format. Old data comes along.<br>
A Java library that brings data written by an older release into the current format.</strong></p>

<p>
  <a href="https://central.sonatype.com/artifact/de.splatgames.aether.datafixers/aether-datafixers-core"><img src="https://img.shields.io/maven-central/v/de.splatgames.aether.datafixers/aether-datafixers-core?label=Maven%20Central&color=A45F00" alt="Maven Central"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="License: MIT"></a>
  <a href="https://openjdk.org/projects/jdk/17/"><img src="https://img.shields.io/badge/Java-17%2B-orange" alt="Java 17+"></a>
  <a href="https://github.com/aether-framework/aether-datafixers/actions/workflows/ci-push.yml"><img src="https://github.com/aether-framework/aether-datafixers/actions/workflows/ci-push.yml/badge.svg" alt="Build"></a>
  <a href="https://docs.splatgames.de/user/aether/datafixers"><img src="https://img.shields.io/badge/docs-docs.splatgames.de-A45F00" alt="Documentation"></a>
</p>

<p>
  <a href="#install">Quick start</a> ·
  <a href="https://docs.splatgames.de/user/aether/datafixers">Documentation</a> ·
  <a href="https://docs.splatgames.de/java/aether/datafixers">JavaDoc</a> ·
  <a href="https://github.com/aether-framework/aether-datafixers/releases">Releases</a>
</p>

</div>

Aether Datafixers is a Java library that brings data written by an older release of your application into the current
format. You write one small fix for each change of the format. The library runs the fixes that a file still needs.

An old release of a text editor saved these settings:

```json
{"colorScheme":"dark","fontSize":14}
```

The current release calls the field `theme`. One fix renames it, keeps its value, and leaves the rest as it was:

```json
{"fontSize":14,"theme":"dark"}
```

The data can be JSON, YAML, TOML, or XML, in a file or in a database column. The library changes data in memory. Your
application reads the data, knows its version, and saves the result.
[When to use Datafixers](https://docs.splatgames.de/user/aether/datafixers/when-to-use-datafixers.html) names the limits
and the cases where something simpler is enough.

## Install

You need Java 17 or later. For JSON with Gson, add three dependencies:

```xml
<dependencies>
    <dependency>
        <groupId>de.splatgames.aether.datafixers</groupId>
        <artifactId>aether-datafixers-core</artifactId>
        <version>1.0.0-rc.1</version>
    </dependency>
    <dependency>
        <groupId>de.splatgames.aether.datafixers</groupId>
        <artifactId>aether-datafixers-codec</artifactId>
        <version>1.0.0-rc.1</version>
    </dependency>
    <dependency>
        <groupId>com.google.code.gson</groupId>
        <artifactId>gson</artifactId>
        <version>2.13.2</version>
    </dependency>
</dependencies>
```

With Gradle:

```kotlin
dependencies {
    implementation("de.splatgames.aether.datafixers:aether-datafixers-core:1.0.0-rc.1")
    implementation("de.splatgames.aether.datafixers:aether-datafixers-codec:1.0.0-rc.1")
    implementation("com.google.code.gson:gson:2.13.2")
}
```

For another format, replace Gson with
[the library that reads your files](https://docs.splatgames.de/user/aether/datafixers/install.html#format-library).

## Migrate a first record

Save this class as `LoadOldSettings.java` and run it. It holds the fix, its registration, and the call that migrates the
data from version 1 to version 2:

```java
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;

public final class LoadOldSettings {

    static final TypeReference SETTINGS = new TypeReference("settings");

    static final class RenameThemeField implements DataFix<JsonElement> {
        @Override public String name() { return "rename-theme-field"; }

        @Override
        public DataVersion fromVersion() {
            return new DataVersion(1);
        }

        @Override
        public DataVersion toVersion() {
            return new DataVersion(2);
        }

        @Override
        public Dynamic<JsonElement> apply(TypeReference type,
                Dynamic<JsonElement> settings, DataFixerContext context) {
            Dynamic<JsonElement> theme = settings.get("colorScheme");
            return theme == null ? settings
                    : settings.remove("colorScheme").set("theme", theme);
        }
    }

    static final class SettingsMigrations implements DataFixerBootstrap {
        @Override public void registerSchemas(SchemaRegistry schemas) { }
        @Override public void registerFixes(FixRegistrar fixes) {
            fixes.register(SETTINGS, new RenameThemeField());
        }
    }

    public static void main(String[] args) {
        JsonElement old = JsonParser.parseString(
                "{\"colorScheme\":\"dark\",\"fontSize\":14}");
        TaggedDynamic settings = new TaggedDynamic(
                SETTINGS, new Dynamic<>(GsonOps.INSTANCE, old));

        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(new DataVersion(2), new SettingsMigrations());
        TaggedDynamic current = fixer.update(
                settings, new DataVersion(1), new DataVersion(2));

        System.out.println(current.value().value());
    }
}
```

It prints the settings in the new form:

```text
{"fontSize":14,"theme":"dark"}
```

Lines that start with `SLF4J(W)` can appear first. They mean that the project has no logging library, and the migration
works without one.

[Load your first old settings file](https://docs.splatgames.de/user/aether/datafixers/load-your-first-old-file.html)
explains each part of the class. For common changes you do not write the steps by hand: ready-made rules
[rename](https://docs.splatgames.de/user/aether/datafixers/rename-a-field.html),
[move](https://docs.splatgames.de/user/aether/datafixers/move-a-field.html), or
[convert](https://docs.splatgames.de/user/aether/datafixers/change-the-type-of-a-value.html) fields.

## Documentation

The documentation is at
[docs.splatgames.de/user/aether/datafixers](https://docs.splatgames.de/user/aether/datafixers/home.html).

| You want to | Start here |
| --- | --- |
| Learn it step by step | [Tutorial](https://docs.splatgames.de/user/aether/datafixers/tutorial-rename-a-setting.html) |
| Change stored fields | [Change your data](https://docs.splatgames.de/user/aether/datafixers/migrations.html) |
| Load, save, and release | [Run it in your application](https://docs.splatgames.de/user/aether/datafixers/operate.html) |
| Prove that old files still load | [Test and check](https://docs.splatgames.de/user/aether/datafixers/test.html) |
| Read data into Java records | [Types, codecs, and optics](https://docs.splatgames.de/user/aether/datafixers/types.html) |
| Look up a rule, an option, or a message | [Reference](https://docs.splatgames.de/user/aether/datafixers/reference.html) |
| Move from version 0.5 | [Upgrade guide](https://docs.splatgames.de/user/aether/datafixers/upgrade-from-0-5.html) |

## Modules

Most applications need `core`, `codec`, and the library of their data format. All modules have the group
`de.splatgames.aether.datafixers` and the same version.

| Module | For |
| --- | --- |
| `aether-datafixers-core` | Writing and running fixes |
| `aether-datafixers-codec` | [Adapters for JSON, YAML, TOML, and XML](https://docs.splatgames.de/user/aether/datafixers/choose-a-data-format.html) |
| `aether-datafixers-testkit` | [Tests of your fixes](https://docs.splatgames.de/user/aether/datafixers/test-a-single-fix.html) |
| `aether-datafixers-schema-tools` | [Finding format changes without a fix](https://docs.splatgames.de/user/aether/datafixers/find-changes-without-a-fix.html) |
| `aether-datafixers-cli` | [Migrating files from the command line](https://docs.splatgames.de/user/aether/datafixers/set-up-the-command-line-tool.html) |
| `aether-datafixers-spring-boot-starter` | [Spring Boot 3 applications](https://docs.splatgames.de/user/aether/datafixers/set-up-spring-boot.html) |
| `aether-datafixers-bom` | [One version for all modules](https://docs.splatgames.de/user/aether/datafixers/install.html#set-the-version-once) |
| `aether-datafixers-api` | The types you program against; `core` brings it along |

## Get help and contribute

Ask questions in the [discussions](https://github.com/aether-framework/aether-datafixers/discussions), and report bugs as
[issues](https://github.com/aether-framework/aether-datafixers/issues). Report a security problem in private, as the
[security policy](SECURITY.md) describes.

To build the project, you need a JDK of version 17 or later and Maven 3.9.5 or later:

```shell
mvn clean verify
```

Read the [contributing guide](CONTRIBUTING.md) before you open a pull request. It also covers the sign-off of commits and
the [rules for AI-assisted changes](AI_USAGE.md). The [code of conduct](CODE_OF_CONDUCT.md) applies to everyone who takes
part.

## License

[MIT License](LICENSE). Copyright (c) 2025-2026 [Splatgames.de Software](https://software.splatgames.de) and contributors.
