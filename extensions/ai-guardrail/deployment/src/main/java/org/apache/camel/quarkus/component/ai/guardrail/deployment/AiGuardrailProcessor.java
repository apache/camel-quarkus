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
package org.apache.camel.quarkus.component.ai.guardrail.deployment;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

import io.quarkus.arc.deployment.AdditionalBeanBuildItem;
import io.quarkus.arc.deployment.ValidationPhaseBuildItem.ValidationErrorBuildItem;
import io.quarkus.bootstrap.classloading.QuarkusClassLoader;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.AdditionalIndexedClassesBuildItem;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.runtime.configuration.ConfigurationException;
import org.apache.camel.component.ai.guardrail.AiGuardrailRegistry;
import org.apache.camel.quarkus.component.ai.guardrail.AiGuardrailRecorder;
import org.apache.camel.quarkus.component.ai.guardrail.CamelGuardrails;
import org.apache.camel.quarkus.component.ai.guardrail.CamelInputGuardrail;
import org.apache.camel.quarkus.component.ai.guardrail.CamelOutputGuardrail;
import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;
import org.jboss.jandex.MethodInfo;
import org.jboss.jandex.Type;

class AiGuardrailProcessor {

    private static final String FEATURE = "camel-ai-guardrail";
    private static final DotName CAMEL_GUARDRAILS = DotName.createSimple(CamelGuardrails.class);
    private static final DotName REGISTER_AI_SERVICE = DotName.createSimple("io.quarkiverse.langchain4j.RegisterAiService");
    private static final DotName INPUT_GUARDRAILS = DotName.createSimple("dev.langchain4j.service.guardrail.InputGuardrails");
    private static final DotName OUTPUT_GUARDRAILS = DotName
            .createSimple("dev.langchain4j.service.guardrail.OutputGuardrails");
    private static final List<DotName> GUARDRAILS_ANNOTATIONS = List.of(INPUT_GUARDRAILS, OUTPUT_GUARDRAILS);
    private static final Set<DotName> CAMEL_GUARDRAIL_BEANS = Set.of(
            DotName.createSimple(CamelInputGuardrail.class),
            DotName.createSimple(CamelOutputGuardrail.class));

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    /**
     * Fails the build on a {@code @CamelGuardrails} that would leave an AI service unguarded or that has no effect, and
     * on a Camel guardrail without a tag, which would reject every call. Runs also without Quarkus LangChain4j: then
     * no interface is an AI service and any use of the annotation fails.
     */
    @BuildStep
    void validateCamelGuardrails(CombinedIndexBuildItem combinedIndex, BuildProducer<ValidationErrorBuildItem> errors) {
        IndexView index = combinedIndex.getIndex();
        Set<DotName> usingCamelGuardrails = classesUsingCamelGuardrails(index);

        for (AnnotationInstance annotation : index.getAnnotations(CAMEL_GUARDRAILS)) {
            ClassInfo target = annotation.target().asClass();
            if (annotation.value() == null || annotation.value().asString().isBlank()) {
                errors.produce(error("@CamelGuardrails on " + target.name() + " has no tag. Give it the tag of the "
                        + "ai-guardrail routes to run."));
            } else if (annotation.value().asString().contains(",")) {
                errors.produce(error("@CamelGuardrails on " + target.name() + " has a comma in its tag: give it one "
                        + "tag, as Camel splits the tags of a route on commas."));
            } else if (!target.isInterface() || !target.hasDeclaredAnnotation(REGISTER_AI_SERVICE)) {
                errors.produce(error("@CamelGuardrails on " + target.name() + " has no effect: it only applies to "
                        + "Quarkus LangChain4j @RegisterAiService interfaces."));
            } else if (!usingCamelGuardrails.contains(target.name())) {
                errors.produce(error("@CamelGuardrails on " + target.name() + " has no effect: add "
                        + "@InputGuardrails(CamelInputGuardrail.class) and/or "
                        + "@OutputGuardrails(CamelOutputGuardrail.class) to the AI service."));
            } else {
                validateInheritedMethods(target, INPUT_GUARDRAILS, DotName.createSimple(CamelInputGuardrail.class), index,
                        errors);
                validateInheritedMethods(target, OUTPUT_GUARDRAILS, DotName.createSimple(CamelOutputGuardrail.class),
                        index, errors);
            }
        }

        for (DotName name : usingCamelGuardrails) {
            ClassInfo service = index.getClassByName(name);
            if (service == null || !service.hasDeclaredAnnotation(CAMEL_GUARDRAILS)) {
                errors.produce(error("CamelInputGuardrail or CamelOutputGuardrail is used on " + name
                        + " without @CamelGuardrails: add @CamelGuardrails(\"<tag>\") to the AI service."));
            }
        }
    }

    /**
     * Quarkus LangChain4j reads the guardrail classes of an AI service from the combined index.
     */
    @BuildStep(onlyIf = QuarkusLangchain4jPresent.class)
    AdditionalIndexedClassesBuildItem indexCamelGuardrails() {
        return new AdditionalIndexedClassesBuildItem(CamelInputGuardrail.class.getName(),
                CamelOutputGuardrail.class.getName());
    }

    @BuildStep(onlyIf = QuarkusLangchain4jPresent.class)
    AdditionalBeanBuildItem registerCamelGuardrails() {
        return AdditionalBeanBuildItem.builder()
                .addBeanClasses(CamelInputGuardrail.class, CamelOutputGuardrail.class)
                // quarkus-langchain4j already keeps guardrails used by AI service methods; kept as a safeguard
                .setUnremovable()
                .build();
    }

    /**
     * Quarkus LangChain4j loads the guardrail classes of an AI service with {@code Class.forName}.
     */
    @BuildStep(onlyIf = QuarkusLangchain4jPresent.class)
    ReflectiveClassBuildItem registerCamelGuardrailsForReflection() {
        return ReflectiveClassBuildItem.builder(CamelInputGuardrail.class, CamelOutputGuardrail.class)
                .constructors(false)
                .build();
    }

    /**
     * The {@code guardrailTags} option of {@code langchain4j-agent} checks that camel-ai-guardrail is present by loading
     * this class by name.
     */
    @BuildStep
    ReflectiveClassBuildItem registerAiGuardrailRegistryForClassLookup() {
        return ReflectiveClassBuildItem.builder(AiGuardrailRegistry.class).constructors(false).build();
    }

    @BuildStep(onlyIf = QuarkusLangchain4jPresent.class)
    @Record(ExecutionTime.STATIC_INIT)
    void recordCamelGuardrailTags(CombinedIndexBuildItem combinedIndex, AiGuardrailRecorder recorder) {
        Map<String, String> tags = new HashMap<>();
        for (AnnotationInstance annotation : combinedIndex.getIndex().getAnnotations(CAMEL_GUARDRAILS)) {
            // a blank tag fails validateCamelGuardrails
            if (annotation.value() != null && !annotation.value().asString().isBlank()) {
                tags.put(annotation.target().asClass().name().toString(), annotation.value().asString().trim());
            }
        }
        recorder.setCamelGuardrailTags(tags);
    }

    /**
     * The classes whose {@code @InputGuardrails} or {@code @OutputGuardrails}, on the class or on a method, list
     * {@link CamelInputGuardrail} or {@link CamelOutputGuardrail}, directly or inherited from a parent interface.
     */
    private static Set<DotName> classesUsingCamelGuardrails(IndexView index) {
        Set<DotName> result = new HashSet<>();
        for (DotName guardrails : GUARDRAILS_ANNOTATIONS) {
            Collection<AnnotationInstance> annotations = index.getAnnotations(guardrails);
            for (AnnotationInstance annotation : annotations) {
                if (annotation.value() == null) {
                    continue;
                }
                for (Type type : annotation.value().asClassArray()) {
                    if (CAMEL_GUARDRAIL_BEANS.contains(type.name())) {
                        AnnotationTarget target = annotation.target();
                        ClassInfo declaring = target.kind() == AnnotationTarget.Kind.METHOD
                                ? target.asMethod().declaringClass()
                                : target.asClass();
                        result.addAll(guardedAiServices(declaring, index));
                    }
                }
            }
        }
        return result;
    }

    /**
     * The AI services that the guardrails of the class apply to: the class itself and the AI services extending it,
     * as they inherit its methods with their guardrails.
     */
    private static Set<DotName> guardedAiServices(ClassInfo declaring, IndexView index) {
        Set<DotName> aiServices = new HashSet<>();
        if (declaring.isInterface()) {
            if (declaring.hasDeclaredAnnotation(REGISTER_AI_SERVICE)) {
                aiServices.add(declaring.name());
            }
            for (ClassInfo sub : index.getAllKnownSubinterfaces(declaring.name())) {
                if (sub.hasDeclaredAnnotation(REGISTER_AI_SERVICE)) {
                    aiServices.add(sub.name());
                }
            }
        }
        return aiServices.isEmpty() ? Set.of(declaring.name()) : aiServices;
    }

    /**
     * Quarkus LangChain4j takes the guardrails of a method without its own from the interface declaring it, not from
     * the AI service. So a method of a parent interface would run without the Camel guardrail of the AI service:
     * fail the build for it.
     */
    private static void validateInheritedMethods(ClassInfo aiService, DotName guardrails, DotName camelGuardrail,
            IndexView index, BuildProducer<ValidationErrorBuildItem> errors) {
        if (!lists(aiService.declaredAnnotation(guardrails), camelGuardrail)) {
            return;
        }
        Set<String> seen = new HashSet<>();
        aiService.methods().forEach(m -> seen.add(signature(m)));
        List<DotName> parents = new ArrayList<>(aiService.interfaceNames());
        Set<DotName> visited = new HashSet<>();
        while (!parents.isEmpty()) {
            ClassInfo parent = index.getClassByName(parents.remove(0));
            if (parent == null || !visited.add(parent.name())) {
                continue;
            }
            for (MethodInfo method : parent.methods()) {
                if (!Modifier.isAbstract(method.flags()) || !seen.add(signature(method))) {
                    continue;
                }
                if (method.annotation(guardrails) == null
                        && !lists(parent.declaredAnnotation(guardrails), camelGuardrail)) {
                    errors.produce(error("Method " + method.name() + " of " + parent.name() + " runs without the @"
                            + guardrails.withoutPackagePrefix() + " of the AI service " + aiService.name()
                            + ": Quarkus LangChain4j takes them from " + parent.name() + ". Add @"
                            + guardrails.withoutPackagePrefix() + "(" + camelGuardrail.withoutPackagePrefix()
                            + ".class) to the method or to " + parent.name() + ", or override the method in "
                            + aiService.name() + "."));
                }
            }
            parents.addAll(parent.interfaceNames());
        }
    }

    /** Whether the {@code @InputGuardrails} / {@code @OutputGuardrails} annotation lists the Camel guardrail. */
    private static boolean lists(AnnotationInstance guardrails, DotName camelGuardrail) {
        if (guardrails == null || guardrails.value() == null) {
            return false;
        }
        for (Type type : guardrails.value().asClassArray()) {
            if (type.name().equals(camelGuardrail)) {
                return true;
            }
        }
        return false;
    }

    private static String signature(MethodInfo method) {
        return method.name() + method.parameterTypes();
    }

    private static ValidationErrorBuildItem error(String message) {
        return new ValidationErrorBuildItem(new ConfigurationException(message));
    }

    static final class QuarkusLangchain4jPresent implements BooleanSupplier {
        @Override
        public boolean getAsBoolean() {
            return QuarkusClassLoader.isClassPresentAtRuntime(REGISTER_AI_SERVICE.toString());
        }
    }
}
