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

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Collation;
import com.mongodb.client.model.CollationStrength;
import com.mongodb.client.model.CreateCollectionOptions;
import com.mongodb.client.model.IndexOptions;
import com.zfoo.orm.config.OrmConfig;
import com.zfoo.orm.manager.compound.IndexedEventEntity;
import com.zfoo.protocol.exception.RunException;
import org.bson.Document;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNotNull;

public class CompoundIndexMongoTest {

    private static final String COLLECTION = "indexedEvent";

    private MongoClient client;
    private MongoDatabase database;
    private OrmConfig config;

    @Before
    public void connectToIsolatedMongo() {
        var port = Integer.getInteger("zfoo.test.mongodb.port");
        assumeNotNull(port);
        var address = "127.0.0.1:" + port;
        client = MongoClients.create("mongodb://" + address + "/?serverSelectionTimeoutMS=5000");
        database = client.getDatabase("zfoo_compound_" + UUID.randomUUID().toString().replace("-", ""));

        config = new OrmConfig();
        config.setCaches(List.of());
        config.setPersisters(List.of());
    }

    @After
    public void removeTestDatabase() {
        if (client != null) {
            try (var ignored = client) {
                database.drop();
            }
        }
    }

    @Test
    public void createsAllIndexTypesAndEnforcesCompoundUniqueness() {
        var initial = applyIndexes();
        var first = indexes();
        assertEquals(9, first.size());
        assertEquals(0L, ((Number) first.get("expireAt_1").get("expireAfterSeconds")).longValue());
        assertEquals(new Document("pending._id", 1), first.get("pending._id_1").get("key"));
        assertTrue(first.get("pending._id_1").getBoolean("sparse"));
        assertEquals(new Document("owner", 1), first.get("owner_1").get("key"));
        assertEquals(new Document("body", 1), first.get("body_text").get("weights"));
        assertEquals(List.of(Map.entry("owner", 1), Map.entry("body", -1)),
                List.copyOf(first.get("owner_body").get("key", Document.class).entrySet()));
        assertTrue(first.get("owner_body").getBoolean("unique"));
        assertEquals(List.of(Map.entry("createdAt", -1), Map.entry("owner", 1)),
                List.copyOf(first.get("createdAt_-1_owner_1").get("key", Document.class).entrySet()));

        var collection = collection();
        collection.insertMany(List.of(event("1", "alice", "start"), event("2", "alice", "finish"),
                event("3", "bob", "start")));
        var error = assertThrows(MongoWriteException.class, () -> collection.insertOne(event("4", "alice", "start")));
        assertEquals(ErrorCategory.DUPLICATE_KEY, error.getError().getCategory());
        assertEquals(initial, applyIndexes());
    }

    @Test
    public void keepsEquivalentIndexesAndCreatesMissingSingleFieldAndTextIndexes() {
        database.createCollection(COLLECTION, new CreateCollectionOptions()
                .collation(Collation.builder().locale("en").collationStrength(CollationStrength.SECONDARY).build()));
        var collection = collection();
        collection.createIndex(new Document("owner", 1).append("body", -1),
                new IndexOptions().name("owner_body").unique(true));
        collection.createIndex(new Document("createdAt", -1).append("owner", 1),
                new IndexOptions().name("existing_custom_name"));

        var existing = indexes();
        var after = applyIndexes();
        assertEquals(9, after.size());
        assertEquals(existing.get("owner_body"), after.get("owner_body"));
        assertEquals(existing.get("existing_custom_name"), after.get("existing_custom_name"));
        assertFalse(after.containsKey("createdAt_-1_owner_1"));
        assertTrue(after.containsKey("owner_1"));
        assertTrue(after.containsKey("body_text"));
        assertEquals(after, applyIndexes());
    }

    @Test
    public void sparseAndPartialUniquenessSurviveRestart() {
        var indexes = applyIndexes();
        var sparse = indexes.get("token_1");
        assertTrue(sparse.getBoolean("sparse"));
        assertTrue(sparse.getBoolean("unique"));
        var partial = indexes.get("owner_1_reference_1");
        assertTrue(partial.getBoolean("unique"));
        assertEquals(new Document("reference", new Document("$type", "string")),
                partial.get("partialFilterExpression"));

        var events = collection();
        events.insertOne(event("1", "a", "first").append("token", "x").append("reference", "r"));
        events.insertOne(event("2", "b", "second").append("reference", "r"));
        events.insertOne(event("3", "a", "third").append("reference", null));
        events.insertOne(event("4", "a", "fourth").append("reference", null));
        for (var duplicate : List.of(event("5", "b", "fifth").append("token", "x"),
                event("6", "a", "sixth").append("reference", "r"))) {
            var error = assertThrows(MongoWriteException.class, () -> events.insertOne(duplicate));
            assertEquals(ErrorCategory.DUPLICATE_KEY, error.getError().getCategory());
        }
        assertEquals(indexes, applyIndexes());
    }

    @Test
    public void rejectsIncompatibleSingleFieldIndexWithoutReplacingIt() {
        collection().createIndex(new Document("token", 1), new IndexOptions().unique(true));
        var before = indexes().get("token_1");
        var error = assertThrows(RunException.class, this::applyIndexes);
        assertTrue(error.getMessage().contains("token_1"));
        assertEquals(before, indexes().get("token_1"));
    }

    @Test
    public void rejectsTtlMismatchWithoutChangingExistingIndex() {
        collection().createIndex(new Document("expireAt", 1),
                new IndexOptions().expireAfter(60L, java.util.concurrent.TimeUnit.SECONDS));
        var before = indexes().get("expireAt_1");
        var error = assertThrows(RunException.class, this::applyIndexes);
        assertTrue(error.getMessage().contains("expireAt_1"));
        assertEquals(before, indexes().get("expireAt_1"));
    }

    @Test
    public void rejectsSameNameWithDifferentKeyOrder() {
        collection().createIndex(new Document("body", -1).append("owner", 1),
                new IndexOptions().name("owner_body").unique(true));
        var before = indexes().get("owner_body");

        var error = assertThrows(RunException.class, this::applyIndexes);
        assertTrue(error.getMessage().contains(database.getName() + "." + COLLECTION));
        assertTrue(error.getMessage().contains("owner_body"));
        assertEquals(before, indexes().get("owner_body"));
    }

    private Map<String, Document> applyIndexes() {
        var manager = new OrmManager();
        manager.setOrmConfig(config);
        // Exercise the startup index code without starting cache schedulers outside a Spring context.
        var definition = manager.parserEntityDef(IndexedEventEntity.class);
        OrmManager.createIndexes(database, collection(), definition);
        return indexes();
    }

    private MongoCollection<Document> collection() {
        return database.getCollection(COLLECTION);
    }

    private Map<String, Document> indexes() {
        var indexes = new HashMap<String, Document>();
        for (var index : collection().listIndexes()) {
            indexes.put(index.getString("name"), index);
        }
        return indexes;
    }

    private static Document event(String id, String owner, String body) {
        return new Document("_id", id).append("owner", owner).append("body", body);
    }
}
