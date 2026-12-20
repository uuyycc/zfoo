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

package com.zfoo.orm.manager.compound;

import com.zfoo.orm.anno.CompoundIndex;
import com.zfoo.orm.anno.Id;
import com.zfoo.orm.anno.Index;
import com.zfoo.orm.anno.IndexField;
import com.zfoo.orm.anno.IndexText;
import com.zfoo.orm.model.IEntity;

@CompoundIndex(name = "owner_body", unique = true,
        fields = {@IndexField("owner"), @IndexField(value = "body", ascending = false)})
@CompoundIndex(fields = {@IndexField(value = "createdAt", ascending = false), @IndexField("owner")})
@CompoundIndex(fields = {@IndexField("owner"), @IndexField("reference")}, unique = true,
        partialFilterExpression = "{'reference': {'$type': 'string'}}")
@CompoundIndex(fields = @IndexField("pending._id"), sparse = true)
public class IndexedEventEntity implements IEntity<String> {

    @Id
    private String id;

    @Index(ascending = true, unique = false)
    private String owner;

    @IndexText
    private String body;

    private long createdAt;

    @Index(ascending = true, unique = true, sparse = true)
    private String token;

    private String reference;

    @Index(ascending = true, unique = false, expireAfterSeconds = 0)
    private java.util.Date expireAt;

    public java.util.Date getExpireAt() {
        return expireAt;
    }

    public void setExpireAt(java.util.Date expireAt) {
        this.expireAt = expireAt;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getReference() {
        return reference;
    }

    public void setReference(String reference) {
        this.reference = reference;
    }

    @Override
    public String id() {
        return id;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}
