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

package com.zfoo.orm.anno;

import org.springframework.aot.hint.annotation.Reflective;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares an ordered MongoDB index on one nested path or two or more fields of this entity's collection.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(CompoundIndexes.class)
@Reflective
public @interface CompoundIndex {

    IndexField[] fields();

    boolean unique() default false;

    /**
     * An empty name lets MongoDB generate the name.
     */
    String name() default "";

    /** Omit documents missing the indexed fields. Cannot be combined with a partial filter. */
    boolean sparse() default false;

    /** MongoDB partialFilterExpression as Extended JSON. An empty string disables filtering. */
    String partialFilterExpression() default "";

    /** Single date field only. Zero expires at the stored date. -1 disables TTL. */
    long expireAfterSeconds() default -1;
}
