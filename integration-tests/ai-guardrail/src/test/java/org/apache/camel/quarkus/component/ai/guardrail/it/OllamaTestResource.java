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
package org.apache.camel.quarkus.component.ai.guardrail.it;

import java.util.Map;

import com.github.tomakehurst.wiremock.common.ClasspathFileSource;
import com.github.tomakehurst.wiremock.common.filemaker.FilenameMaker;
import com.github.tomakehurst.wiremock.standalone.JsonFileMappingsSource;
import org.apache.camel.quarkus.test.wiremock.WireMockTestResourceLifecycleManager;

/**
 * The one WireMock of the module. In playback it serves the recorded stubs of {@code mappings/ai-guardrail} and the
 * hand-written stubs of {@code mappings/ai-guardrail-retry} (used by {@link AiGuardrailRetryTest}).
 */
public class OllamaTestResource extends WireMockTestResourceLifecycleManager {
    static final String OLLAMA_ENV_URL = "LANGCHAIN4J_OLLAMA_BASE_URL";
    private static final String RETRY_STUBS_SUBDIRECTORY = "ai-guardrail-retry";

    @Override
    public Map<String, String> start() {
        Map<String, String> properties = super.start();
        if (server != null && isMockingEnabled()) {
            server.loadMappingsUsing(new JsonFileMappingsSource(
                    new ClasspathFileSource("mappings/" + RETRY_STUBS_SUBDIRECTORY), new FilenameMaker()));
        }
        String wiremockUrl = properties.get("wiremock.url");
        String url = wiremockUrl != null ? wiremockUrl : getRecordTargetBaseUrl();
        properties.put("langchain4j.ollama.base-url", url);
        return properties;
    }

    @Override
    protected String getRecordTargetBaseUrl() {
        return System.getenv(OLLAMA_ENV_URL);
    }

    @Override
    protected boolean isMockingEnabled() {
        return !envVarsPresent(OLLAMA_ENV_URL);
    }

    @Override
    protected String getStubsSubdirectory() {
        return "ai-guardrail";
    }
}
