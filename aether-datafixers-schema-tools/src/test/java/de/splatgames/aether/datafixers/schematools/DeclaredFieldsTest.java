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
                    .containsExactly("=kind", "=[book].value", "~[sword].value: int -> long");
        }
    }

    @Nested
    @DisplayName("Tagged choices")
    class TaggedChoices {

        private final TypeTemplate number = DSL.field("hp", DSL.intType());
        private final TypeTemplate text = DSL.field("hp", DSL.string());
        private final TypeTemplate before = DSL.taggedChoice("kind", Map.of("cow", this.number, "zombie", this.number));

        private void assertGap(final TypeTemplate after, final String... changes) {
            assertThat(diff(this.before, after)).filteredOn(line -> !line.startsWith("=")).containsExactly(changes);
            assertThat(coverage(this.before, after).gaps()).hasSize(1);
        }

        @Test
        @DisplayName("a renamed, a removed, and an added tag are changes")
        void tags() {
            assertGap(DSL.taggedChoice("kind", Map.of("cow", this.number, "undead", this.number)),
                    "~kind: one of [cow, zombie] -> one of [cow, undead]", "+[undead].hp: int", "-[zombie].hp: int");
            assertGap(DSL.taggedChoice("kind", Map.of("cow", this.number)),
                    "~kind: one of [cow, zombie] -> one of [cow]", "-[zombie].hp: int");
            assertGap(DSL.taggedChoice("kind", Map.of("cow", this.number, "zombie", this.number, "bat", this.number)),
                    "~kind: one of [cow, zombie] -> one of [bat, cow, zombie]", "+[bat].hp: int");
        }

        @Test
        @DisplayName("a renamed tag is a change even if the choices have no fields")
        void tagsWithoutFields() {
            assertThat(diff(DSL.taggedChoice("kind", Map.of("cow", DSL.remainder())),
                    DSL.taggedChoice("kind", Map.of("cattle", DSL.remainder()))))
                    .containsExactly("~kind: one of [cow] -> one of [cattle]");
        }

        @Test
        @DisplayName("a renamed tag field is a change")
        void tagField() {
            assertGap(DSL.taggedChoice("type", Map.of("cow", this.number, "zombie", this.number)),
                    "+type: one of [cow, zombie]", "-kind: one of [cow, zombie]");
        }

        @Test
        @DisplayName("two choices that swap the types of their fields are two changes")
        void swappedTypes() {
            final TypeTemplate mixed = DSL.taggedChoice("kind", Map.of("cow", this.number, "zombie", this.text));
            final TypeTemplate swapped = DSL.taggedChoice("kind", Map.of("cow", this.text, "zombie", this.number));

            assertThat(diff(mixed, swapped)).containsExactly(
                    "=kind", "~[cow].hp: int -> string", "~[zombie].hp: string -> int");
            assertThat(coverage(mixed, swapped).gaps()).hasSize(1);
        }

        @Test
        @DisplayName("inside a field they have the path of the field, and the same choices are covered")
        void nested() {
            final TypeTemplate field = DSL.field("pet", this.before);

            assertThat(diff(field, field)).containsExactly("=pet", "=pet.kind", "=pet[cow].hp", "=pet[zombie].hp");
            assertThat(coverage(field, field).isFullyCovered()).isTrue();
            assertThat(TypeIntrospector.introspect(schema(1, field).require(PLAYER)).children().get(0).children())
                    .extracting(choice -> choice.fields().get(0).path())
                    .containsExactly("pet[cow].hp", "pet[zombie].hp");
        }

        @Test
        @DisplayName("a choice that says nothing about its content is unchecked")
        void opaqueChoice() {
            final TypeTemplate opaque = DSL.taggedChoice("kind", Map.of("cow", this.number, "bat", DSL.remainder()));
            final TypeTemplate open = DSL.taggedChoice("kind",
                    Map.of("cow", DSL.and(this.number, DSL.remainder())));

            assertThat(coverage(opaque, opaque).uncheckedTypes()).containsExactly(PLAYER);
            assertThat(coverage(DSL.field("pet", opaque), DSL.field("pet", opaque)).uncheckedTypes())
                    .containsExactly(PLAYER);
            assertThat(coverage(open, open).isFullyCovered()).isTrue();
        }

        @Test
        @DisplayName("a change that is in no field makes the type unchecked")
        void changeOutsideOfFields() {
            final FixCoverage coverage = coverage(DSL.taggedChoice("kind", Map.of("cow", DSL.intType())),
                    DSL.taggedChoice("kind", Map.of("cow", DSL.string())));

            assertThat(coverage.uncheckedTypes()).containsExactly(PLAYER);
            assertThat(coverage.isFullyCovered()).isFalse();
        }
    }

    @Nested
    @DisplayName("Order of nested fields")
    class OrderOfNestedFields {

        private final TypeTemplate x = DSL.field("x", DSL.intType());
        private final TypeTemplate y = DSL.optionalField("y", DSL.intType());
        private final TypeTemplate z = DSL.field("z", DSL.string());

        private void assertSame(final TypeTemplate first, final TypeTemplate second) {
            assertThat(diff(first, second)).isNotEmpty().allMatch(line -> line.startsWith("="));
            assertThat(coverage(first, second).isFullyCovered()).isTrue();
        }

        @Test
        @DisplayName("is no change inside a field, a list, an optional, and a tagged choice")
        void orderDoesNotMatter() {
            final TypeTemplate first = DSL.and(this.x, DSL.and(this.y, this.z));
            final TypeTemplate second = DSL.and(DSL.and(this.z, this.x), this.y);

            assertSame(first, second);
            assertSame(DSL.field("pos", first), DSL.field("pos", second));
            assertSame(DSL.field("all", DSL.list(first)), DSL.field("all", DSL.list(second)));
            assertSame(DSL.field("all", DSL.optional(DSL.list(DSL.named("Pos", first)))),
                    DSL.field("all", DSL.optional(DSL.list(second))));
            assertSame(DSL.field("a", DSL.taggedChoice("kind", Map.of("p", first))),
                    DSL.field("a", DSL.taggedChoice("kind", Map.of("p", second))));
            assertSame(DSL.field("a", DSL.or(DSL.string(), first)), DSL.field("a", DSL.or(DSL.string(), second)));
        }

        @Test
        @DisplayName("does not hide a change of the fields")
        void changesAreFound() {
            assertThat(diff(DSL.field("all", DSL.list(DSL.and(this.x, this.z))),
                    DSL.field("all", DSL.list(DSL.and(this.z, DSL.optionalField("x", DSL.intType()))))))
                    .filteredOn(line -> !line.startsWith("=")).hasSize(2)
                    .anyMatch(line -> line.startsWith("~all: "))
                    .contains("~all.x: int -> int (required -> optional)");
        }
    }

    @Nested
    @DisplayName("Recursive types")
    class RecursiveTypes {

        private static TypeTemplate tree(final String name, final TypeTemplate value, final String left) {
            return DSL.recursive(name, self -> DSL.and(value,
                    DSL.and(DSL.optionalField(left, self), DSL.optionalField("right", self))));
        }

        private final TypeTemplate number = DSL.field("value", DSL.intType());

        @Test
        @DisplayName("their fields are listed, also those that hold the type itself")
        void fields() {
            assertThat(TypeIntrospector.extractFields(schema(1, tree("node", this.number, "left")).require(PLAYER)))
                    .extracting(FieldInfo::path).containsExactly("value", "left", "right");
            assertThat(TypeIntrospector.extractFields(schema(1, DSL.recursive("n", self -> DSL.and(this.number,
                    DSL.field("kids", DSL.list(self))))).require(PLAYER)))
                    .extracting(FieldInfo::path).containsExactly("value", "kids");
            assertThat(TypeIntrospector.extractFields(schema(1, DSL.recursive("n", self ->
                    DSL.optionalField("next", self))).require(PLAYER)))
                    .extracting(FieldInfo::path).containsExactly("next");
        }

        @Test
        @DisplayName("a renamed field that holds the type itself is a change")
        void renamedField() {
            assertThat(diff(tree("node", this.number, "left"), tree("node", this.number, "first")))
                    .contains("+first: node", "-left: node", "=value");
            assertThat(coverage(tree("node", this.number, "left"), tree("node", this.number, "first")).gaps())
                    .hasSize(1);
        }

        @Test
        @DisplayName("another name of the type itself is no change")
        void renamedType() {
            assertThat(diff(tree("node", this.number, "left"), tree("branch", this.number, "left")))
                    .containsExactly("=value", "=left", "=right");
            assertThat(coverage(tree("node", this.number, "left"), tree("branch", this.number, "left"))
                    .isFullyCovered()).isTrue();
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
