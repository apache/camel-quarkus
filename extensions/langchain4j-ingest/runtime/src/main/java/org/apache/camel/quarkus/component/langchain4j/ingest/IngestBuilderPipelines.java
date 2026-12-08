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

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.invoke.Invoker;

/**
 * The {@link Ingest @Ingest} methods discovered at build time, each with the ArC invoker generated for it.
 */
public class IngestBuilderPipelines {

    private static final Object[] NO_ARGUMENTS = new Object[0];

    public record Entry(String name, String className, String methodName, Invoker<Object, Object> invoker) {
    }

    private final List<Entry> entries;
    private final Map<String, IngestPipeline> definitions = new ConcurrentHashMap<>();

    public IngestBuilderPipelines(List<Entry> entries) {
        this.entries = entries;
    }

    public List<Entry> entries() {
        return entries;
    }

    /**
     * The pipeline an entry's method returns, memoized: the pre-start component check and the
     * route builder both need it, and the {@code @Ingest} contract promises the method runs
     * exactly once.
     *
     * <p>
     * The method is called through the ArC invoker generated at build time, with an instance
     * lookup: the invoker resolves the declaring bean and destroys a {@code @Dependent} instance
     * after the call. A failure during the call, marked by the exception transformer, is reported as
     * a failed invocation. A failure to create a {@code @Dependent} or {@code @Singleton} declaring
     * bean happens at the lookup, before the call, and propagates as is; a normal-scoped bean is
     * looked up as its client proxy and created during the call, so a failure to create it is
     * reported as a failed invocation.
     */
    IngestPipeline definition(Entry entry) {
        return definitions.computeIfAbsent(entry.name(), key -> invoke(entry));
    }

    private static IngestPipeline invoke(Entry entry) {
        IngestPipeline pipeline;
        try {
            pipeline = (IngestPipeline) entry.invoker().invoke(null, NO_ARGUMENTS);
        } catch (IngestMethodFailure e) {
            throw failedInvocation(entry, e.getCause());
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw failedInvocation(entry, e);
        }
        if (pipeline == null) {
            throw new IllegalStateException("@Ingest method " + entry.className() + "#" + entry.methodName()
                    + " returned null for pipeline '" + entry.name() + "'");
        }
        return pipeline;
    }

    private static IllegalStateException failedInvocation(Entry entry, Throwable cause) {
        return new IllegalStateException("Failed to invoke @Ingest method " + entry.className() + "#"
                + entry.methodName() + " for pipeline '" + entry.name() + "'", cause);
    }
}
