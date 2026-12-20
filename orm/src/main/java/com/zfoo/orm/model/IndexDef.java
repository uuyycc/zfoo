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

import com.zfoo.orm.anno.Index;

import java.lang.reflect.Field;
import java.util.Map;

/**
 * @author godotg
 */
public class IndexDef {

    private Field field;
    private boolean ascending;
    private boolean unique;

    public IndexDef(Field field, boolean ascending, boolean unique) {
        this.field = field;
        this.ascending = ascending;
        this.unique = unique;
    }

    public CompoundIndexDef definition() {
        var annotation = field.getAnnotation(Index.class);
        var keys = Map.of(field.getName(), ascending ? 1 : -1);
        if (annotation == null) {
            return new CompoundIndexDef("", keys, unique);
        }
        return CompoundIndexDef.fromAnnotation(field.getDeclaringClass(), "", keys, unique,
                annotation.sparse(), annotation.partialFilterExpression(), annotation.expireAfterSeconds());
    }

    public Field getField() {
        return field;
    }

    public void setField(Field field) {
        this.field = field;
    }

    public boolean isAscending() {
        return ascending;
    }

    public void setAscending(boolean ascending) {
        this.ascending = ascending;
    }

    public boolean isUnique() {
        return unique;
    }

    public void setUnique(boolean unique) {
        this.unique = unique;
    }


}
