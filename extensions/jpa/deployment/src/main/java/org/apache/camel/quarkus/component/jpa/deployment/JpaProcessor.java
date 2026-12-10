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
package org.apache.camel.quarkus.component.jpa.deployment;

import java.util.List;
import java.util.Map;
import java.util.Set;

import io.quarkus.arc.deployment.AdditionalBeanBuildItem;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.BytecodeTransformerBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.RemovedResourceBuildItem;
import io.quarkus.gizmo.Gizmo;
import io.quarkus.hibernate.orm.deployment.PersistenceUnitDescriptorBuildItem;
import io.quarkus.maven.dependency.ArtifactKey;
import jakarta.persistence.EntityManagerFactory;
import org.apache.camel.component.jpa.JpaComponent;
import org.apache.camel.component.jpa.JpaEndpoint;
import org.apache.camel.component.jpa.JpaHelper;
import org.apache.camel.quarkus.component.jpa.CamelJpaProducer;
import org.apache.camel.quarkus.component.jpa.CamelJpaRecorder;
import org.apache.camel.quarkus.component.jpa.QuarkusTransactionStrategy;
import org.apache.camel.quarkus.core.deployment.spi.CamelBeanQualifierResolverBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.CamelRuntimeBeanBuildItem;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

class JpaProcessor {

    private static final String FEATURE = "camel-jpa";
    private static final String ENTITY_MANAGER = "jakarta/persistence/EntityManager";
    private static final String ENTITY_MANAGER_FACTORY = "jakarta/persistence/EntityManagerFactory";
    private static final String CREATE_DEFAULT_TRANSACTION_STRATEGY = "createDefaultTransactionStrategy";
    private static final String CREATE_DEFAULT_TRANSACTION_STRATEGY_DESCRIPTOR = "(Lorg/apache/camel/CamelContext;L"
            + ENTITY_MANAGER_FACTORY + ";)Lorg/apache/camel/component/jpa/TransactionStrategy;";
    private static final Map<String, String> ENTITY_MANAGER_QUERY_DESCRIPTORS = Map.of(
            "createQuery(Ljava/lang/String;)Ljakarta/persistence/Query;",
            "(Ljava/lang/String;)Ljakarta/persistence/StatementOrTypedQuery;",
            "createNamedQuery(Ljava/lang/String;)Ljakarta/persistence/Query;",
            "(Ljava/lang/String;)Ljakarta/persistence/StatementOrTypedQuery;",
            "createNativeQuery(Ljava/lang/String;)Ljakarta/persistence/Query;",
            "(Ljava/lang/String;)Ljakarta/persistence/StatementOrTypedQuery;",
            "createNativeQuery(Ljava/lang/String;Ljava/lang/Class;)Ljakarta/persistence/Query;",
            "(Ljava/lang/String;Ljava/lang/Class;)Ljakarta/persistence/TypedQuery;");
    private static final Set<String> JAKARTA_PERSISTENCE_3_CALLERS = Set.of(
            "org.apache.camel.component.jpa.JpaConsumer",
            "org.apache.camel.component.jpa.JpaEndpoint",
            "org.apache.camel.component.jpa.JpaHelper",
            "org.apache.camel.component.jpa.QueryBuilder$1",
            "org.apache.camel.component.jpa.QueryBuilder$2",
            "org.apache.camel.component.jpa.QueryBuilder$3",
            "org.apache.camel.component.jpa.QueryBuilder$4",
            "org.apache.camel.processor.idempotent.jpa.JpaMessageIdRepository",
            "org.apache.camel.processor.keyvalue.jpa.JpaKeyValueRepository");

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @Record(ExecutionTime.RUNTIME_INIT)
    @BuildStep
    void configureJpaComponentBean(
            BuildProducer<AdditionalBeanBuildItem> additionalBeans,
            BuildProducer<CamelRuntimeBeanBuildItem> camelRuntimeBean,
            CamelJpaRecorder recorder) {
        additionalBeans.produce(new AdditionalBeanBuildItem(CamelJpaProducer.class));

        camelRuntimeBean.produce(
                new CamelRuntimeBeanBuildItem(
                        "jpa",
                        JpaComponent.class.getName(),
                        recorder.createJpaComponent()));
    }

    @Record(ExecutionTime.STATIC_INIT)
    @BuildStep
    void registerPersistenceUnitCamelBeanQualifierResolver(
            List<PersistenceUnitDescriptorBuildItem> persistenceUnitDescriptors,
            BuildProducer<CamelBeanQualifierResolverBuildItem> camelBeanQualifierResolver,
            CamelJpaRecorder recorder) {
        // If there are multiple persistence unit configs, then users need to explicitly state which one to use
        // via their component / endpoint configuration. Otherwise if there is just 1, and it is not the default,
        // we can create a resolver for PersistenceUnitLiteral and make named PersistenceUnit autowiring work as expected
        if (persistenceUnitDescriptors.size() == 1) {
            PersistenceUnitDescriptorBuildItem persistenceUnitDescriptor = persistenceUnitDescriptors.get(0);
            if (!persistenceUnitDescriptor.getPersistenceUnitName().equals("<default>")) {
                CamelBeanQualifierResolverBuildItem beanQualifierResolver = new CamelBeanQualifierResolverBuildItem(
                        EntityManagerFactory.class,
                        recorder.createPersistenceUnitQualifierResolver(persistenceUnitDescriptor.getPersistenceUnitName()));
                camelBeanQualifierResolver.produce(beanQualifierResolver);
            }
        }
    }

    @BuildStep
    void removedResources(BuildProducer<RemovedResourceBuildItem> removedResources) {

        removedResources.produce(new RemovedResourceBuildItem(
                ArtifactKey.fromString("org.apache.camel:camel-jpa"),
                Set.of(
                        "org/apache/camel/component/jpa/DefaultTransactionStrategy.class")));
    }

    // TODO: Remove this and make it possible to override methods in JpaEndpoint
    // https://github.com/apache/camel-quarkus/issues/7369
    @BuildStep
    BytecodeTransformerBuildItem transformJpaEndpoint() {
        // Since spring-orm is not on the classpath, transform JpaEndpoint.createEntityManagerFactory
        // to avoid trying to create a local LocalEntityManagerFactoryBean and
        // suppress ClassNotFoundException when the component could not find a EntityManagerFactory to use.
        //
        // For example:
        //
        // protected EntityManagerFactory createEntityManagerFactory() {
        //     throw new IllegalStateException();
        // }
        return new BytecodeTransformerBuildItem.Builder()
                .setClassToTransform(JpaEndpoint.class.getName())
                .setCacheable(true)
                .setVisitorFunction((className, classVisitor) -> {
                    return new ClassVisitor(Gizmo.ASM_API_VERSION, classVisitor) {
                        @Override
                        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                String[] exceptions) {
                            MethodVisitor visitor = super.visitMethod(access, name, descriptor, signature, exceptions);

                            if (name.equals("createEntityManagerFactory")
                                    && descriptor.equals("()Ljakarta/persistence/EntityManagerFactory;")) {
                                return new MethodVisitor(Gizmo.ASM_API_VERSION, visitor) {
                                    @Override
                                    public void visitCode() {
                                        super.visitCode();
                                        visitor.visitTypeInsn(Opcodes.NEW, "java/lang/IllegalStateException");
                                        visitor.visitInsn(Opcodes.DUP);
                                        visitor.visitLdcInsn(
                                                "Cannot create EntityManagerFactory. Check quarkus.hibernate-orm configuration.");
                                        visitor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/IllegalStateException",
                                                "<init>", "(Ljava/lang/String;)V", false);
                                        visitor.visitInsn(Opcodes.ATHROW);
                                    }
                                };
                            }
                            return visitor;
                        }
                    };
                })
                .build();
    }

    // TODO: Remove this when camel-jpa is compiled against Jakarta Persistence 4
    // https://github.com/apache/camel-quarkus/issues/9357
    @BuildStep
    void transformJakartaPersistence3MethodCalls(BuildProducer<BytecodeTransformerBuildItem> transformers) {
        // camel-jpa is compiled against Jakarta Persistence 3.2. Rewrite method calls whose
        // descriptors no longer exist in Jakarta Persistence 4 so that they link to the new API
        for (String className : JAKARTA_PERSISTENCE_3_CALLERS) {
            transformers.produce(new BytecodeTransformerBuildItem.Builder()
                    .setClassToTransform(className)
                    .setCacheable(true)
                    .setVisitorFunction((name, classVisitor) -> new ClassVisitor(Gizmo.ASM_API_VERSION, classVisitor) {
                        @Override
                        public MethodVisitor visitMethod(int access, String methodName, String descriptor,
                                String signature, String[] exceptions) {
                            MethodVisitor visitor = super.visitMethod(access, methodName, descriptor, signature, exceptions);
                            return new MethodVisitor(Gizmo.ASM_API_VERSION, visitor) {
                                @Override
                                public void visitMethodInsn(int opcode, String owner, String name, String desc,
                                        boolean isInterface) {
                                    if (owner.equals(ENTITY_MANAGER_FACTORY)
                                            && name.equals("createEntityManager")
                                            && desc.equals("()Ljakarta/persistence/EntityManager;")) {
                                        // createEntityManager() -> createEntityManager(new EntityManager.CreationOption[0])
                                        super.visitInsn(Opcodes.ICONST_0);
                                        super.visitTypeInsn(Opcodes.ANEWARRAY,
                                                "jakarta/persistence/EntityManager$CreationOption");
                                        super.visitMethodInsn(opcode, owner, name,
                                                "([Ljakarta/persistence/EntityManager$CreationOption;)Ljakarta/persistence/EntityManager;",
                                                isInterface);
                                        return;
                                    }

                                    if (owner.equals(ENTITY_MANAGER)) {
                                        // Query creation methods now return subtypes of Query
                                        String newDesc = ENTITY_MANAGER_QUERY_DESCRIPTORS.get(name + desc);
                                        if (newDesc != null) {
                                            super.visitMethodInsn(opcode, owner, name, newDesc, isInterface);
                                            return;
                                        }
                                    }

                                    super.visitMethodInsn(opcode, owner, name, desc, isInterface);
                                }
                            };
                        }
                    })
                    .build());
        }
    }

    // TODO: Remove this when camel-jpa can resolve the default TransactionStrategy without bytecode transformation
    // https://github.com/apache/camel-quarkus/issues/9677
    @BuildStep
    BytecodeTransformerBuildItem transformJpaHelper() {
        // spring-orm is not on the classpath, so replace the Spring based DefaultTransactionStrategy that
        // JpaHelper.createDefaultTransactionStrategy creates when no TransactionStrategy is configured or autowired.
        // JpaComponent, JpaEndpoint, JpaMessageIdRepository and JpaKeyValueRepository all fall back to it
        //
        // private static TransactionStrategy createDefaultTransactionStrategy(CamelContext c, EntityManagerFactory emf) {
        //     return new QuarkusTransactionStrategy();
        // }
        return new BytecodeTransformerBuildItem.Builder()
                .setClassToTransform(JpaHelper.class.getName())
                .setCacheable(true)
                .setVisitorFunction((className, classVisitor) -> new ClassVisitor(Gizmo.ASM_API_VERSION, classVisitor) {
                    private boolean transformed;

                    @Override
                    public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                            String[] exceptions) {
                        MethodVisitor visitor = super.visitMethod(access, name, descriptor, signature, exceptions);
                        if ((access & Opcodes.ACC_STATIC) != 0
                                && name.equals(CREATE_DEFAULT_TRANSACTION_STRATEGY)
                                && descriptor.equals(CREATE_DEFAULT_TRANSACTION_STRATEGY_DESCRIPTOR)) {
                            transformed = true;
                            String strategy = QuarkusTransactionStrategy.class.getName().replace('.', '/');
                            visitor.visitCode();
                            visitor.visitTypeInsn(Opcodes.NEW, strategy);
                            visitor.visitInsn(Opcodes.DUP);
                            visitor.visitMethodInsn(Opcodes.INVOKESPECIAL, strategy, "<init>", "()V", false);
                            visitor.visitInsn(Opcodes.ARETURN);
                            visitor.visitMaxs(2, 2);
                            visitor.visitEnd();
                            // Drop the original method body
                            return null;
                        }
                        return visitor;
                    }

                    @Override
                    public void visitEnd() {
                        if (!transformed) {
                            throw new IllegalStateException("Failed to transform " + className + ": method static "
                                    + CREATE_DEFAULT_TRANSACTION_STRATEGY + CREATE_DEFAULT_TRANSACTION_STRATEGY_DESCRIPTOR
                                    + " not found. It may have been renamed or its signature changed in camel-jpa");
                        }
                        super.visitEnd();
                    }
                })
                .build();
    }
}
