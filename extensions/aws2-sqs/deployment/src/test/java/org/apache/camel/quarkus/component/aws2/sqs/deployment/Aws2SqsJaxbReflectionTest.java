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
package org.apache.camel.quarkus.component.aws2.sqs.deployment;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;

import io.quarkus.deployment.builditem.GeneratedResourceBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class Aws2SqsJaxbReflectionTest {

    private static final String REFLECTIVE_CLASSES_PROPERTY = "aws2-sqs.reflective.classes";
    private static final String ERROR_FLAGGED_HTTP_RESPONSE = "software.amazon.awssdk.services.s3.internal.crt.S3CrtResponseHandlerAdapter$ErrorFlaggedSdkHttpResponse";
    private static final String ERROR_FLAGGED_BUILDER = "software.amazon.awssdk.services.s3.internal.crt.S3CrtResponseHandlerAdapter$ErrorFlaggedBuilder";

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withEmptyApplication()
            .addBuildChainCustomizer(buildChainBuilder -> buildChainBuilder.addBuildStep(context -> {
                Set<String> classNames = new TreeSet<>();
                for (ReflectiveClassBuildItem item : context.consumeMulti(ReflectiveClassBuildItem.class)) {
                    classNames.addAll(item.getClassNames());
                }
                System.setProperty(REFLECTIVE_CLASSES_PROPERTY, String.join(",", classNames));
                context.produce(new GeneratedResourceBuildItem("aws2-sqs-reflective-classes.txt", new byte[0]));
            }).consumes(ReflectiveClassBuildItem.class).produces(GeneratedResourceBuildItem.class).build());

    @Test
    void s3CrtInternalClassesAreNotRegisteredForReflectionWithJaxb() {
        Set<String> reflectiveClasses = Set.copyOf(Arrays.asList(
                System.getProperty(REFLECTIVE_CLASSES_PROPERTY, "").split(",")));
        assertTrue(reflectiveClasses.contains(String.class.getCanonicalName()),
                "Reflective class registrations should have been captured");
        assertFalse(reflectiveClasses.contains(ERROR_FLAGGED_HTTP_RESPONSE),
                "S3 CRT internal class should not be registered for reflection: " + ERROR_FLAGGED_HTTP_RESPONSE);
        assertFalse(reflectiveClasses.contains(ERROR_FLAGGED_BUILDER),
                "S3 CRT internal class should not be registered for reflection: " + ERROR_FLAGGED_BUILDER);
        assertFalse(reflectiveClasses.contains("org.apache.camel.model.AggregateDefinition"),
                "Camel model classes should not be registered for reflection by quarkus-jaxb");
    }
}
