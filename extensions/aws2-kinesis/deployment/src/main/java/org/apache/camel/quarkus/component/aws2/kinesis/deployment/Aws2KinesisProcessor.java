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
package org.apache.camel.quarkus.component.aws2.kinesis.deployment;

import java.util.stream.Stream;

import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.AdditionalApplicationArchiveMarkerBuildItem;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.RuntimeInitializedClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ServiceProviderBuildItem;
import org.apache.camel.quarkus.component.aws.commons.deployment.AwsExecutionInterceptors;
import org.jboss.logging.Logger;

class Aws2KinesisProcessor {

    private static final Logger LOG = Logger.getLogger(Aws2KinesisProcessor.class);
    private static final String FEATURE = "camel-aws2-kinesis";
    private static final String AWS_SDK_APPLICATION_ARCHIVE_MARKERS = "software/amazon/awssdk";
    private static final String GLOBAL_INTERCEPTOR_PATH = "software/amazon/awssdk/global/handlers/execution.interceptors";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    void runtimeInitializedClasses(BuildProducer<RuntimeInitializedClassBuildItem> runtimeInitializedClass) {
        Stream.of(
                "com.google.protobuf.JavaFeaturesProto",
                "software.amazon.awssdk.services.dynamodb.DynamoDbRetryPolicy",
                "software.amazon.kinesis.lifecycle.ShutdownTask")
                .map(RuntimeInitializedClassBuildItem::new)
                .forEach(runtimeInitializedClass::produce);
    }

    @BuildStep
    ServiceProviderBuildItem asyncHttpService() {
        // The KCL consumer creates DynamoDB and CloudWatch async clients without an explicit HTTP client
        return new ServiceProviderBuildItem(
                "software.amazon.awssdk.http.async.SdkAsyncHttpService",
                "software.amazon.awssdk.http.nio.netty.NettySdkAsyncHttpService");
    }

    @BuildStep
    void executionInterceptors(
            CombinedIndexBuildItem combinedIndex,
            BuildProducer<ReflectiveClassBuildItem> reflectiveClass,
            BuildProducer<NativeImageResourceBuildItem> resource) {
        resource.produce(new NativeImageResourceBuildItem(GLOBAL_INTERCEPTOR_PATH));
        reflectiveClass.produce(ReflectiveClassBuildItem
                .builder(AwsExecutionInterceptors.knownImplementations(combinedIndex.getIndex()))
                .build());
    }

    @BuildStep
    AdditionalApplicationArchiveMarkerBuildItem archiveMarkers() {
        // Indexes jars that ship execution.interceptors files, e.g. third-party tracing interceptors, so that their
        // interceptor implementations are registered for reflection
        return new AdditionalApplicationArchiveMarkerBuildItem(AWS_SDK_APPLICATION_ARCHIVE_MARKERS);
    }
}
