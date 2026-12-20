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

import com.mongodb.ServerAddress;
import com.mongodb.client.MongoClients;
import com.zfoo.orm.anno.Id;
import com.zfoo.orm.cache.wrapper.EnhanceUtils;
import com.zfoo.orm.cache.wrapper.EntityWrapper;
import com.zfoo.orm.config.OrmConfig;
import com.zfoo.orm.model.IEntity;
import org.bson.BsonDocument;
import org.junit.Test;

import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Updates.set;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeNotNull;

public class UuidIdTest {
    private static final UUID ID = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");

    public static class SampleEntity implements IEntity<UUID> {
        @Id
        private UUID id;
        private String value;

        @Override
        public UUID id() {
            return id;
        }

        public UUID getId() {
            return id;
        }

        public void setId(UUID id) {
            this.id = id;
        }

        public String getValue() {
            return value;
        }

        public void setValue(String value) {
            this.value = value;
        }
    }

    @Test
    public void acceptsUuidAndConstructsCachedEntities() {
        var config = new OrmConfig();
        config.setCaches(List.of());
        config.setPersisters(List.of());
        var manager = new OrmManager();
        manager.setOrmConfig(config);
        manager.parserEntityDef(SampleEntity.class);
        var wrapper = new EntityWrapper<UUID, SampleEntity>(SampleEntity.class);
        assertEquals(ID, wrapper.newEntity(ID).id());
        assertEquals(ID, EnhanceUtils.createEntityWrapper(wrapper).newEntity(ID).id());
    }

    @Test
    public void storesStandardUuidAndUsesItInFilters() {
        var port = Integer.getInteger("zfoo.test.mongodb.port");
        assumeNotNull(port);
        var address = new ServerAddress("127.0.0.1", port);
        var settings = OrmManager.mongoClientBuilder()
                .applyToClusterSettings(builder -> builder.hosts(List.of(address))).build();
        try (var client = MongoClients.create(settings)) {
            var db = client.getDatabase("zfoo_uuid_" + UUID.randomUUID());
            try {
                var collection = db.getCollection("sample", SampleEntity.class);
                var entity = new SampleEntity();
                entity.setId(ID);
                collection.insertOne(entity);
                var binary = collection.withDocumentClass(BsonDocument.class).find().first().getBinary("_id");
                assertEquals(4, binary.getType());
                assertArrayEquals(HexFormat.of().parseHex("00112233445566778899aabbccddeeff"), binary.getData());
                assertNull(collection.find(eq("_id", ID.toString())).first());
                var filter = eq("_id", ID);
                assertEquals(1, collection.updateOne(filter, set("value", "ok")).getModifiedCount());
                var saved = collection.find(filter).first();
                assertEquals(ID, saved.id());
                assertEquals("ok", saved.getValue());
                assertEquals(1, collection.deleteOne(filter).getDeletedCount());
            } finally {
                db.drop();
            }
        }
    }
}
