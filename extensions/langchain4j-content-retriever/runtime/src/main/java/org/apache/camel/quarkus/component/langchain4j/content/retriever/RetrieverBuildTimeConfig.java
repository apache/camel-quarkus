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
package org.apache.camel.quarkus.component.langchain4j.content.retriever;

import java.util.Map;

import io.quarkus.runtime.annotations.ConfigDocIgnore;
import io.quarkus.runtime.annotations.ConfigDocMapKey;
import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithParentName;

/**
 * Discovers the retrievers declared in configuration, so one bean per name exists at build time. The values are not
 * read: the build-time mapping is not stored in the application, and the {@code uri} is runtime configuration read
 * from {@link RetrieverRunTimeConfig}, so placeholders in it, and the credentials they may hide, stay out of the built
 * artifact.
 */
@ConfigMapping(prefix = "quarkus.camel.langchain4j.retriever")
@ConfigRoot(phase = ConfigPhase.BUILD_TIME)
public interface RetrieverBuildTimeConfig {

    /**
     * Camel content retrievers by name. Each one is a `@Named("<name>")` `ContentRetriever` bean, started and stopped
     * with the Camel context, which a RAG bridge augmentor references with
     * `quarkus.camel.langchain4j.rag.augmentors.<augmentor>.retrievers`.
     *
     * @asciidoclet
     */
    @WithParentName
    @ConfigDocMapKey("retriever-name")
    Map<String, RetrieverConfig> retrievers();

    interface RetrieverConfig {

        /**
         * The endpoint the retriever sends the query to: a route (`direct:orders`), a Kamelet or a component.
         * The value is not used at build time; declaring it is what creates the retriever, and it is read at runtime
         * from {@link RetrieverRunTimeConfig}.
         */
        @ConfigDocIgnore
        String uri();
    }
}
