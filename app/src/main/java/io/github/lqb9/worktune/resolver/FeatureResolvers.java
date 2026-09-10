package io.github.lqb9.worktune.resolver;

import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class FeatureResolvers {
    private FeatureResolvers() {
    }

    static List<FeatureResolver> create() {
        return List.of(
                new PhotoResolver(),
                new ReadReceiptResolver(),
                new AntiRevokeResolver(),
                new VoiceForwardResolver());
    }

    private static final class PhotoResolver implements FeatureResolver {
        @Override
        public String id() {
            return FeatureCatalog.PHOTO_REPLACEMENT;
        }

        @Override
        public List<ResolvedFeature> discover(DiscoveryContext context) {
            List<ResolvedFeature> results = new ArrayList<>();
            for (MethodData method : context.anchored(FeatureCatalog.SEED_PHOTO)) {
                if (!DiscoveryRules.shape(
                        method,
                        DiscoveryRules.BITMAP,
                        true,
                        DiscoveryRules.BITMAP,
                        null)) {
                    continue;
                }
                if (!DiscoveryRules.invokes(method, invoked ->
                        "android.graphics.BitmapFactory".equals(invoked.getClassName())
                                && "decodeFile".equals(invoked.getMethodName())
                                && DiscoveryRules.shape(
                                        invoked,
                                        DiscoveryRules.BITMAP,
                                        true,
                                        "java.lang.String"))) {
                    continue;
                }
                boolean width = DiscoveryRules.invokes(method, invoked ->
                        "android.graphics.Bitmap".equals(invoked.getClassName())
                                && "getWidth".equals(invoked.getMethodName())
                                && DiscoveryRules.shape(invoked, "int", false));
                boolean height = DiscoveryRules.invokes(method, invoked ->
                        "android.graphics.Bitmap".equals(invoked.getClassName())
                                && "getHeight".equals(invoked.getMethodName())
                                && DiscoveryRules.shape(invoked, "int", false));
                if (!width || !height || method.getParamTypes().size() != 2) {
                    continue;
                }
                ClassData parameters = method.getParamTypes().get(1);
                if (parameters == null
                        || DiscoveryRules.countFieldTypes(parameters, DiscoveryRules.BITMAP) < 1
                        || DiscoveryRules.countFieldTypes(parameters, "java.lang.String") < 1
                        || DiscoveryRules.countFieldTypes(parameters, "int") < 3) {
                    continue;
                }
                results.add(feature(
                        id(),
                        Map.of("pipeline", ResolvedMethod.from(method)),
                        List.of(
                                "batch strings=2/2",
                                "signature=Bitmap(Bitmap, object), static",
                                "calls=BitmapFactory.decodeFile + Bitmap width/height",
                                "parameter fields=Bitmap + String + >=3 int")));
            }
            return deduplicate(results);
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (!roles(feature, "pipeline")) {
                    return false;
                }
                Method method = feature.method("pipeline").load(classLoader);
                return DiscoveryRules.reflectionShape(
                        method,
                        DiscoveryRules.BITMAP,
                        true,
                        DiscoveryRules.BITMAP,
                        null);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static final class ReadReceiptResolver implements FeatureResolver {
        @Override
        public String id() {
            return FeatureCatalog.READ_RECEIPT_GUARD;
        }

        @Override
        public List<ResolvedFeature> discover(DiscoveryContext context) {
            List<ResolvedFeature> results = new ArrayList<>();
            for (ReceiptChain chain : receiptChains(context)) {
                Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
                methods.put("primary", ResolvedMethod.from(chain.primary));
                methods.put("orchestrator", ResolvedMethod.from(chain.orchestrator));
                methods.put("ack_dispatch", ResolvedMethod.from(chain.ackDispatch));
                results.add(feature(
                        id(),
                        methods,
                        List.of(
                                "batch strings=5/5 across two entry methods",
                                "signature=boolean(Message) for primary/orchestrator",
                                "call chain=orchestrator -> primary -> ConversationService.SendAck",
                                "owner hierarchy=Handler.Callback, >=300 methods, >=20 fields")));
            }
            return deduplicate(results);
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (!roles(feature, "primary", "orchestrator", "ack_dispatch")) {
                    return false;
                }
                Method primary = feature.method("primary").load(classLoader);
                Method orchestrator = feature.method("orchestrator").load(classLoader);
                Method ack = feature.method("ack_dispatch").load(classLoader);
                Class<?> owner = primary.getDeclaringClass();
                return owner.equals(orchestrator.getDeclaringClass())
                        && DiscoveryRules.reflectionShape(
                                primary, "boolean", false, DiscoveryRules.MESSAGE)
                        && DiscoveryRules.reflectionShape(
                                orchestrator, "boolean", false, DiscoveryRules.MESSAGE)
                        && DiscoveryRules.reflectionShape(
                                ack, "void", false, DiscoveryRules.MESSAGE)
                        && DiscoveryRules.CONVERSATION_SERVICE.equals(
                                ack.getDeclaringClass().getTypeName())
                        && DiscoveryRules.hasInterface(owner, "android.os.Handler.Callback")
                        && owner.getDeclaredMethods().length >= 300
                        && owner.getDeclaredFields().length >= 20;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static final class AntiRevokeResolver implements FeatureResolver {
        @Override
        public String id() {
            return FeatureCatalog.ANTI_REVOKE;
        }

        @Override
        public List<ResolvedFeature> discover(DiscoveryContext context) {
            List<ResolvedFeature> results = new ArrayList<>();
            for (AntiChain chain : antiChains(context)) {
                Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
                methods.put("message_predicate", ResolvedMethod.from(chain.messagePredicate));
                methods.put("protobuf_predicate", ResolvedMethod.from(chain.protobufPredicate));
                methods.put("instance_predicate", ResolvedMethod.from(chain.instancePredicate));
                results.add(feature(
                        id(),
                        methods,
                        List.of(
                                "call chain=receipt orchestrator -> Message predicate -> protobuf predicate",
                                "field=protobuf Message int flag",
                                "class structure=1..5 fields, 8..40 methods, superclass + interface",
                                "instance predicate=()boolean, invokes protobuf/int predicates")));
            }
            return deduplicate(results);
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (!roles(
                        feature,
                        "message_predicate",
                        "protobuf_predicate",
                        "instance_predicate")) {
                    return false;
                }
                Method message = feature.method("message_predicate").load(classLoader);
                Method protobuf = feature.method("protobuf_predicate").load(classLoader);
                Method instance = feature.method("instance_predicate").load(classLoader);
                Class<?> owner = message.getDeclaringClass();
                return owner.equals(protobuf.getDeclaringClass())
                        && owner.equals(instance.getDeclaringClass())
                        && DiscoveryRules.reflectionShape(
                                message, "boolean", true, DiscoveryRules.MESSAGE)
                        && DiscoveryRules.reflectionShape(
                                protobuf, "boolean", true, DiscoveryRules.PB_MESSAGE)
                        && DiscoveryRules.reflectionShape(instance, "boolean", false)
                        && owner.getSuperclass() != null
                        && owner.getInterfaces().length >= 1
                        && owner.getDeclaredFields().length >= 1
                        && owner.getDeclaredFields().length <= 5
                        && owner.getDeclaredMethods().length >= 8
                        && owner.getDeclaredMethods().length <= 40;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static final class VoiceForwardResolver implements FeatureResolver {
        private static final List<Number> VOICE_CONSTANTS = List.of(13, 36, 147, 154);

        @Override
        public String id() {
            return FeatureCatalog.VOICE_FORWARD;
        }

        @Override
        public List<ResolvedFeature> discover(DiscoveryContext context) {
            List<ResolvedFeature> results = new ArrayList<>();
            List<MethodData> viewMethods = context.methodsInClass(DiscoveryRules.MESSAGE_ITEM_VIEW);
            for (AntiChain anti : antiChains(context)) {
                for (MethodData getter : viewMethods) {
                    if (!"getMessageItem".equals(getter.getMethodName())
                            || !DiscoveryRules.shape(
                                    getter, getter.getReturnTypeName(), false)
                            || "void".equals(getter.getReturnTypeName())) {
                        continue;
                    }
                    String voiceClassName = getter.getReturnTypeName();
                    ClassData voiceClass = getter.getReturnType();
                    if (voiceClass == null
                            || voiceClass.getSuperClass() == null
                            || voiceClass.getFieldCount() < 60
                            || voiceClass.getFieldCount() > 160
                            || voiceClass.getMethodCount() < 500
                            || voiceClass.getMethodCount() > 900
                            || !DiscoveryRules.hasInterface(
                                    voiceClass, DiscoveryRules.MESSAGE_OBSERVER)) {
                        continue;
                    }

                    boolean semanticBinder = false;
                    for (MethodData viewMethod : viewMethods) {
                        if (!DiscoveryRules.shape(
                                viewMethod, "void", false, null, voiceClassName)) {
                            continue;
                        }
                        if (DiscoveryRules.countInvokes(
                                viewMethod,
                                invoked -> voiceClassName.equals(invoked.getClassName())) >= 2) {
                            semanticBinder = true;
                            break;
                        }
                    }
                    if (!semanticBinder) {
                        continue;
                    }

                    List<MethodData> structural = new ArrayList<>();
                    for (MethodData method : voiceClass.getMethods()) {
                        if (!DiscoveryRules.shape(method, "boolean", false)
                                || !DiscoveryRules.invokesDescriptor(
                                        method, anti.instancePredicate.getDescriptor())
                                || !DiscoveryRules.usesIntField(method)
                                || !DiscoveryRules.invokes(method, invoked ->
                                        DiscoveryRules.NAME_CARD_API.equals(invoked.getClassName())
                                                && "isNameCardLinkMessage".equals(
                                                        invoked.getMethodName()))
                                || !DiscoveryRules.invokes(method, invoked ->
                                        DiscoveryRules.NAME_CARD_API.equals(invoked.getClassName())
                                                && "isNameCardStackLinkMessage".equals(
                                                        invoked.getMethodName()))) {
                            continue;
                        }
                        structural.add(method);
                    }

                    for (MethodData method : context.filterUsingNumbers(
                            structural, VOICE_CONSTANTS)) {
                        Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
                        methods.put("forward_check", ResolvedMethod.from(method));
                        methods.put(
                                "revoke_state_dependency",
                                ResolvedMethod.from(anti.instancePredicate));
                        results.add(feature(
                                id(),
                                methods,
                                List.of(
                                        "stable view getter/binder -> message model",
                                        "call chain=forward check -> revoke-state predicate",
                                        "numbers=13,36,147,154",
                                        "fields=int content type; class=IMessageObserver, 60..160 fields, 500..900 methods")));
                    }
                }
            }
            return deduplicate(results);
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (!roles(feature, "forward_check", "revoke_state_dependency")) {
                    return false;
                }
                Method forward = feature.method("forward_check").load(classLoader);
                Method revoke = feature.method("revoke_state_dependency").load(classLoader);
                Class<?> owner = forward.getDeclaringClass();
                Class<?> view = Class.forName(
                        DiscoveryRules.MESSAGE_ITEM_VIEW, false, classLoader);
                boolean getterMatches = false;
                for (Method method : view.getDeclaredMethods()) {
                    if ("getMessageItem".equals(method.getName())
                            && method.getParameterCount() == 0
                            && owner.equals(method.getReturnType())) {
                        getterMatches = true;
                        break;
                    }
                }
                return getterMatches
                        && DiscoveryRules.reflectionShape(forward, "boolean", false)
                        && DiscoveryRules.reflectionShape(revoke, "boolean", false)
                        && revoke.getDeclaringClass().isAssignableFrom(owner)
                        && DiscoveryRules.hasInterface(owner, DiscoveryRules.MESSAGE_OBSERVER)
                        && owner.getDeclaredFields().length >= 60
                        && owner.getDeclaredFields().length <= 160
                        && owner.getDeclaredMethods().length >= 500
                        && owner.getDeclaredMethods().length <= 900
                        && DiscoveryRules.hasMethodNamedInHierarchy(
                                owner, "getContentType", int.class);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static List<ReceiptChain> receiptChains(DiscoveryContext context) {
        List<MethodData> primaryMethods = new ArrayList<>();
        for (MethodData primary : context.anchored(FeatureCatalog.SEED_RECEIPT_PRIMARY)) {
            ClassData owner = primary.getDeclaredClass();
            if (!DiscoveryRules.shape(
                    primary, "boolean", false, DiscoveryRules.MESSAGE)
                    || owner == null
                    || owner.getMethodCount() < 300
                    || owner.getFieldCount() < 20
                    || !DiscoveryRules.hasInterface(owner, "android.os.Handler.Callback")) {
                continue;
            }
            MethodData ack = DiscoveryRules.firstInvoke(primary, invoked ->
                    DiscoveryRules.CONVERSATION_SERVICE.equals(invoked.getClassName())
                            && "SendAck".equals(invoked.getMethodName())
                            && DiscoveryRules.shape(
                                    invoked, "void", false, DiscoveryRules.MESSAGE));
            if (ack != null) {
                primaryMethods.add(primary);
            }
        }

        List<ReceiptChain> chains = new ArrayList<>();
        for (MethodData orchestrator : context.anchored(
                FeatureCatalog.SEED_RECEIPT_ORCHESTRATOR)) {
            if (!DiscoveryRules.shape(
                    orchestrator, "boolean", false, DiscoveryRules.MESSAGE)) {
                continue;
            }
            for (MethodData primary : primaryMethods) {
                if (!primary.getClassName().equals(orchestrator.getClassName())
                        || !DiscoveryRules.invokesDescriptor(
                                orchestrator, primary.getDescriptor())) {
                    continue;
                }
                MethodData ack = DiscoveryRules.firstInvoke(primary, invoked ->
                        DiscoveryRules.CONVERSATION_SERVICE.equals(invoked.getClassName())
                                && "SendAck".equals(invoked.getMethodName())
                                && DiscoveryRules.shape(
                                        invoked, "void", false, DiscoveryRules.MESSAGE));
                if (ack != null) {
                    chains.add(new ReceiptChain(primary, orchestrator, ack));
                }
            }
        }
        return chains;
    }

    private static List<AntiChain> antiChains(DiscoveryContext context) {
        List<AntiChain> chains = new ArrayList<>();
        for (ReceiptChain receipt : receiptChains(context)) {
            for (MethodData messagePredicate : receipt.orchestrator.getInvokes()) {
                if (!DiscoveryRules.shape(
                        messagePredicate, "boolean", true, DiscoveryRules.MESSAGE)
                        || !DiscoveryRules.invokes(messagePredicate, invoked ->
                                DiscoveryRules.MESSAGE.equals(invoked.getClassName())
                                        && "getInfo".equals(invoked.getMethodName())
                                        && DiscoveryRules.shape(
                                                invoked,
                                                DiscoveryRules.PB_MESSAGE,
                                                false))) {
                    continue;
                }
                ClassData owner = messagePredicate.getDeclaredClass();
                if (owner == null
                        || owner.getSuperClass() == null
                        || owner.getInterfaceCount() < 1
                        || owner.getFieldCount() < 1
                        || owner.getFieldCount() > 5
                        || owner.getMethodCount() < 8
                        || owner.getMethodCount() > 40) {
                    continue;
                }
                MethodData protobuf = DiscoveryRules.firstInvoke(
                        messagePredicate,
                        invoked -> messagePredicate.getClassName().equals(invoked.getClassName())
                                && DiscoveryRules.shape(
                                        invoked,
                                        "boolean",
                                        true,
                                        DiscoveryRules.PB_MESSAGE)
                                && DiscoveryRules.usesField(
                                        invoked, DiscoveryRules.PB_MESSAGE, "int")
                                && DiscoveryRules.invokes(invoked, nested ->
                                        messagePredicate.getClassName().equals(
                                                nested.getClassName())
                                                && DiscoveryRules.shape(
                                                        nested, "boolean", true, "int")));
                if (protobuf == null) {
                    continue;
                }

                List<MethodData> structuralInstances = new ArrayList<>();
                for (MethodData candidate : owner.getMethods()) {
                    if (!DiscoveryRules.shape(candidate, "boolean", false)
                            || !DiscoveryRules.invokesDescriptor(
                                    candidate, protobuf.getDescriptor())
                            || !DiscoveryRules.invokes(candidate, invoked ->
                                    messagePredicate.getClassName().equals(invoked.getClassName())
                                            && DiscoveryRules.shape(
                                                    invoked, "boolean", true, "int"))
                            || DiscoveryRules.countInvokes(candidate, invoked ->
                                    messagePredicate.getClassName().equals(invoked.getClassName())
                                            && DiscoveryRules.shape(
                                                    invoked,
                                                    "boolean",
                                                    true,
                                                    DiscoveryRules.PB_MESSAGE)) < 2) {
                        continue;
                    }
                    structuralInstances.add(candidate);
                }
                for (MethodData instance : context.filterUsingNumbers(
                        structuralInstances, List.of(1))) {
                    chains.add(new AntiChain(messagePredicate, protobuf, instance));
                }
            }
        }
        Map<String, AntiChain> unique = new LinkedHashMap<>();
        for (AntiChain chain : chains) {
            unique.put(
                    chain.messagePredicate.getDescriptor() + '|'
                            + chain.protobufPredicate.getDescriptor() + '|'
                            + chain.instancePredicate.getDescriptor(),
                    chain);
        }
        return new ArrayList<>(unique.values());
    }

    private static ResolvedFeature feature(
            String id,
            Map<String, ResolvedMethod> methods,
            List<String> evidence) {
        return new ResolvedFeature(id, methods, evidence);
    }

    private static List<ResolvedFeature> deduplicate(List<ResolvedFeature> values) {
        Map<String, ResolvedFeature> unique = new LinkedHashMap<>();
        for (ResolvedFeature value : values) {
            unique.put(value.canonicalKey(), value);
        }
        return new ArrayList<>(unique.values());
    }

    private static boolean roles(ResolvedFeature feature, String... expected) {
        Set<String> actual = feature.methods().keySet();
        return actual.equals(new LinkedHashSet<>(List.of(expected)));
    }

    private static final class ReceiptChain {
        final MethodData primary;
        final MethodData orchestrator;
        final MethodData ackDispatch;

        ReceiptChain(
                MethodData primary,
                MethodData orchestrator,
                MethodData ackDispatch) {
            this.primary = primary;
            this.orchestrator = orchestrator;
            this.ackDispatch = ackDispatch;
        }
    }

    private static final class AntiChain {
        final MethodData messagePredicate;
        final MethodData protobufPredicate;
        final MethodData instancePredicate;

        AntiChain(
                MethodData messagePredicate,
                MethodData protobufPredicate,
                MethodData instancePredicate) {
            this.messagePredicate = messagePredicate;
            this.protobufPredicate = protobufPredicate;
            this.instancePredicate = instancePredicate;
        }
    }
}
