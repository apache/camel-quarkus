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
package org.apache.camel.quarkus.component.google.storage.graal;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import io.opentelemetry.api.common.AttributeKey;

/**
 * The default resource attributes filter in exporter-metrics references io.opentelemetry.semconv.ResourceAttributes,
 * which no longer exists in the opentelemetry-semconv version managed by the Quarkus BOM.
 *
 * TODO: Remove when libraries-bom ships exporter-metrics >= 0.35.0 -
 * https://github.com/apache/camel-quarkus/issues/9638
 */
@TargetClass(className = "com.google.cloud.opentelemetry.metric.MetricConfiguration")
final class MetricConfigurationSubstitutions {

    @Substitute
    private static boolean lambda$static$1(AttributeKey<?> attributeKey) {
        return (ServiceAttributeKeys.SERVICE_NAME.equals(attributeKey)
                || ServiceAttributeKeys.SERVICE_NAMESPACE.equals(attributeKey)
                || ServiceAttributeKeys.SERVICE_INSTANCE_ID.equals(attributeKey))
                && !attributeKey.getKey().isEmpty();
    }
}

final class ServiceAttributeKeys {
    static final AttributeKey<String> SERVICE_NAME = AttributeKey.stringKey("service.name");
    static final AttributeKey<String> SERVICE_NAMESPACE = AttributeKey.stringKey("service.namespace");
    static final AttributeKey<String> SERVICE_INSTANCE_ID = AttributeKey.stringKey("service.instance.id");

    private ServiceAttributeKeys() {
    }
}
