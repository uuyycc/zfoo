/*
 * Copyright (C) 2020 The zfoo Authors
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed
 * on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and limitations under the License.
 */

package com.zfoo.orm.manager;

import com.zfoo.orm.anno.CompoundIndex;
import com.zfoo.orm.anno.IndexField;
import com.zfoo.protocol.exception.RunException;
import org.bson.Document;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class CompoundIndexManagerTest {

    @Test
    public void readsRepeatableDeclarationsInOrder() {
        var definitions = CompoundIndexManager.definitions(Valid.class);
        assertEquals(2, definitions.size());

        var first = definitions.get(0);
        assertEquals("owner_body", first.name());
        assertEquals(List.of("owner", "body"), List.copyOf(first.keys().keySet()));
        assertEquals(List.of(1, -1), List.copyOf(first.keys().values()));
        assertTrue(first.unique());

        var second = definitions.get(1);
        assertEquals("", second.name());
        assertEquals(List.of("_id", "profile.region"), List.copyOf(second.keys().keySet()));
        assertFalse(second.unique());
    }

    @Test
    public void rejectsInvalidDeclarationsBeforeConnecting() {
        assertInvalid(CompoundTtl.class, "TTL requires one");
        assertInvalid(InvalidTtl.class, "Invalid expireAfterSeconds");
        assertInvalid(OnlyOneField.class, "requires 2 to 32 fields");
        assertInvalid(InvalidPath.class, "Invalid compound index field");
        assertInvalid(DuplicateField.class, "Duplicate compound index field");
        assertInvalid(DuplicateName.class, "Duplicate compound index name");
        assertInvalid(DuplicateKeys.class, "Duplicate compound index keys");
        assertInvalid(IncompatibleOptions.class, "Cannot combine sparse");
        assertInvalid(InvalidFilter.class, "Invalid partialFilterExpression");
        assertInvalid(EmptyFilter.class, "Empty partialFilterExpression");
    }

    @Test
    public void detectsConflictingGeneratedNamesAndAcceptsEquivalentCustomNames() {
        var definition = CompoundIndexManager.definitions(Valid.class).get(1);
        var keys = new Document("_id", 1).append("profile.region", 1);
        var conflict = index("_id_1_profile.region_1", keys, false).append("hidden", true);
        assertThrows(RunException.class, () ->
                CompoundIndexManager.alreadyExists("db.events", definition, List.of(conflict), null));
        assertTrue(CompoundIndexManager.alreadyExists("db.events", definition,
                List.of(conflict, index("custom_name", keys, false)), null));
    }

    @Test
    public void recognizesOnlyMatchingOrderDirectionAndOptions() {
        var definition = CompoundIndexManager.definitions(Valid.class).get(0);
        var matching = index("owner_body", new Document("owner", 1).append("body", -1), true);
        assertTrue(CompoundIndexManager.alreadyExists("db.events", definition, List.of(matching), null));

        var reversed = index("different", new Document("body", -1).append("owner", 1), true);
        assertFalse(CompoundIndexManager.alreadyExists("db.events", definition, List.of(reversed), null));

        var direction = index("owner_body", new Document("owner", 1).append("body", 1), true);
        var nonUnique = index("owner_body", new Document("owner", 1).append("body", -1), false);
        var partial = new Document(matching).append("partialFilterExpression", new Document("owner", "first"));
        for (var conflict : List.of(direction, nonUnique, partial)) {
            var error = assertThrows(RunException.class, () ->
                    CompoundIndexManager.alreadyExists("db.events", definition, List.of(conflict), null));
            assertTrue(error.getMessage().contains("db.events"));
            assertTrue(error.getMessage().contains("owner_body"));
        }
    }

    private static Document index(String name, Document keys, boolean unique) {
        return new Document("name", name).append("key", keys).append("unique", unique);
    }

    private static void assertInvalid(Class<?> fixture, String message) {
        var error = assertThrows(RunException.class, () -> CompoundIndexManager.definitions(fixture));
        assertTrue(error.getMessage().contains(fixture.getName()));
        assertTrue(error.getMessage().contains(message));
    }

    @CompoundIndex(name = "owner_body", unique = true,
            fields = {@IndexField("owner"), @IndexField(value = "body", ascending = false)})
    @CompoundIndex(fields = {@IndexField("_id"), @IndexField("profile.region")})
    private static class Valid {
    }

    @CompoundIndex(fields = @IndexField("owner"))
    private static class OnlyOneField {
    }

    @CompoundIndex(fields = {@IndexField("owner"), @IndexField("profile..region")})
    private static class InvalidPath {
    }

    @CompoundIndex(fields = {@IndexField("owner"), @IndexField(value = "owner", ascending = false)})
    private static class DuplicateField {
    }

    @CompoundIndex(name = "duplicate", fields = {@IndexField("owner"), @IndexField("body")})
    @CompoundIndex(name = "duplicate", fields = {@IndexField("body"), @IndexField("owner")})
    private static class DuplicateName {
    }

    @CompoundIndex(name = "first", fields = {@IndexField("owner"), @IndexField("body")})
    @CompoundIndex(name = "second", fields = {@IndexField("owner"), @IndexField("body")})
    private static class DuplicateKeys {
    }

    @CompoundIndex(fields = {@IndexField("a"), @IndexField("b")}, sparse = true,
            partialFilterExpression = "{'a': true}")
    private static class IncompatibleOptions {}

    @CompoundIndex(fields = {@IndexField("a"), @IndexField("b")}, partialFilterExpression = "{")
    private static class InvalidFilter {}

    @CompoundIndex(fields = {@IndexField("a"), @IndexField("b")}, partialFilterExpression = "{}")
    private static class EmptyFilter {}

    @CompoundIndex(fields = {@IndexField("a"), @IndexField("b")}, expireAfterSeconds = 0)
    private static class CompoundTtl {}

    @CompoundIndex(fields = @IndexField("meta.when"), expireAfterSeconds = -2)
    private static class InvalidTtl {}
}
