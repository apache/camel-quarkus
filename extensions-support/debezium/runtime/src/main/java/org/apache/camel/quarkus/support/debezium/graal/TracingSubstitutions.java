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
package org.apache.camel.quarkus.support.debezium.graal;

import java.util.function.BooleanSupplier;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import org.apache.kafka.connect.connector.ConnectRecord;

/**
 * The Debezium tracing transform is registered for reflection as a Transformation. Its tracing path references the
 * optional OpenTelemetry API.
 */
final class TracingSubstitutions {
}

@TargetClass(className = "io.debezium.transforms.tracing.ActivateTracingSpan", onlyWith = OpenTelemetryAbsent.class)
final class ActivateTracingSpanSubstitutions {
    @Substitute
    public ConnectRecord<?> apply(ConnectRecord<?> connectRecord) {
        throw new UnsupportedOperationException(
                "Debezium tracing requires the OpenTelemetry API (io.opentelemetry:opentelemetry-api) on the classpath");
    }
}

final class OpenTelemetryAbsent implements BooleanSupplier {
    @Override
    public boolean getAsBoolean() {
        try {
            Class.forName("io.opentelemetry.api.GlobalOpenTelemetry", false,
                    Thread.currentThread().getContextClassLoader());
            return false;
        } catch (ClassNotFoundException e) {
            return true;
        }
    }
}
