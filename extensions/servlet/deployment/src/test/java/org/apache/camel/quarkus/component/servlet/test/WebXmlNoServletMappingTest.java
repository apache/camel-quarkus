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
package org.apache.camel.quarkus.component.servlet.test;

import io.quarkus.test.QuarkusExtensionTest;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

public class WebXmlNoServletMappingTest {
    static final String WEB_XML = """
            <web-app>
                <servlet>
                  <servlet-name>my-servlet</servlet-name>
                  <servlet-class>org.apache.camel.component.servlet.CamelHttpTransportServlet</servlet-class>
                </servlet>
            </web-app>
            """;

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addAsResource(new StringAsset(WEB_XML), "META-INF/web.xml"))
            .assertException(throwable -> {
                Assertions.assertInstanceOf(IllegalStateException.class, throwable);
                Assertions.assertTrue(throwable.getMessage().startsWith("Map at least one servlet to a path"));
            });

    @Test
    public void buildFails() {
        Assertions.fail("The build should have failed");
    }
}
