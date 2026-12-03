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
package org.apache.camel.quarkus.test.junit6.patterns;

import java.io.File;
import java.nio.file.Path;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import org.apache.camel.RoutesBuilder;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.quarkus.test.CamelQuarkusTestSupport;
import org.apache.camel.util.FileUtil;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static org.apache.camel.test.junit6.TestSupport.assertFileExists;
import static org.apache.camel.test.junit6.TestSupport.assertFileNotExists;

@QuarkusTest
@TestProfile(DumpRouteTest.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class DumpRouteTest extends CamelQuarkusTestSupport {
    private static final String DIAGRAM_FOLDER = "target/camel-route-diagram";
    private static final String DUMP_FOLDER = "target/camel-route-dump";
    private static final String ROUTE_ID = "dump-route";

    private static String contextName;

    private String format;

    @Override
    public String getDumpRoute() {
        return format;
    }

    @BeforeAll
    static void deleteFilesOfPreviousRuns() {
        FileUtil.removeDir(new File(DIAGRAM_FOLDER));
        FileUtil.removeDir(new File(DUMP_FOLDER));
    }

    // Runs before the diagram dump, to verify that the file name of the XML dump is not reused for the diagrams
    @Test
    @Order(1)
    void xml() {
        format = "xml";
    }

    @Test
    @Order(2)
    void png() {
        format = "png";
        contextName = context.getName();
    }

    @Test
    @Order(3)
    void disabled() {
        format = "false";
    }

    @AfterAll
    static void checkFilesCreatedAfterTests() {
        assertFileExists(Path.of(DUMP_FOLDER, "DumpRouteTest-xml.xml"));
        assertFileExists(Path.of(DIAGRAM_FOLDER, ROUTE_ID + ".png"));
        assertFileExists(Path.of(DIAGRAM_FOLDER, contextName + "-topology.png"));
        assertFileNotExists(Path.of(DUMP_FOLDER, "DumpRouteTest-disabled.false"));
    }

    @Override
    protected RoutesBuilder createRouteBuilder() {
        return new RouteBuilder() {
            @Override
            public void configure() {
                from("direct:dumpRoute").routeId(ROUTE_ID).to("mock:dumpRoute");
            }
        };
    }
}
