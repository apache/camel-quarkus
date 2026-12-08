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

import java.util.Optional;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Bridge-owned runtime configuration of the Camel MCP server, see {@link CamelMcpServerConfig}.
 */
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
@ConfigMapping(prefix = "quarkus.camel.mcp-server")
public interface CamelMcpServerRunTimeConfig {

    /**
     * Per-call tool execution timeout in milliseconds. A call exceeding the timeout returns an error result to the
     * MCP client; the underlying route keeps running until it completes on its own.
     *
     * @asciidoclet
     */
    @WithDefault("20000")
    long toolTimeout();

    /**
     * Per-read resource execution timeout in milliseconds. A read exceeding the timeout returns an error to the MCP
     * client; the underlying route keeps running until it completes on its own.
     *
     * @asciidoclet
     */
    @WithDefault("20000")
    long resourceTimeout();

    /**
     * Per-prompt execution timeout in milliseconds. A prompt exceeding the timeout returns
     * an error to the MCP client; the underlying route keeps running until it completes.
     *
     * @asciidoclet
     */
    @WithDefault("20000")
    long promptTimeout();

    /**
     * Comma-separated origins allowed to call the MCP HTTP endpoints. Each entry is
     * an origin in the form {@code scheme://host[:port]}; a port of {@code *} matches
     * any valid port. When not set, only loopback origins are allowed. Requests
     * without an {@code Origin} header are always served; an unlisted origin is
     * rejected with HTTP 403. The configured list replaces the loopback defaults.
     * Invalid entries fail application startup.
     *
     * @asciidoclet
     */
    Optional<String> allowedOrigins();
}
