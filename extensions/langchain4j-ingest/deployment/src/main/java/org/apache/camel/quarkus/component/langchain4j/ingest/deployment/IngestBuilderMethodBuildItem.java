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
package org.apache.camel.quarkus.component.langchain4j.ingest.deployment;

import io.quarkus.builder.item.MultiBuildItem;
import org.jboss.jandex.MethodInfo;

/**
 * An {@code @Ingest} method that passed build-time validation, carried from discovery to the creation of its ArC
 * invoker, which needs the beans registered and so cannot run in the discovery step.
 */
public final class IngestBuilderMethodBuildItem extends MultiBuildItem {

    private final String name;
    private final MethodInfo method;

    public IngestBuilderMethodBuildItem(String name, MethodInfo method) {
        this.name = name;
        this.method = method;
    }

    public String getName() {
        return name;
    }

    public MethodInfo getMethod() {
        return method;
    }
}
