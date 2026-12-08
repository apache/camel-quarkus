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
package org.apache.camel.quarkus.component.langchain4j.ingest;

/**
 * Marks an exception thrown during the call of an {@link Ingest @Ingest} method by its ArC invoker, as opposed to one
 * thrown by the lookup of its declaring bean before the call. Public only because the ArC invoker of the method,
 * generated in the package of the declaring class, calls {@link #wrap} as its exception transformer.
 */
public final class IngestMethodFailure extends RuntimeException {

    private IngestMethodFailure(Throwable cause) {
        super(cause);
    }

    public static Object wrap(Throwable e) {
        throw new IngestMethodFailure(e);
    }
}
