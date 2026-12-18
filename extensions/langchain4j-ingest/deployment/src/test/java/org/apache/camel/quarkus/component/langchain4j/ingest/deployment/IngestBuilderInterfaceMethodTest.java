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
package org.apache.camel.quarkus.component.langchain4j.ingest.deployment;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.quarkus.component.langchain4j.ingest.Ingest;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestPipeline;
import org.apache.camel.quarkus.component.langchain4j.ingest.Source;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * An {@code @Ingest} default method on an interface is outside the bean class hierarchy the ArC invoker targets, so
 * the build fails.
 */
class IngestBuilderInterfaceMethodTest {

    public interface PipelineDeclarations {
        @Ingest("interface-docs")
        default IngestPipeline docs() {
            return IngestPipeline.from(Source.file("target/interface-docs"));
        }
    }

    @ApplicationScoped
    public static class Pipelines implements PipelineDeclarations {
    }

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(PipelineDeclarations.class, Pipelines.class))
            .assertException(t -> ValidationTestSupport.assertFailure(t, "PipelineDeclarations#docs",
                    "must not be declared on an interface"));

    @Test
    void buildMustFail() {
        Assertions.fail("The build was expected to fail");
    }
}
