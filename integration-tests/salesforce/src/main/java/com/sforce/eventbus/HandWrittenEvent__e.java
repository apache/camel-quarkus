/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.sforce.eventbus;

import org.apache.avro.Schema;
import org.apache.avro.specific.SpecificRecordBase;

/**
 * A hand-written Avro SpecificRecord without the AvroGenerated annotation.
 */
public class HandWrittenEvent__e extends SpecificRecordBase {
    public static final Schema SCHEMA$ = new Schema.Parser().parse("""
            {
              "type": "record",
              "name": "HandWrittenEvent__e",
              "namespace": "com.sforce.eventbus",
              "fields": [
                {"name": "CreatedDate", "type": "long"},
                {"name": "CreatedById", "type": "string"},
                {"name": "Test_Field__c", "type": ["null", "string"], "default": null}
              ]
            }
            """);

    private long createdDate;
    private CharSequence createdById;
    private CharSequence testField;

    @Override
    public Schema getSchema() {
        return SCHEMA$;
    }

    @Override
    public Object get(int field) {
        return switch (field) {
        case 0 -> createdDate;
        case 1 -> createdById;
        case 2 -> testField;
        default -> throw new IndexOutOfBoundsException("Invalid index: " + field);
        };
    }

    @Override
    public void put(int field, Object value) {
        switch (field) {
        case 0 -> createdDate = (Long) value;
        case 1 -> createdById = (CharSequence) value;
        case 2 -> testField = (CharSequence) value;
        default -> throw new IndexOutOfBoundsException("Invalid index: " + field);
        }
    }

    public long getCreatedDate() {
        return createdDate;
    }

    public CharSequence getCreatedById() {
        return createdById;
    }

    public CharSequence getTestField() {
        return testField;
    }
}
