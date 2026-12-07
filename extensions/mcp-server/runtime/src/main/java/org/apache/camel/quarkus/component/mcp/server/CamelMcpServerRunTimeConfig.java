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
 * Runtime configuration of the Camel MCP server. Execution options are bridge-owned; the Origin allow-list is
 * enforced by this extension, see {@link CamelMcpServerConfig}.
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
     * Comma-separated list of origins allowed to call the MCP endpoint, such as `https://app.example.com` or
     * `http://localhost:*` (any port). Scheme and host are compared ignoring case, and a default port (`:80` for
     * http, `:443` for https) may be left out. A request without an `Origin` header is always served; a request whose
     * `Origin` is not allowed is rejected with HTTP 403. An entry that is not of the form `scheme://host[:port]`,
     * such as `*`, fails the startup. When not set, only loopback origins (localhost, 127.0.0.1 and ::1 on any port)
     * are allowed.
     *
     * @asciidoclet
     */
    Optional<String> allowedOrigins();
}
