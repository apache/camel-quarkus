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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CamelMcpServerOriginMatcherTest {

    @Test
    void unnamedDefaultServerPropertiesAreNotDetectedAsNamedServers() {
        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.http.root-path")).isNull();

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.http.dns-rebinding-check.enabled")).isNull();

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.tracing.enabled")).isNull();

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.tools.name-pattern")).isNull();

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.auto-ping-interval")).isNull();
    }

    @Test
    void namedServerIsResolvedFromNonHttpConfigurationProperties() {
        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.other.tracing.enabled")).isEqualTo("other");

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.other.traffic-logging.enabled")).isEqualTo("other");
    }

    @Test
    void namedServerHttpPropertiesAreResolved() {
        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.other.http.root-path")).isEqualTo("other");

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.other.http.enabled")).isEqualTo("other");
    }

    @Test
    void namedServerScalarPropertiesAreResolved() {
        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.other.auto-ping-interval")).isEqualTo("other");

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.other.supported-protocol-versions")).isEqualTo("other");
    }

    @Test
    void quotedAndReservedServerNamesAreResolved() {
        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.\\\"other.server\\\".tracing.enabled")).isEqualTo("other.server");

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.http.tracing.enabled")).isEqualTo("http");
    }

    @Test
    void unrelatedAndMalformedPropertiesAreIgnored() {
        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(null)).isNull();

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "quarkus.mcp.server.other.unknown-property.value")).isNull();

        assertThat(CamelMcpServerOriginFilter.extractNamedServerName(
                "unrelated.property")).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "http://localhost:3000",
            "https://localhost:3000",
            "http://127.0.0.1:3000",
            "https://127.0.0.1:3000",
            "http://[::1]:3000",
            "https://[::1]:3000",
            "http://localhost",
            "https://[::1]"
    })
    void missingConfigurationAllowsLoopbackOriginsOnly(String origin) {
        assertThat(new CamelMcpServerOriginMatcher(null).isAllowed(origin)).isTrue();
        assertThat(new CamelMcpServerOriginMatcher(" ").isAllowed(origin)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://example.com",
            "http://192.168.1.10:3000",
            "https://127.0.0.2:3000",
            "https://localhost.example.com",
            "null",
            "file://localhost"
    })
    void defaultConfigurationRejectsNonLoopbackOrigins(String origin) {
        assertThat(new CamelMcpServerOriginMatcher(null).isAllowed(origin)).isFalse();
    }

    @Test
    void missingOrBlankOriginHeaderIsAlwaysAllowed() {
        CamelMcpServerOriginMatcher matcher = new CamelMcpServerOriginMatcher("https://app.example.com");

        assertThat(matcher.isAllowed(null)).isTrue();
        assertThat(matcher.isAllowed("")).isTrue();
        assertThat(matcher.isAllowed("   ")).isTrue();
    }

    @Test
    void configuredOriginsAreTrimmedAndNormalized() {
        CamelMcpServerOriginMatcher matcher = new CamelMcpServerOriginMatcher(
                " https://App.Example.com:443/ ,, HTTP://Tools.Example.com:8080 ");

        assertThat(matcher.isAllowed("HTTPS://APP.EXAMPLE.COM")).isTrue();
        assertThat(matcher.isAllowed("http://tools.example.com:08080")).isTrue();
        assertThat(matcher.isAllowed("https://other.example.com")).isFalse();
    }

    @Test
    void configuredListReplacesLoopbackDefaults() {
        CamelMcpServerOriginMatcher matcher = new CamelMcpServerOriginMatcher("https://app.example.com");

        assertThat(matcher.isAllowed("https://app.example.com")).isTrue();
        assertThat(matcher.isAllowed("http://localhost:6274")).isFalse();
        assertThat(matcher.isAllowed("http://127.0.0.1:6274")).isFalse();
    }

    @Test
    void commaOnlyConfigurationMeansNoOriginIsAllowListed() {
        CamelMcpServerOriginMatcher matcher = new CamelMcpServerOriginMatcher(" , , ");

        assertThat(matcher.isAllowed(null)).isTrue();
        assertThat(matcher.isAllowed("https://app.example.com")).isFalse();
        assertThat(matcher.isAllowed("http://localhost:6274")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://localhost",
            "http://localhost:1",
            "http://localhost:65535",
            "http://localhost:08080"
    })
    void wildcardPortMatchesAnyValidPortAndThePortlessOrigin(String actual) {
        assertThat(new CamelMcpServerOriginMatcher("http://localhost:*").isAllowed(actual)).isTrue();
    }

    @Test
    void wildcardPortSupportsBracketedIpv6Loopback() {
        assertThat(new CamelMcpServerOriginMatcher("http://[::1]:*")
                .isAllowed("http://[::1]:3000")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://localhost:0",
            "http://localhost:65536",
            "http://localhost:abc",
            "http://localhost:",
            "http://localhost:123456",
            "http://localhost:80/path",
            "http://localhost.evil:8080"
    })
    void wildcardPortRejectsInvalidPortsAndDifferentHosts(String origin) {
        assertThat(new CamelMcpServerOriginMatcher("http://localhost:*").isAllowed(origin)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "*",
            "localhost:8080",
            "https://app.example.com/path",
            "https://*.example.com",
            "https://app.example.com:",
            "https://app.example.com:70000",
            "https://user@app.example.com",
            "https://app example.com"
    })
    void invalidConfigurationFailsImmediately(String configuredOrigins) {
        assertThatThrownBy(() -> new CamelMcpServerOriginMatcher(configuredOrigins))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void malformedIncomingOriginDoesNotMatchConfiguredOrigin() {
        CamelMcpServerOriginMatcher matcher = new CamelMcpServerOriginMatcher("https://app.example.com");

        assertThat(matcher.isAllowed("not-an-origin")).isFalse();
        assertThat(matcher.isAllowed("https://app.example.com/path")).isFalse();
        assertThat(matcher.isAllowed("*")).isFalse();
    }
}
