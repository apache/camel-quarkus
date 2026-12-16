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
package org.apache.camel.quarkus.component.mybatis.runtime;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.hosted.RuntimeProxyCreation;
import org.graalvm.nativeimage.hosted.RuntimeReflection;

/**
 * Registers the MyBatis mapper interfaces listed in {@link #MAPPERS_RESOURCE} for proxy creation, and registers both
 * the interfaces and their proxy classes for reflection. Camel bean binding introspects and invokes the methods of the
 * proxy class itself, whose name is only known once the proxy class is defined.
 */
public class MyBatisMapperProxyFeature implements Feature {
    public static final String MAPPERS_RESOURCE = "META-INF/camel-quarkus-mybatis/mappers";

    @Override
    public void beforeAnalysis(BeforeAnalysisAccess access) {
        for (String name : readMapperNames(access.getApplicationClassLoader())) {
            Class<?> mapper = access.findClassByName(name);
            if (mapper == null) {
                continue;
            }
            RuntimeProxyCreation.register(mapper);
            RuntimeReflection.register(mapper);
            RuntimeReflection.register(mapper.getMethods());

            Class<?> proxy = Proxy.getProxyClass(mapper.getClassLoader(), mapper);
            RuntimeReflection.register(proxy);
            RuntimeReflection.register(proxy.getMethods());
        }
    }

    private static List<String> readMapperNames(ClassLoader classLoader) {
        try (InputStream stream = classLoader.getResourceAsStream(MAPPERS_RESOURCE)) {
            if (stream == null) {
                return List.of();
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                return reader.lines().map(String::trim).filter(line -> !line.isEmpty()).toList();
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to read " + MAPPERS_RESOURCE, e);
        }
    }
}
