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

import com.mongodb.MongoException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.zfoo.orm.anno.CompoundIndex;
import com.zfoo.orm.model.CompoundIndexDef;
import com.zfoo.protocol.exception.RunException;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

final class CompoundIndexManager {

    private static final Logger logger = LoggerFactory.getLogger(CompoundIndexManager.class);

    private CompoundIndexManager() {
    }

    static List<CompoundIndexDef> definitions(Class<?> entity) {
        var definitions = new ArrayList<CompoundIndexDef>();
        var names = new HashSet<String>();
        for (var annotation : entity.getAnnotationsByType(CompoundIndex.class)) {
            var name = annotation.name();
            if (!name.isEmpty() && (name.isBlank() || name.indexOf('\0') >= 0)) {
                throw new RunException("Invalid compound index name [{}] on [{}]", name, entity.getName());
            }

            var fields = annotation.fields();
            if (fields.length == 0 || fields.length > 32
                    || (fields.length == 1 && !fields[0].value().contains("."))) {
                throw new RunException("Compound index [{}] on [{}] requires 2 to 32 fields or one nested path",
                        name, entity.getName());
            }
            var keys = new LinkedHashMap<String, Integer>();
            for (var field : fields) {
                var path = field.value();
                for (var segment : path.split("\\.", -1)) {
                    if (segment.isBlank() || segment.indexOf('\0') >= 0) {
                        throw new RunException("Invalid compound index field [{}] on [{}]", path, entity.getName());
                    }
                }
                if (keys.putIfAbsent(path, field.ascending() ? 1 : -1) != null) {
                    throw new RunException("Duplicate compound index field [{}] on [{}]", path, entity.getName());
                }
            }
            var definition = CompoundIndexDef.fromAnnotation(entity, name, keys, annotation.unique(),
                    annotation.sparse(), annotation.partialFilterExpression(), annotation.expireAfterSeconds());
            var effectiveName = indexName(definition);
            if (!names.add(effectiveName)) {
                throw new RunException("Duplicate compound index name [{}] on [{}]", effectiveName, entity.getName());
            }
            if (definitions.stream().anyMatch(existing -> existing.unique() == definition.unique()
                    && existing.sparse() == definition.sparse()
                    && Objects.equals(existing.partialFilterExpression(), definition.partialFilterExpression())
                    && sameKeys(existing.keys(), definition.keys()))) {
                throw new RunException("Duplicate compound index keys [{}] on [{}]", keys, entity.getName());
            }
            definitions.add(definition);
        }
        return List.copyOf(definitions);
    }

    static void create(MongoDatabase database, MongoCollection<?> collection, List<CompoundIndexDef> definitions) {
        var existing = collection.listIndexes().into(new ArrayList<>());
        var hasMatchingKeys = existing.stream().anyMatch(index -> definitions.stream()
                .anyMatch(definition -> sameKeys(definition.keys(), index.get("key", Document.class))));
        Document collation = null;
        if (hasMatchingKeys) {
            var metadata = database.listCollections()
                    .filter(Filters.eq("name", collection.getNamespace().getCollectionName())).first();
            if (metadata != null) {
                collation = metadata.get("options", new Document()).get("collation", Document.class);
            }
        }

        for (var definition : definitions) {
            if (alreadyExists(collection.getNamespace().getFullName(), definition, existing, collation)) {
                continue;
            }
            var keys = new Document(definition.keys());
            var options = new IndexOptions().unique(definition.unique());
            if (definition.expireAfterSeconds() >= 0) {
                options.expireAfter(definition.expireAfterSeconds(), TimeUnit.SECONDS);
            }
            if (definition.sparse()) {
                options.sparse(true);
            }
            if (definition.partialFilterExpression() != null) {
                options.partialFilterExpression(definition.partialFilterExpression());
            }
            if (!definition.name().isEmpty()) {
                options.name(definition.name());
            }
            try {
                var name = collection.createIndex(keys, options);
                logger.info("Collection [{}] created index [{}] keys [{}] unique [{}]",
                        collection.getNamespace(), name, keys, definition.unique());
            } catch (MongoException e) {
                throw new RunException("Cannot create index [{}] on [{}] with keys [{}] and unique [{}]",
                        indexName(definition), collection.getNamespace(), keys, definition.unique(), e);
            }
        }
    }

    static boolean alreadyExists(String namespace, CompoundIndexDef definition, List<Document> existing,
                                 Document collation) {
        var name = indexName(definition);
        Document conflict = null;
        for (var index : existing) {
            var sameName = name.equals(index.getString("name"));
            var matches = sameKeys(definition.keys(), index.get("key", Document.class))
                    && definition.unique() == index.getBoolean("unique", false)
                    && definition.sparse() == index.getBoolean("sparse", false)
                    && !index.getBoolean("hidden", false)
                    && !index.getBoolean("prepareUnique", false)
                    && Objects.equals(definition.partialFilterExpression(), index.get("partialFilterExpression"))
                    && matchesTtl(definition.expireAfterSeconds(), index)
                    && Objects.equals(collation, index.get("collation", Document.class));
            if (matches && (sameName || definition.name().isEmpty())) {
                return true;
            }
            if (sameName) {
                conflict = index;
            }
        }
        if (conflict != null) {
            throw new RunException("Index [{}] on [{}] expects [{}] with default collation, but found [{}]",
                    name, namespace, definition, conflict);
        }
        return false;
    }

    private static boolean matchesTtl(long seconds, Document index) {
        if (seconds < 0) {
            return !index.containsKey("expireAfterSeconds");
        }
        // listIndexes can return different BSON numeric types for the same interval.
        return index.get("expireAfterSeconds") instanceof Number value && value.doubleValue() == seconds;
    }

    private static String indexName(CompoundIndexDef definition) {
        if (!definition.name().isEmpty()) {
            return definition.name();
        }
        return definition.keys().entrySet().stream()
                .map(entry -> entry.getKey() + "_" + entry.getValue())
                .collect(Collectors.joining("_"));
    }

    private static boolean sameKeys(Map<String, ?> expected, Map<String, ?> actual) {
        // Map.equals ignores field order, which is part of the MongoDB index definition.
        return actual != null && new ArrayList<>(expected.entrySet()).equals(new ArrayList<>(actual.entrySet()));
    }
}
