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
package org.apache.camel.quarkus.component.spring.rabbitmq.deployment;

import java.util.LinkedHashSet;
import java.util.Set;

import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.impl.ChannelN;
import com.rabbitmq.client.impl.recovery.AutorecoveringChannel;
import io.quarkus.bootstrap.classloading.QuarkusClassLoader;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageProxyDefinitionBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.RuntimeInitializedClassBuildItem;
import org.springframework.amqp.rabbit.connection.AbstractConnectionFactory;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ChannelProxy;
import org.springframework.amqp.rabbit.connection.PublisherCallbackChannel;
import org.springframework.aop.SpringProxy;
import org.springframework.aop.framework.Advised;

class SpringRabbitmqProcessor {

    private static final String FEATURE = "camel-spring-rabbitmq";
    private static final String DECORATING_PROXY = "org.springframework.core.DecoratingProxy";
    private static final String COMMONS_POOL2_DEFAULT_EVICTION_POLICY = "org.apache.commons.pool2.impl.DefaultEvictionPolicy";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    void initProxies(BuildProducer<NativeImageProxyDefinitionBuildItem> proxies) {
        proxies.produce(new NativeImageProxyDefinitionBuildItem(ChannelProxy.class.getCanonicalName()));
        // Used by CachingConnectionFactory when publisher confirms (CORRELATED) or publisher returns are enabled
        proxies.produce(new NativeImageProxyDefinitionBuildItem(ChannelProxy.class.getCanonicalName(),
                PublisherCallbackChannel.class.getCanonicalName()));
        proxies.produce(new NativeImageProxyDefinitionBuildItem(
                "org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer$ContainerDelegate",
                SpringProxy.class.getCanonicalName(), Advised.class.getCanonicalName(),
                /* Quarkus build time container cannot load DecoratingProxy via DecoratingProxy.class
                 * although it is present in camel-quarkus-support-spring-core that we depend on here.
                 * It works well with string though */
                DECORATING_PROXY));

        // Used by PooledChannelConnectionFactory and ThreadChannelConnectionFactory, which wrap the target channel
        // in a Spring AOP proxy. Its interfaces depend on the channel class, which depends on whether
        // automatic recovery is enabled on the RabbitMQ ConnectionFactory
        proxies.produce(new NativeImageProxyDefinitionBuildItem(channelAopProxyInterfaces(ChannelN.class)));
        proxies.produce(new NativeImageProxyDefinitionBuildItem(channelAopProxyInterfaces(AutorecoveringChannel.class)));
    }

    /**
     * Computes the proxy interfaces in the same order as Spring AOP does for {@code new ProxyFactory(channel)},
     * {@code addInterface(ChannelProxy.class)} and {@code getProxy()}: the interfaces implemented by the channel class
     * and its superclasses, then {@link ChannelProxy}, then the interfaces added by {@code JdkDynamicAopProxy}.
     */
    private static String[] channelAopProxyInterfaces(Class<?> channelClass) {
        Set<String> interfaces = new LinkedHashSet<>();
        for (Class<?> current = channelClass; current != null; current = current.getSuperclass()) {
            for (Class<?> ifc : current.getInterfaces()) {
                interfaces.add(ifc.getName());
            }
        }
        interfaces.add(ChannelProxy.class.getName());
        interfaces.add(SpringProxy.class.getName());
        interfaces.add(Advised.class.getName());
        interfaces.add(DECORATING_PROXY);
        return interfaces.toArray(new String[0]);
    }

    @BuildStep
    void runtimeInitializedClasses(BuildProducer<RuntimeInitializedClassBuildItem> runtimeInitializedClasses) {
        // The Netty frame handler is not used by default (blocking IO), but it becomes reachable
        // when com.rabbitmq.client.ConnectionFactory is registered for reflection.
        // Its static Netty ByteBuf must not end up in the image heap.
        runtimeInitializedClasses
                .produce(new RuntimeInitializedClassBuildItem("com.rabbitmq.client.impl.NettyFrameHandlerFactory"));
        runtimeInitializedClasses.produce(
                new RuntimeInitializedClassBuildItem("com.rabbitmq.client.impl.NettyFrameHandlerFactory$NettyFrameHandler"));
    }

    @BuildStep
    ReflectiveClassBuildItem reflectiveClasses() {
        // Allow configuring the connection factory as a bean through camel.beans properties,
        // e.g. camel.beans.connectionFactory.rabbitConnectionFactory.host
        return ReflectiveClassBuildItem.builder(
                CachingConnectionFactory.class,
                AbstractConnectionFactory.class,
                ConnectionFactory.class)
                .methods()
                .build();
    }

    @BuildStep
    void registerCommonsPool2EvictionPolicy(BuildProducer<ReflectiveClassBuildItem> reflectiveClass) {
        // PooledChannelConnectionFactory requires the optional commons-pool2 dependency,
        // which instantiates its default eviction policy reflectively
        if (QuarkusClassLoader.isClassPresentAtRuntime(COMMONS_POOL2_DEFAULT_EVICTION_POLICY)) {
            reflectiveClass.produce(ReflectiveClassBuildItem.builder(COMMONS_POOL2_DEFAULT_EVICTION_POLICY).build());
        }
    }
}
