/*
 * Copyright (c) 2025 Splatgames.de Software and Contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package de.splatgames.aether.datafixers.schematools;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import de.splatgames.aether.datafixers.schematools.analysis.FixCoverage;
import de.splatgames.aether.datafixers.schematools.analysis.MigrationAnalyzer;
import de.splatgames.aether.datafixers.schematools.diff.SchemaDiffer;
import de.splatgames.aether.datafixers.schematools.introspection.FieldInfo;
import de.splatgames.aether.datafixers.schematools.introspection.TypeIntrospector;
import de.splatgames.aether.datafixers.schematools.introspection.TypeStructure;
import de.splatgames.aether.datafixers.schematools.validation.ConventionChecker;
import de.splatgames.aether.datafixers.schematools.validation.IssueSeverity;
import de.splatgames.aether.datafixers.schematools.validation.SchemaValidator;
import de.splatgames.aether.datafixers.schematools.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests that the schema tools see the fields of types registered with
 * {@code Schema.registerType(TypeReference, TypeTemplate)}.
 */
@DisplayName("Fields declared in a schema")
class DeclaredFieldsTest {

    private static final TypeReference PLAYER = new TypeReference("player");

    private static Schema schema(final int version, final TypeTemplate template) {
        return new Schema(version, null) {
            @NotNull
            @Override
            protected TypeRegistry createTypeRegistry() {
                return new SimpleTypeRegistry();
            }

            @Override
            protected void registerTypes() {
                registerType(PLAYER, template);
            }
        };
    }

    private static List<String> diff(final TypeTemplate before, final TypeTemplate after) {
        return SchemaDiffer.compare(schema(1, before), schema(2, after)).includeFieldLevel(true).diff()
                .typeDiff(PLAYER).orElseThrow()
                .fieldDiffs().stream().map(Object::toString).toList();
    }

    private static DataFixerBootstrap withoutFixes(final TypeTemplate before, final TypeTemplate after) {
        return new DataFixerBootstrap() {
            @Override
            public void registerSchemas(@NotNull final SchemaRegistry schemas) {
                schemas.register(schema(1, before));
                schemas.register(schema(2, after));
            }

            @Override
            public void registerFixes(@NotNull final FixRegistrar fixes) {
                // The fix is missing on purpose
            }
        };
    }

    private static FixCoverage coverage(final TypeTemplate before, final TypeTemplate after) {
        return MigrationAnalyzer.forBootstrap(withoutFixes(before, after)).from(1).to(2).analyzeCoverage();
    }

    @Nested
    @DisplayName("Registered types")
    class RegisteredTypes {

        private final TypeTemplate before = DSL.and(DSL.field("name", DSL.string()), DSL.field("xp", DSL.intType()));
        private final TypeTemplate after = DSL.and(DSL.field("name", DSL.string()), DSL.field("level", DSL.intType()));

        @Test
        @DisplayName("their fields are extracted")
        void fieldsAreExtracted() {
            final Type<?> type = schema(1, this.before).require(PLAYER);

            assertThat(TypeIntrospector.extractFields(type)).extracting(Object::toString)
                    .containsExactly("name: string (path: name)", "xp: int (path: xp)");
            assertThat(TypeIntrospector.hasField(type, "xp")).isTrue();
        }

        @Test
        @DisplayName("a renamed field without a fix is a difference, a gap, and an issue")
        void renamedFieldIsReportedEverywhere() {
            assertThat(diff(this.before, this.after)).containsExactly("=name", "+level: int", "-xp: int");

            final FixCoverage coverage = coverage(this.before, this.after);
            assertThat(coverage.isFullyCovered()).isFalse();
            assertThat(coverage.gapsForType(PLAYER)).hasSize(1);
            assertThat(coverage.hasUncheckedTypes()).isFalse();

            assertThat(SchemaValidator.forBootstrap(withoutFixes(this.before, this.after)).validateAll().validate()
                    .byCode("COVERAGE_MISSING_FIX")).hasSize(1);
        }

        @Test
        @DisplayName("a single declared field is enough")
        void singleField() {
            assertThat(diff(DSL.field("xp", DSL.intType()), DSL.field("level", DSL.intType())))
                    .containsExactly("+level: int", "-xp: int");
            assertThat(coverage(DSL.field("xp", DSL.intType()), DSL.field("level", DSL.intType())).gaps()).hasSize(1);
        }

        @Test
        @DisplayName("the fields behind an alias are found")
        void aliasIsFollowed() {
            assertThat(diff(DSL.named("Player", DSL.field("xp", DSL.intType())),
                    DSL.named("Player", DSL.field("xp", DSL.string())))).containsExactly("~xp: int -> string");
            assertThat(diff(DSL.field("id", DSL.named("Id", DSL.intType())),
                    DSL.field("id", DSL.named("Id", DSL.string())))).containsExactly("~id: Id=int -> Id=string");
        }

        @Test
        @DisplayName("the structure has the reference of the schema and the content of the template")
        void structure() {
            final TypeStructure structure = TypeIntrospector.introspect(schema(1, this.before).require(PLAYER));

            assertThat(structure.reference()).isEqualTo(PLAYER);
            assertThat(structure.kind()).isEqualTo(TypeStructure.TypeKind.PRODUCT);
            assertThat(structure.children()).hasSize(2);
        }

        @ParameterizedTest
        @ValueSource(strings = {"topDown", "bottomUp", "everywhere"})
        @DisplayName("a traversal applies a rule once to a remainder type")
        void traversalAppliesRuleOnce(final String traversal) {
            final AtomicInteger calls = new AtomicInteger();
            final TypeRewriteRule counting = Rules.dynamicTransform("count", GsonOps.INSTANCE, dynamic -> {
                calls.incrementAndGet();
                return dynamic;
            });
            final TypeRewriteRule rule = switch (traversal) {
                case "topDown" -> Rules.topDown(GsonOps.INSTANCE, counting);
                case "bottomUp" -> Rules.bottomUp(GsonOps.INSTANCE, counting);
                default -> Rules.everywhere(GsonOps.INSTANCE, counting);
            };
            final Dynamic<JsonElement> data = new Dynamic<>(GsonOps.INSTANCE, new JsonObject());
            @SuppressWarnings("unchecked") final Type<Object> type =
                    (Type<Object>) schema(1, DSL.remainder()).require(PLAYER);

            rule.apply(new Typed<>(type, data));

            assertThat(calls).hasValue(1);
        }
    }

    @Nested
    @DisplayName("Optional fields")
    class OptionalFields {

        @Test
        @DisplayName("have a name, a type, a path, and are optional")
        void areExtracted() {
            final List<FieldInfo> fields = TypeIntrospector.extractFields(schema(1, DSL.optionalField("window",
                    DSL.optionalField("size", DSL.field("width", DSL.intType())))).require(PLAYER));

            assertThat(fields).extracting(FieldInfo::path).containsExactly("window", "window.size", "window.size.width");
            assertThat(fields).extracting(FieldInfo::isOptional).containsExactly(true, true, false);
            assertThat(fields.get(2).fieldType()).isSameAs(Type.INT);
        }

        @Test
        @DisplayName("a type change, a rename, an addition, and a removal are differences and gaps")
        void changesAreFound() {
            final TypeTemplate text = DSL.optionalField("fontSize", DSL.string());
            final TypeTemplate number = DSL.optionalField("fontSize", DSL.intType());
            final TypeTemplate renamed = DSL.optionalField("size", DSL.string());
            final TypeTemplate both = DSL.and(text, renamed);

            assertThat(diff(text, number)).containsExactly("~fontSize: string -> int");
            assertThat(diff(text, renamed)).containsExactly("+size: string", "-fontSize: string");
            assertThat(diff(text, both)).containsExactly("=fontSize", "+size: string");
            assertThat(diff(both, text)).containsExactly("=fontSize", "-size: string");
            assertThat(coverage(text, number).gaps()).hasSize(1);
            assertThat(coverage(text, renamed).gaps()).hasSize(1);
            assertThat(coverage(text, both).gaps()).hasSize(1);
            assertThat(coverage(both, text).gaps()).hasSize(1);
        }

        @Test
        @DisplayName("a switch between required and optional is one modified field")
        void requiredToOptionalIsModified() {
            final TypeTemplate required = DSL.field("fontSize", DSL.string());
            final TypeTemplate optional = DSL.optionalField("fontSize", DSL.string());

            assertThat(diff(required, optional)).containsExactly("~fontSize: string -> string (required -> optional)");
            assertThat(diff(optional, required)).containsExactly("~fontSize: string -> string (optional -> required)");
        }

        @Test
        @DisplayName("their names are checked")
        void namesAreChecked() {
            final Schema schema = schema(1, DSL.and(DSL.field("bad-a", DSL.string()),
                    DSL.optionalField("bad-b", DSL.string())));

            assertThat(SchemaValidator.forSchema(schema).validateConventions().validate()
                    .byCode(ConventionChecker.CONVENTION_FIELD_NAME))
                    .extracting(issue -> issue.context().get("fieldName")).containsExactly("bad-a", "bad-b");
        }

        @Test
        @DisplayName("a missing field is read as empty and left out on write")
        void readingAndWritingIsUnchanged() {
            final Type<Optional<String>> type = Type.optionalField("title", Type.STRING);

            assertThat(type.read(new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString("{}"))).result())
                    .contains(Optional.empty());
            assertThat(type.read(new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString("{\"title\":\"a\"}"))).result())
                    .contains(Optional.of("a"));
            assertThat(type.write(Optional.empty(), GsonOps.INSTANCE).result().orElseThrow().value())
                    .isEqualTo(JsonParser.parseString("{}"));
            assertThat(type.write(Optional.of("a"), GsonOps.INSTANCE).result().orElseThrow().value())
                    .isEqualTo(JsonParser.parseString("{\"title\":\"a\"}"));
            assertThat(type.describe()).isEqualTo("?title: string");
        }
    }

    @Nested
    @DisplayName("Fields with the same name")
    class SameName {

        @Test
        @DisplayName("a removed nested field is not mixed up with a field of the root")
        void removedNestedField() {
            assertThat(diff(
                    DSL.and(DSL.field("name", DSL.string()), DSL.field("pet", DSL.field("name", DSL.intType()))),
                    DSL.field("name", DSL.string())))
                    .containsExactly("=name", "-pet: name: int", "-pet.name: int");
        }

        @Test
        @DisplayName("a type change is reported for the nested path")
        void changedNestedField() {
            final var diffs = SchemaDiffer.compare(
                            schema(1, DSL.and(DSL.field("name", DSL.string()),
                                    DSL.field("pet", DSL.named("Pet", DSL.field("name", DSL.intType()))))),
                            schema(2, DSL.and(DSL.field("name", DSL.string()),
                                    DSL.field("pet", DSL.named("Pet", DSL.field("name", DSL.string()))))))
                    .includeFieldLevel(true).diff().typeDiff(PLAYER).orElseThrow();

            assertThat(diffs.modifiedFields()).extracting(field -> field.targetField().path())
                    .containsExactly("pet", "pet.name");
            assertThat(diffs.unchangedFields()).extracting(field -> field.targetField().path())
                    .containsExactly("name");
        }

        @Test
        @DisplayName("a dot in a name is not taken for a level")
        void nameWithDot() {
            assertThat(diff(DSL.field("a.b", DSL.string()), DSL.field("a", DSL.field("b", DSL.string()))))
                    .containsExactly("+a: b: string", "+a.b: string", "-a.b: string");
        }

        @Test
        @DisplayName("a change in one of several choices is found")
        void choices() {
            final TypeTemplate sword = DSL.field("value", DSL.intType());
            final TypeTemplate book = DSL.field("value", DSL.string());

            assertThat(diff(DSL.taggedChoice("kind", Map.of("sword", sword, "book", book)),
                    DSL.taggedChoice("kind", Map.of("sword", DSL.field("value", DSL.longType()), "book", book))))
                    .containsExactly("=value", "~value: int -> long");
        }
    }

    @Nested
    @DisplayName("Types that cannot be checked")
    class UncheckedTypes {

        @Test
        @DisplayName("a remainder type without a fix is reported as unchecked and not as covered")
        void remainderIsUnchecked() {
            final FixCoverage coverage = coverage(DSL.remainder(), DSL.remainder());

            assertThat(coverage.gaps()).isEmpty();
            assertThat(coverage.uncheckedTypes()).containsExactly(PLAYER);
            assertThat(coverage.isFullyCovered()).isFalse();
            assertThat(coverage.isCovered(PLAYER)).isFalse();
            assertThat(coverage).hasToString("FixCoverage[v1 -> v2, 0 gaps, 0 orphans, 0 uncovered types, 1 unchecked types]");
        }

        @Test
        @DisplayName("the validator mentions them without failing the result")
        void validatorReportsThem() {
            final ValidationResult result = SchemaValidator
                    .forBootstrap(withoutFixes(DSL.remainder(), DSL.remainder())).validateFixCoverage().validate();

            assertThat(result.isValid()).isTrue();
            assertThat(result.byCode("COVERAGE_NOT_CHECKED")).singleElement()
                    .satisfies(issue -> assertThat(issue.severity()).isEqualTo(IssueSeverity.INFO))
                    .satisfies(issue -> assertThat(issue.message()).contains("'player'"));
        }

        @Test
        @DisplayName("a type without fields that is the same in both schemas is checked")
        void samePrimitive() {
            assertThat(coverage(DSL.list(DSL.string()), DSL.list(DSL.string())).isFullyCovered()).isTrue();
            assertThat(coverage(DSL.list(DSL.string()), DSL.list(DSL.intType())).uncheckedTypes())
                    .containsExactly(PLAYER);
        }

        @Test
        @DisplayName("declared fields that did not change are checked")
        void unchangedFields() {
            final TypeTemplate template = DSL.and(DSL.field("name", DSL.string()), DSL.remainder());

            assertThat(coverage(template, template).isFullyCovered()).isTrue();
        }
    }

    @Test
    @DisplayName("a type that contains itself is entered once")
    void recursiveTypeEnds() {
        final Type<?>[] node = new Type<?>[1];
        final Type<Object> self = new Type<>() {
            @NotNull
            @Override
            public TypeReference reference() {
                return new TypeReference("node");
            }

            @NotNull
            @Override
            public Codec<Object> codec() {
                throw new UnsupportedOperationException();
            }

            @NotNull
            @Override
            public List<Type<?>> children() {
                return node[0].children();
            }
        };
        node[0] = Type.product(Type.field("value", Type.STRING),
                Type.product(Type.optionalField("left", self), Type.optionalField("right", self)));

        assertThat(TypeIntrospector.extractFields(node[0])).extracting(FieldInfo::path)
                .containsExactly("value", "left", "right");
        assertThat(TypeIntrospector.introspect(node[0]).children()).hasSize(2);
    }
}
