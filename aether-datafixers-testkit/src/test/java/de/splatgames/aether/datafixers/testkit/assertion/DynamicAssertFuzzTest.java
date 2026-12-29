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

package de.splatgames.aether.datafixers.testkit.assertion;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Int;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Items;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Node;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Obj;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Str;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Feeds the navigation of {@link DynamicAssert} with random paths and field names.
 *
 * <p>{@code atPath} moves to a value exactly when every dot-separated part of the path names a field of the object
 * reached so far, and fails with an {@link AssertionError} otherwise; no other exception escapes. {@code hasField} and
 * {@code hasOnlyFields} agree with the fields of the object for any name.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DynamicAssert with random paths")
class DynamicAssertFuzzTest {

    private static final Obj TREE = new Obj(Map.of(
            "window", new Obj(Map.of("width", new Int(800), "", new Str("empty key"), "a b", new Int(1))),
            "items", new Items(List.of(new Str("sword"))),
            "名前", new Obj(Map.of("x", new Obj(Map.of("y", new Int(2))))),
            "", new Obj(Map.of("inner", new Int(3)))));

    private static final List<String> FORMATS = Tree.formatNames().toList();

    @FuzzTest(maxDuration = "30s")
    @DisplayName("atPath succeeds exactly for paths through objects")
    void atPathFollowsTheFields(@NotNull final FuzzedDataProvider data) {
        final DynamicOps<?> ops = Objects.requireNonNull(Tree.FORMATS.get(FORMATS.get(data.consumeInt(0, FORMATS.size() - 1))));
        final String path = data.consumeRemainingAsString();

        final Node target = walk(path);

        if (target == null) {
            assertThatThrownBy(() -> assertThat(Tree.dynamic(ops, TREE)).atPath(path))
                    .as("path %s", path).isInstanceOf(AssertionError.class)
                    .hasMessageStartingWith("Path '" + path + "' not found: field '");
        } else {
            assertThatCode(() -> same(ops, path, target)).as("path %s", path).doesNotThrowAnyException();
        }
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("hasField and hasOnlyFields agree with the fields for any name")
    void fieldChecksAgreeWithFields(@NotNull final FuzzedDataProvider data) {
        final DynamicOps<?> ops = Objects.requireNonNull(Tree.FORMATS.get(FORMATS.get(data.consumeInt(0, FORMATS.size() - 1))));
        final List<String> names = new ArrayList<>();
        while (data.remainingBytes() > 0 && names.size() < 6) {
            names.add(data.consumeString(12));
        }
        for (final String name : names) {
            if (TREE.fields().containsKey(name)) {
                assertThatCode(() -> assertThat(Tree.dynamic(ops, TREE)).hasField(name)).doesNotThrowAnyException();
            } else {
                assertThatThrownBy(() -> assertThat(Tree.dynamic(ops, TREE)).hasField(name))
                        .isInstanceOf(AssertionError.class);
            }
        }
        final boolean exact = names.size() == TREE.fields().size() && names.containsAll(TREE.fields().keySet());
        if (exact) {
            assertThatCode(() -> assertThat(Tree.dynamic(ops, TREE)).hasOnlyFields(names.toArray(String[]::new)))
                    .doesNotThrowAnyException();
        } else if (!names.containsAll(TREE.fields().keySet()) || !TREE.fields().keySet().containsAll(names)) {
            assertThatThrownBy(() -> assertThat(Tree.dynamic(ops, TREE)).hasOnlyFields(names.toArray(String[]::new)))
                    .isInstanceOf(AssertionError.class);
        }
    }

    /**
     * Walks the model along the parts of the path, an empty part included.
     */
    @Nullable
    private static Node walk(@NotNull final String path) {
        Node node = TREE;
        for (final String part : path.split("\\.", -1)) {
            if (!(node instanceof Obj obj) || !obj.fields().containsKey(part)) {
                return null;
            }
            node = obj.fields().get(part);
        }
        return node;
    }

    private static <T> void same(@NotNull final DynamicOps<T> ops, @NotNull final String path,
                                 @NotNull final Node target) {
        assertThat(Tree.dynamic(ops, TREE)).atPath(path).isEqualTo(Tree.dynamic(ops, target));
    }
}
