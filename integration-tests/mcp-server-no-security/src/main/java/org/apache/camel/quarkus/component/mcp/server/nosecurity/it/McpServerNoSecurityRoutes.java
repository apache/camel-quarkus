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
package org.apache.camel.quarkus.component.mcp.server.nosecurity.it;

import java.security.Principal;
import java.util.Collection;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.mcp.server.McpToolCallContext;

@ApplicationScoped
/** Test-only fixture; it must not be used as a production security profile. */
public class McpServerNoSecurityRoutes extends RouteBuilder {

    @Override
    public void configure() {
        from("ai-tool:whoami?tags=conformance&description=Return the caller principal")
                .process(exchange -> {
                    Principal principal = exchange.getProperty(
                            McpToolCallContext.SECURITY_PRINCIPAL_PROPERTY, Principal.class);
                    String principalName = exchange.getProperty(
                            McpToolCallContext.SECURITY_PRINCIPAL_NAME_PROPERTY, String.class);
                    Collection<?> roles = exchange.getProperty(
                            McpToolCallContext.SECURITY_PRINCIPAL_ROLES_PROPERTY, Collection.class);
                    String subject = exchange.getProperty(
                            McpToolCallContext.OAUTH_SUBJECT_PROPERTY, String.class);
                    Collection<?> scopes = exchange.getProperty(
                            McpToolCallContext.OAUTH_SCOPES_PROPERTY, Collection.class);
                    Map<?, ?> claims = exchange.getProperty(
                            McpToolCallContext.OAUTH_CLAIMS_PROPERTY, Map.class);
                    boolean identityPresent = principal != null || principalName != null
                            || (roles != null && !roles.isEmpty()) || subject != null
                            || (scopes != null && !scopes.isEmpty())
                            || (claims != null && !claims.isEmpty());
                    exchange.getMessage().setBody(
                            (principal == null ? "anonymous" : principal.getName())
                                    + "|" + identityPresent);
                });
    }
}
