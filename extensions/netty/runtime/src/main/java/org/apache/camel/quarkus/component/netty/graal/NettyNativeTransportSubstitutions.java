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
package org.apache.camel.quarkus.component.netty.graal;

import java.util.concurrent.ThreadFactory;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import io.netty.channel.Channel;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.ServerChannel;

/**
 * The Netty native transports (epoll, kqueue) are not supported in native mode. Camel Quarkus already forces
 * {@code NettyServerBootstrapConfiguration.isNativeTransport()} to {@code false} and the pool builders to NIO, so the
 * methods below are never reached at runtime. They must still be substituted because
 * {@code netty-transport-classes-epoll} and {@code netty-transport-classes-kqueue} are optional dependencies of
 * {@code camel-netty} and are absent from the classpath. Quarkus builds the image with {@code --link-at-build-time},
 * under which the class constants of the absent transports are build time errors instead of the
 * {@link LinkageError} that {@code NettyNativeTransport} catches on the JVM.
 */
@TargetClass(className = "org.apache.camel.component.netty.NettyNativeTransport")
final class NettyNativeTransportSubstitutions {

    @Substitute
    static boolean isAvailable() {
        return false;
    }

    @Substitute
    static boolean isKQueueAvailable() {
        return false;
    }

    @Substitute
    static boolean isEpollAvailable() {
        return false;
    }

    @Substitute
    static EventLoopGroup newEventLoopGroup(int count, ThreadFactory threadFactory) {
        throw new UnsupportedOperationException("The Netty native transports are not supported in native mode");
    }

    @Substitute
    static Class<? extends Channel> socketChannel() {
        throw new UnsupportedOperationException("The Netty native transports are not supported in native mode");
    }

    @Substitute
    static Class<? extends ServerChannel> serverSocketChannel() {
        throw new UnsupportedOperationException("The Netty native transports are not supported in native mode");
    }

    @Substitute
    static Class<? extends Channel> datagramChannel() {
        throw new UnsupportedOperationException("The Netty native transports are not supported in native mode");
    }

    @Substitute
    static Class<? extends Channel> domainSocketChannel() {
        throw new UnsupportedOperationException("The Netty native transports are not supported in native mode");
    }

    @Substitute
    static Class<? extends ServerChannel> serverDomainSocketChannel() {
        throw new UnsupportedOperationException("The Netty native transports are not supported in native mode");
    }

    private NettyNativeTransportSubstitutions() {
    }
}
