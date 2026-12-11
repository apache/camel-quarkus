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

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CamelMcpServerRecorderTest {

    @Test
    void matchesNormalizedMcpPathsAndChildren() {
        List<String> paths = List.of("/api/mcp/");

        assertThat(CamelMcpServerRecorder.isMcpPath("/api/mcp", paths)).isTrue();
        assertThat(CamelMcpServerRecorder.isMcpPath("/api/mcp/sse", paths)).isTrue();
        assertThat(CamelMcpServerRecorder.isMcpPath("/api/mcp-extra", paths)).isFalse();
    }

    @Test
    void rootMcpServerMatchesItsEndpointsWithoutSelectingUnrelatedRoutes() {
        List<String> paths = List.of("/");

        assertThat(CamelMcpServerRecorder.isMcpPath("/", paths)).isTrue();
        assertThat(CamelMcpServerRecorder.isMcpPath("/sse", paths)).isTrue();
        assertThat(CamelMcpServerRecorder.isMcpPath("/messages/session-id", paths)).isTrue();
        assertThat(CamelMcpServerRecorder.isMcpPath("/health", paths)).isFalse();
        assertThat(CamelMcpServerRecorder.isMcpPath("/sse-status", paths)).isFalse();
        assertThat(CamelMcpServerRecorder.isMcpPath("/messages/session-id/history", paths)).isFalse();
    }

    @Test
    void wildcardPortMatchesValidPortsOnly() {
        List<String> origins = List.of("https://app.example.com:*");

        assertThat(CamelMcpServerRecorder.isAllowed("https://APP.EXAMPLE.COM:443", origins)).isTrue();
        assertThat(CamelMcpServerRecorder.isAllowed("https://app.example.com:8443", origins)).isTrue();
        assertThat(CamelMcpServerRecorder.isAllowed("https://app.example.com:invalid", origins)).isFalse();
        assertThat(CamelMcpServerRecorder.isAllowed("https://app.example.com:65536", origins)).isFalse();
    }
}
