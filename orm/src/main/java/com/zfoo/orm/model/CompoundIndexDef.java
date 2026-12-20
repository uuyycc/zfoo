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

package com.zfoo.orm.model;

import com.zfoo.protocol.exception.RunException;
import org.bson.Document;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The key map retains the declaration order.
 */
public record CompoundIndexDef(String name, Map<String, Integer> keys, boolean unique,
                               boolean sparse, Document partialFilterExpression, long expireAfterSeconds) {

    public CompoundIndexDef(String name, Map<String, Integer> keys, boolean unique,
                            boolean sparse, Document partialFilterExpression) {
        this(name, keys, unique, sparse, partialFilterExpression, -1);
    }

    public CompoundIndexDef(String name, Map<String, Integer> keys, boolean unique) {
        this(name, keys, unique, false, null);
    }

    public static CompoundIndexDef fromAnnotation(Class<?> entity, String name, Map<String, Integer> keys,
                                                  boolean unique, boolean sparse, String filter) {
        return fromAnnotation(entity, name, keys, unique, sparse, filter, -1);
    }

    public static CompoundIndexDef fromAnnotation(Class<?> entity, String name, Map<String, Integer> keys,
                                                  boolean unique, boolean sparse, String filter, long ttl) {
        if (ttl < -1 || ttl > Integer.MAX_VALUE) {
            throw new RunException("Invalid expireAfterSeconds [{}] for [{}] on [{}]", ttl, keys, entity.getName());
        }
        if (ttl >= 0 && (keys.size() != 1 || keys.containsKey("_id"))) {
            throw new RunException("TTL requires one non-_id field for [{}] on [{}]", keys, entity.getName());
        }
        if (filter.isEmpty()) {
            return new CompoundIndexDef(name, keys, unique, sparse, null, ttl);
        }
        if (sparse) {
            throw new RunException("Cannot combine sparse and partialFilterExpression for [{}] on [{}]",
                    keys, entity.getName());
        }
        Document expression;
        try {
            expression = Document.parse(filter);
        } catch (RuntimeException e) {
            throw new RunException("Invalid partialFilterExpression for [{}] on [{}]", keys, entity.getName(), e);
        }
        if (expression.isEmpty()) {
            throw new RunException("Empty partialFilterExpression for [{}] on [{}]", keys, entity.getName());
        }
        return new CompoundIndexDef(name, keys, unique, false, expression, ttl);
    }

    public CompoundIndexDef {
        keys = Collections.unmodifiableMap(new LinkedHashMap<>(keys));
    }
}
