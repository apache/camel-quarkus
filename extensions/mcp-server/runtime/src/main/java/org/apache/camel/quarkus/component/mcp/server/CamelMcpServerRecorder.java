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
package org.apache.camel.quarkus.component.mcp.server;

import io.quarkus.arc.Arc;
import io.quarkus.runtime.RuntimeValue;
import io.quarkus.runtime.annotations.Recorder;
import org.apache.camel.CamelContext;
import org.apache.camel.RuntimeCamelException;
import org.apache.camel.component.mcp.server.McpServerBridge;
import org.apache.camel.component.mcp.server.McpServerConfiguration;
import org.apache.camel.component.mcp.server.McpServerEngine;
import org.apache.camel.spi.CamelContextCustomizer;

@Recorder
public class CamelMcpServerRecorder {

    private final RuntimeValue<CamelMcpServerRunTimeConfig> runtimeConfig;

    public CamelMcpServerRecorder(RuntimeValue<CamelMcpServerRunTimeConfig> runtimeConfig) {
        this.runtimeConfig = runtimeConfig;
    }

    public RuntimeValue<CamelContextCustomizer> createContextCustomizer(
            String tags, boolean microProfileJwtAvailable) {
        return new RuntimeValue<>(new CamelContextCustomizer() {
            @Override
            public void configure(CamelContext camelContext) {
                QuarkusMcpServerEngine engine = Arc.container().instance(QuarkusMcpServerEngineFactory.class).get()
                        .createEngine(microProfileJwtAvailable);

                McpServerConfiguration configuration = new McpServerConfiguration();
                configuration.setTags(tags);
                configuration.setToolTimeout(runtimeConfig.getValue().toolTimeout());
                configuration.setResourceTimeout(runtimeConfig.getValue().resourceTimeout());
                configuration.setPromptTimeout(runtimeConfig.getValue().promptTimeout());
                McpServerBridge bridge = new McpServerBridge(configuration);
                try {
                    // the bridge resolves the engine registry-first
                    camelContext.getRegistry().bind("quarkusCamelMcpServerEngine", McpServerEngine.class, engine);
                    camelContext.addService(bridge);
                } catch (Exception e) {
                    throw RuntimeCamelException.wrapRuntimeCamelException(e);
                }
            }
        });
    }
}
