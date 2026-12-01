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
package org.apache.camel.quarkus.component.aws.commons.deployment;

import io.quarkus.bootstrap.classloading.QuarkusClassLoader;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;

/**
 * Lists the AWS SDK {@code ExecutionInterceptor} implementations to register for reflection.
 * <p>
 * {@code software.amazon.awssdk.crt:aws-crt} is optional. The CRT-based clients (e.g. the S3 CRT async client) install
 * their own interceptors programmatically, and those reference aws-crt types. Registering them for reflection when
 * aws-crt is not on the classpath makes them reachable and fails the native build with {@code NoClassDefFoundError}.
 */
public final class AwsExecutionInterceptors {

    private static final DotName EXECUTION_INTERCEPTOR = DotName
            .createSimple("software.amazon.awssdk.core.interceptor.ExecutionInterceptor");
    private static final String AWS_CRT_CLASS = "software.amazon.awssdk.crt.CRT";
    private static final String AWS_SDK_PACKAGE_PREFIX = "software.amazon.awssdk.";
    private static final String CRT_INTERNAL_PACKAGE_MARKER = ".internal.crt.";

    private AwsExecutionInterceptors() {
    }

    public static String[] knownImplementations(IndexView index) {
        boolean awsCrtPresent = QuarkusClassLoader.isClassPresentAtRuntime(AWS_CRT_CLASS);
        return index.getAllKnownImplementations(EXECUTION_INTERCEPTOR)
                .stream()
                .map(c -> c.name().toString())
                .filter(name -> awsCrtPresent || !isAwsSdkCrtInternal(name))
                .toArray(String[]::new);
    }

    private static boolean isAwsSdkCrtInternal(String className) {
        return className.startsWith(AWS_SDK_PACKAGE_PREFIX) && className.contains(CRT_INTERNAL_PACKAGE_MARKER);
    }
}
