package io.github.lqb9.sidekicktool.resolver;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.query.matchers.MethodMatcher;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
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
                new TencentLocationResolver(),
                new QuickMenuResolver(),
                new ChatWatermarkResolver(),
                new PhotoResolver(),
                new ReadReceiptResolver(),
                new AntiRevokeResolver(),
                new TabletModeResolver(),
                new VoiceForwardResolver());
    }

    private static final class TencentLocationResolver implements FeatureResolver {
        @Override
        public String id() {
            return FeatureCatalog.TENCENT_LOCATION;
        }

        @Override
        public List<ResolvedFeature> discover(DiscoveryContext context) {
            List<MethodData> methods = context.methodsInClass(
                    DiscoveryRules.TENCENT_LOCATION_MANAGER);
            List<MethodData> requests = new ArrayList<>();
            MethodData remove = null;
            MethodData lastKnown = null;
            for (MethodData method : methods) {
                if (("requestLocationUpdates".equals(method.getMethodName())
                        || "requestSingleFreshLocation".equals(method.getMethodName()))
                        && "int".equals(method.getReturnTypeName())
                        && DiscoveryRules.parametersContain(
                                method, DiscoveryRules.TENCENT_LOCATION_LISTENER)) {
                    requests.add(method);
                } else if ("removeUpdates".equals(method.getMethodName())
                        && DiscoveryRules.shape(
                                method,
                                "void",
                                false,
                                DiscoveryRules.TENCENT_LOCATION_LISTENER)) {
                    remove = method;
                } else if ("getLastKnownLocation".equals(method.getMethodName())
                        && DiscoveryRules.shape(
                                method,
                                DiscoveryRules.TENCENT_LOCATION,
                                false)) {
                    lastKnown = method;
                }
            }
            requests.sort(Comparator.comparing(MethodData::getDescriptor));
            if (requests.size() != 4 || remove == null || lastKnown == null) {
                return List.of();
            }
            Map<String, ResolvedMethod> resolved = new LinkedHashMap<>();
            for (int index = 0; index < requests.size(); index++) {
                resolved.put("request_" + index, ResolvedMethod.from(requests.get(index)));
            }
            resolved.put("remove_updates", ResolvedMethod.from(remove));
            resolved.put("last_known", ResolvedMethod.from(lastKnown));
            return List.of(feature(
                    id(),
                    resolved,
                    List.of(
                            "Tencent SDK public manager interface",
                            "4 request overloads + removeUpdates + last-known result",
                            "listener parameter and location return type verified")));
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (feature.methods().size() != 6
                        || !feature.methods().containsKey("remove_updates")
                        || !feature.methods().containsKey("last_known")) {
                    return false;
                }
                int requests = 0;
                for (Map.Entry<String, ResolvedMethod> entry : feature.methods().entrySet()) {
                    Method method = entry.getValue().load(classLoader);
                    if (!DiscoveryRules.TENCENT_LOCATION_MANAGER.equals(
                            method.getDeclaringClass().getTypeName())) {
                        return false;
                    }
                    if (entry.getKey().startsWith("request_")) {
                        requests++;
                        if (method.getReturnType() != int.class
                                || !hasParameter(
                                        method, DiscoveryRules.TENCENT_LOCATION_LISTENER)) {
                            return false;
                        }
                    }
                }
                Method remove = feature.method("remove_updates").load(classLoader);
                Method lastKnown = feature.method("last_known").load(classLoader);
                return requests == 4
                        && DiscoveryRules.reflectionShape(
                                remove,
                                "void",
                                false,
                                DiscoveryRules.TENCENT_LOCATION_LISTENER)
                        && DiscoveryRules.reflectionShape(
                                lastKnown,
                                DiscoveryRules.TENCENT_LOCATION,
                                false);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static final class QuickMenuResolver implements FeatureResolver {
        @Override
        public String id() {
            return FeatureCatalog.QUICK_MENU;
        }

        @Override
        public List<ResolvedFeature> discover(DiscoveryContext context) {
            List<MethodData> topBar = context.methodsInClass(DiscoveryRules.TOP_BAR_VIEW);
            List<MethodData> setters = new ArrayList<>();
            MethodData finishInflate = null;
            Map<String, MethodData> lookups = new LinkedHashMap<>();
            for (MethodData method : topBar) {
                if ("setButton".equals(method.getMethodName())
                        && "void".equals(method.getReturnTypeName())
                        && !Modifier.isStatic(method.getModifiers())
                        && method.getParamTypes().size() >= 3
                        && method.getParamTypes().size() <= 5
                        && "int".equals(method.getParamTypeNames().get(0))) {
                    setters.add(method);
                    for (MethodData invoked : method.getInvokes()) {
                        if (DiscoveryRules.TOP_BAR_VIEW.equals(invoked.getClassName())
                                && DiscoveryRules.shape(
                                        invoked, "android.widget.TextView", false, "int")) {
                            lookups.put(invoked.getDescriptor(), invoked);
                        }
                    }
                } else if ("onFinishInflate".equals(method.getMethodName())
                        && DiscoveryRules.shape(method, "void", false)) {
                    finishInflate = method;
                }
            }
            List<MethodData> activityResults = new ArrayList<>();
            for (MethodData method : context.methodsInClass(DiscoveryRules.MAIN_ACTIVITY)) {
                if ("onActivityResult".equals(method.getMethodName())
                        && DiscoveryRules.shape(
                                method,
                                "void",
                                false,
                                "int",
                                "int",
                                "android.content.Intent")) {
                    activityResults.add(method);
                }
            }
            setters.sort(Comparator.comparing(MethodData::getDescriptor));
            if (setters.size() != 7 || finishInflate == null
                    || activityResults.size() != 1 || lookups.size() != 1) {
                return List.of();
            }
            Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
            methods.put("finish_inflate", ResolvedMethod.from(finishInflate));
            for (int index = 0; index < setters.size(); index++) {
                methods.put("set_button_" + index, ResolvedMethod.from(setters.get(index)));
            }
            methods.put("activity_result", ResolvedMethod.from(activityResults.get(0)));
            methods.put("button_lookup", ResolvedMethod.from(
                    lookups.values().iterator().next()));
            return List.of(feature(
                    id(),
                    methods,
                    List.of(
                            "stable top-bar and main-activity boundaries",
                            "all 7 public setButton overloads + inflate lifecycle",
                            "right-button lookup derived from setter call graph",
                            "native picker result descriptor verified")));
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (feature.methods().size() != 10
                        || !feature.methods().containsKey("finish_inflate")
                        || !feature.methods().containsKey("activity_result")
                        || !feature.methods().containsKey("button_lookup")) {
                    return false;
                }
                Class<?> topBar = Class.forName(
                        DiscoveryRules.TOP_BAR_VIEW, false, classLoader);
                Class<?> activity = Class.forName(
                        DiscoveryRules.MAIN_ACTIVITY, false, classLoader);
                if (!android.widget.RelativeLayout.class.isAssignableFrom(topBar)
                        || !android.app.Activity.class.isAssignableFrom(activity)) {
                    return false;
                }
                int setters = 0;
                for (Map.Entry<String, ResolvedMethod> entry : feature.methods().entrySet()) {
                    if (!entry.getKey().startsWith("set_button_")) {
                        continue;
                    }
                    Method method = entry.getValue().load(classLoader);
                    setters++;
                    if (!topBar.equals(method.getDeclaringClass())
                            || !"setButton".equals(method.getName())
                            || method.getReturnType() != void.class
                            || !Modifier.isPublic(method.getModifiers())
                            || method.getParameterCount() < 3
                            || method.getParameterCount() > 5
                            || method.getParameterTypes()[0] != int.class) {
                        return false;
                    }
                }
                Method lookup = feature.method("button_lookup").load(classLoader);
                Method result = feature.method("activity_result").load(classLoader);
                return setters == 7
                        && topBar.equals(lookup.getDeclaringClass())
                        && DiscoveryRules.reflectionShape(
                                lookup, "android.widget.TextView", false, "int")
                        && activity.equals(result.getDeclaringClass())
                        && DiscoveryRules.reflectionShape(
                                result,
                                "void",
                                false,
                                "int",
                                "int",
                                "android.content.Intent");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static final class ChatWatermarkResolver implements FeatureResolver {
        @Override
        public String id() {
            return FeatureCatalog.CHAT_WATERMARK;
        }

        @Override
        public List<ResolvedFeature> discover(DiscoveryContext context) {
            List<MethodData> matches = namedShape(
                    context.methodsInClass(DiscoveryRules.ENTERPRISE_API),
                    "isChatWatermarkEnabled",
                    "boolean",
                    false);
            if (matches.size() != 1) {
                return List.of();
            }
            return List.of(feature(
                    id(),
                    Map.of("watermark_enabled", ResolvedMethod.from(matches.get(0))),
                    List.of("stable enterprise API boolean boundary")));
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (!roles(feature, "watermark_enabled")) {
                    return false;
                }
                Method method = feature.method("watermark_enabled").load(classLoader);
                return DiscoveryRules.ENTERPRISE_API.equals(
                        method.getDeclaringClass().getTypeName())
                        && DiscoveryRules.reflectionShape(method, "boolean", false);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static final class TabletModeResolver implements FeatureResolver {
        @Override
        public String id() {
            return FeatureCatalog.TABLET_MODE;
        }

        @Override
        public List<ResolvedFeature> discover(DiscoveryContext context) {
            List<MethodData> application = namedShape(
                    context.methodsInClass(DiscoveryRules.FOUNDATION_APPLICATION),
                    "isAndroidPad",
                    "boolean",
                    true);
            List<MethodData> service = namedShape(
                    context.methodsInClass(DiscoveryRules.WEWORK_SERVICE),
                    "isAndroidPad",
                    "boolean",
                    false);
            if (application.size() != 1 || service.size() != 1) {
                return List.of();
            }
            Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
            methods.put("application", ResolvedMethod.from(application.get(0)));
            methods.put("service", ResolvedMethod.from(service.get(0)));
            return List.of(feature(
                    id(),
                    methods,
                    List.of("two stable tablet capability boundaries", "static/instance shapes")));
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (!roles(feature, "application", "service")) {
                    return false;
                }
                Method application = feature.method("application").load(classLoader);
                Method service = feature.method("service").load(classLoader);
                return DiscoveryRules.FOUNDATION_APPLICATION.equals(
                        application.getDeclaringClass().getTypeName())
                        && DiscoveryRules.WEWORK_SERVICE.equals(
                                service.getDeclaringClass().getTypeName())
                        && DiscoveryRules.reflectionShape(application, "boolean", true)
                        && DiscoveryRules.reflectionShape(service, "boolean", false);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static final class PhotoResolver implements FeatureResolver {
        @Override
        public String id() {
            return FeatureCatalog.PHOTO_REPLACEMENT;
        }

        @Override
        public List<ResolvedFeature> discover(DiscoveryContext context) {
            Map<String, ResolvedMethod> methods = new LinkedHashMap<>();

            Map<String, MethodData> captureBoundaries = methodsByDescriptor(
                    context.anchored(FeatureCatalog.SEED_PHOTO_CAPTURE));
            captureBoundaries.values().removeIf(method ->
                    !DiscoveryRules.CUSTOM_CAMERA_X_ACTIVITY.equals(method.getClassName())
                            || !DiscoveryRules.shape(
                                    method,
                                    "void",
                                    false,
                                    DiscoveryRules.BITMAP,
                                    "java.lang.String",
                                    "int")
                            || !DiscoveryRules.invokes(method, invoked ->
                                    "android.widget.ImageView".equals(invoked.getClassName())
                                            && "setImageBitmap".equals(
                                                    invoked.getMethodName())
                                            && DiscoveryRules.shape(
                                                    invoked,
                                                    "void",
                                                    false,
                                                    DiscoveryRules.BITMAP)));
            if (captureBoundaries.size() == 1) {
                methods.put(
                        "camera_capture",
                        ResolvedMethod.from(captureBoundaries.values().iterator().next()));
            }

            List<MethodData> resultBoundaries = namedShape(
                    context.methodsInClass(DiscoveryRules.MESSAGE_API_IMPL),
                    "parsePhotoUrlFromIntent_CustomCameraActivity",
                    "java.lang.String",
                    false,
                    "android.content.Intent");
            if (resultBoundaries.size() == 1) {
                methods.put("camera_result", ResolvedMethod.from(resultBoundaries.get(0)));
            }

            Map<String, MethodData> uploadBoundaries = methodsByDescriptor(
                    context.anchored(FeatureCatalog.SEED_PHOTO_UPLOAD));
            uploadBoundaries.values().removeIf(method ->
                    !DiscoveryRules.shape(
                            method,
                            "void",
                            false,
                            "java.lang.String",
                            "boolean")
                            || !method.getClassName().startsWith(
                                    DiscoveryRules.ATTENDANCE_PACKAGE_PREFIX)
                            || !DiscoveryRules.invokes(method, invoked ->
                                    DiscoveryRules.ATTENDANCE_SERVICE.equals(
                                            invoked.getClassName())
                                            && "getService".equals(invoked.getMethodName())
                                            && DiscoveryRules.shape(
                                                    invoked,
                                                    DiscoveryRules.ATTENDANCE_SERVICE,
                                                    true)));
            if (uploadBoundaries.size() == 1) {
                methods.put(
                        "upload_path",
                        ResolvedMethod.from(uploadBoundaries.values().iterator().next()));
            }

            Map<String, MethodData> candidates = methodsByDescriptor(
                    context.anchored(FeatureCatalog.SEED_PHOTO));
            for (MethodData method : context.methodsMatching(
                    MethodMatcher.create()
                            .returnType(DiscoveryRules.BITMAP)
                            .paramTypes(DiscoveryRules.BITMAP, null)
                            .modifiers(Modifier.STATIC))) {
                candidates.put(method.getDescriptor(), method);
            }
            List<MethodData> verifiedPipelines = new ArrayList<>();
            int creators = 0;
            int booleans = 0;
            boolean bitmapDecoder = false;
            boolean widthAndHeight = false;
            for (MethodData method : candidates.values()) {
                if (!DiscoveryRules.shape(
                        method,
                        DiscoveryRules.BITMAP,
                        true,
                        DiscoveryRules.BITMAP,
                        null)) {
                    continue;
                }
                boolean candidateBitmapDecoder = DiscoveryRules.invokes(method, invoked ->
                        "android.graphics.BitmapFactory".equals(invoked.getClassName())
                                && invoked.getMethodName().startsWith("decode")
                                && DiscoveryRules.BITMAP.equals(
                                        invoked.getReturnTypeName()));
                boolean width = DiscoveryRules.invokes(method, invoked ->
                        "android.graphics.Bitmap".equals(invoked.getClassName())
                                && "getWidth".equals(invoked.getMethodName())
                                && DiscoveryRules.shape(invoked, "int", false));
                boolean height = DiscoveryRules.invokes(method, invoked ->
                        "android.graphics.Bitmap".equals(invoked.getClassName())
                                && "getHeight".equals(invoked.getMethodName())
                                && DiscoveryRules.shape(invoked, "int", false));
                if (method.getParamTypes().size() != 2) {
                    continue;
                }
                ClassData parameters = method.getParamTypes().get(1);
                if (parameters == null
                        || DiscoveryRules.countFieldTypes(parameters, DiscoveryRules.BITMAP) < 1
                        || DiscoveryRules.countFieldTypes(parameters, "java.lang.String") < 1
                        || DiscoveryRules.countFieldTypes(parameters, "int") < 3) {
                    continue;
                }
                creators = DiscoveryRules.countFieldTypes(
                        parameters, "android.os.Parcelable$Creator");
                booleans = DiscoveryRules.countFieldTypes(parameters, "boolean");
                bitmapDecoder = candidateBitmapDecoder;
                widthAndHeight = width && height;
                verifiedPipelines.add(method);
            }
            if (verifiedPipelines.size() == 1) {
                methods.put("pipeline", ResolvedMethod.from(verifiedPipelines.get(0)));
            }

            if (methods.isEmpty()) {
                return List.of();
            }
            try {
                methods.put(
                        "platform_camera_start_2",
                        ResolvedMethod.from(Activity.class.getDeclaredMethod(
                                "startActivityForResult", Intent.class, int.class)));
                methods.put(
                        "platform_camera_start_3",
                        ResolvedMethod.from(Activity.class.getDeclaredMethod(
                                "startActivityForResult",
                                Intent.class,
                                int.class,
                                Bundle.class)));
                methods.put(
                        "platform_activity_result",
                        ResolvedMethod.from(Activity.class.getDeclaredMethod(
                                "onActivityResult", int.class, int.class, Intent.class)));
                methods.put(
                        "platform_activity_resume",
                        ResolvedMethod.from(Activity.class.getDeclaredMethod("onResume")));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return List.of();
            }
            return List.of(feature(
                    id(),
                    methods,
                    List.of(
                            "generic CameraX completion=semantic capture/display strings"
                                    + " + Bitmap/String/int signature + preview call",
                            "generic camera result=stable MsgApiImpl result parser",
                            "watermark pipeline candidates=" + verifiedPipelines.size()
                                    + ", bitmapDecoder=" + bitmapDecoder
                                    + ", widthAndHeight=" + widthAndHeight,
                            "pipeline parameter fields: Parcelable.Creator=" + creators
                                    + ", boolean=" + booleans,
                            "native attendance upload candidates=" + uploadBoundaries.size(),
                            "H5 chooser route=platform camera Intent + activity result/resume",
                            "each photo route is retained only when uniquely verified")));
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (feature.methods().isEmpty()) {
                    return false;
                }
                boolean targetRoute = false;
                boolean cameraStartTwo = false;
                boolean cameraStartThree = false;
                boolean activityResult = false;
                boolean activityResume = false;
                for (Map.Entry<String, ResolvedMethod> entry
                        : feature.methods().entrySet()) {
                    Method method = entry.getValue().load(classLoader);
                    String role = entry.getKey();
                    if ("camera_capture".equals(role)) {
                        targetRoute = true;
                        if (!DiscoveryRules.CUSTOM_CAMERA_X_ACTIVITY.equals(
                                    method.getDeclaringClass().getTypeName())
                                || !DiscoveryRules.reflectionShape(
                                        method,
                                        "void",
                                        false,
                                        DiscoveryRules.BITMAP,
                                        "java.lang.String",
                                        "int")) {
                            return false;
                        }
                    } else if ("camera_result".equals(role)) {
                        targetRoute = true;
                        if (!DiscoveryRules.MESSAGE_API_IMPL.equals(
                                    method.getDeclaringClass().getTypeName())
                                || !"parsePhotoUrlFromIntent_CustomCameraActivity".equals(
                                        method.getName())
                                || !DiscoveryRules.reflectionShape(
                                        method,
                                        "java.lang.String",
                                        false,
                                        "android.content.Intent")) {
                            return false;
                        }
                    } else if ("upload_path".equals(role)) {
                        targetRoute = true;
                        if (!method.getDeclaringClass().getTypeName().startsWith(
                                    DiscoveryRules.ATTENDANCE_PACKAGE_PREFIX)
                                || !DiscoveryRules.reflectionShape(
                                        method,
                                        "void",
                                        false,
                                        "java.lang.String",
                                        "boolean")) {
                            return false;
                        }
                    } else if ("pipeline".equals(role)) {
                        targetRoute = true;
                        if (!DiscoveryRules.reflectionShape(
                                    method,
                                    DiscoveryRules.BITMAP,
                                    true,
                                    DiscoveryRules.BITMAP,
                                    null)) {
                            return false;
                        }
                        Class<?> parameters = method.getParameterTypes()[1];
                        if (DiscoveryRules.countFieldTypes(
                                        parameters, DiscoveryRules.BITMAP) < 1
                                || DiscoveryRules.countFieldTypes(
                                    parameters, "java.lang.String") < 1
                                || DiscoveryRules.countFieldTypes(parameters, "int") < 3) {
                            return false;
                        }
                    } else if ("platform_camera_start_2".equals(role)) {
                        cameraStartTwo = Activity.class.equals(method.getDeclaringClass())
                                && "startActivityForResult".equals(method.getName())
                                && DiscoveryRules.reflectionShape(
                                        method,
                                        "void",
                                        false,
                                        "android.content.Intent",
                                        "int");
                        if (!cameraStartTwo) {
                            return false;
                        }
                    } else if ("platform_camera_start_3".equals(role)) {
                        cameraStartThree = Activity.class.equals(method.getDeclaringClass())
                                && "startActivityForResult".equals(method.getName())
                                && DiscoveryRules.reflectionShape(
                                        method,
                                        "void",
                                        false,
                                        "android.content.Intent",
                                        "int",
                                        "android.os.Bundle");
                        if (!cameraStartThree) {
                            return false;
                        }
                    } else if ("platform_activity_result".equals(role)) {
                        activityResult = Activity.class.equals(method.getDeclaringClass())
                                && "onActivityResult".equals(method.getName())
                                && DiscoveryRules.reflectionShape(
                                        method,
                                        "void",
                                        false,
                                        "int",
                                        "int",
                                        "android.content.Intent");
                        if (!activityResult) {
                            return false;
                        }
                    } else if ("platform_activity_resume".equals(role)) {
                        activityResume = Activity.class.equals(method.getDeclaringClass())
                                && "onResume".equals(method.getName())
                                && DiscoveryRules.reflectionShape(method, "void", false);
                        if (!activityResume) {
                            return false;
                        }
                    } else {
                        return false;
                    }
                }
                return targetRoute
                        && cameraStartTwo
                        && cameraStartThree
                        && activityResult
                        && activityResume;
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
                for (ReceiptCapability capability : receiptCapabilities(context)) {
                    List<MethodData> autoPositions = namedShape(
                            context.methodsInClass(DiscoveryRules.CONVERSATION_SERVICE),
                            "SetAutoSendAckPosition",
                            "void",
                            false,
                            DiscoveryRules.MESSAGE);
                    List<MethodData> frontPositions = namedShape(
                            context.methodsInClass(DiscoveryRules.CONVERSATION_SERVICE),
                            "SetFrontAckPosition",
                            "void",
                            false,
                            DiscoveryRules.MESSAGE);
                    if (autoPositions.size() != 1 || frontPositions.size() != 1) {
                        continue;
                    }
                    Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
                    methods.put("primary", ResolvedMethod.from(chain.primary));
                    methods.put("orchestrator", ResolvedMethod.from(chain.orchestrator));
                    methods.put("api_capability", ResolvedMethod.from(capability.api));
                    methods.put("model_capability", ResolvedMethod.from(capability.model));
                    methods.put("ack_dispatch", ResolvedMethod.from(chain.ackDispatch));
                    methods.put("ack_auto_position", ResolvedMethod.from(autoPositions.get(0)));
                    methods.put("ack_front_position", ResolvedMethod.from(frontPositions.get(0)));
                    results.add(feature(
                            id(),
                            methods,
                            List.of(
                                    "batch strings=5/5 across two entry methods",
                                    "obfuscated receipt entries derived from semantic call chain",
                                    "call chain=orchestrator -> primary -> ConversationService.SendAck",
                                    "enterprise capability -> runtime model capability",
                                    "3 stable native ACK boundaries",
                                    "runtime validation=exact loaded signatures and stable ACK owners")));
                }
            }
            return deduplicate(results);
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (!roles(
                        feature,
                        "primary",
                        "orchestrator",
                        "api_capability",
                        "model_capability",
                        "ack_dispatch",
                        "ack_auto_position",
                        "ack_front_position")) {
                    return false;
                }
                Method primary = feature.method("primary").load(classLoader);
                Method orchestrator = feature.method("orchestrator").load(classLoader);
                Method ack = feature.method("ack_dispatch").load(classLoader);
                Method apiCapability = feature.method("api_capability").load(classLoader);
                Method modelCapability = feature.method("model_capability").load(classLoader);
                Method autoPosition = feature.method("ack_auto_position").load(classLoader);
                Method frontPosition = feature.method("ack_front_position").load(classLoader);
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
                        && DiscoveryRules.reflectionShape(
                                autoPosition, "void", false, DiscoveryRules.MESSAGE)
                        && DiscoveryRules.reflectionShape(
                                frontPosition, "void", false, DiscoveryRules.MESSAGE)
                        && DiscoveryRules.CONVERSATION_SERVICE.equals(
                                autoPosition.getDeclaringClass().getTypeName())
                        && DiscoveryRules.CONVERSATION_SERVICE.equals(
                                frontPosition.getDeclaringClass().getTypeName())
                        && DiscoveryRules.ENTERPRISE_API.equals(
                                apiCapability.getDeclaringClass().getTypeName())
                        && DiscoveryRules.reflectionShape(
                                apiCapability, "boolean", false)
                        && DiscoveryRules.reflectionShape(
                                modelCapability, "boolean", true);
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
                for (MessageBinder binder : messageBinders(context)) {
                    Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
                    methods.put(
                            "message_predicate", ResolvedMethod.from(chain.messagePredicate));
                    methods.put(
                            "protobuf_predicate", ResolvedMethod.from(chain.protobufPredicate));
                    methods.put(
                            "instance_predicate", ResolvedMethod.from(chain.instancePredicate));
                    methods.put(
                            "model_flag_getter", ResolvedMethod.from(chain.modelFlagGetter));
                    methods.put("badge_model_getter", ResolvedMethod.from(binder.getter));
                    methods.put("badge_binder", ResolvedMethod.from(binder.binder));
                    results.add(feature(
                            id(),
                            methods,
                            List.of(
                                    "call chain=receipt orchestrator -> Message predicate -> protobuf predicate",
                                    "protobuf predicate + int predicate call structure",
                                    "runtime validation=exact loaded methods and stable view/model relation",
                                    "instance predicate=()boolean, invokes protobuf/int predicates",
                                    "model revoke-flag getter derived from the instance call chain",
                                    "visible badge binder derived from stable view getter + model calls")));
                }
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
                        "instance_predicate",
                        "model_flag_getter",
                        "badge_model_getter",
                        "badge_binder")) {
                    return false;
                }
                Method message = feature.method("message_predicate").load(classLoader);
                Method protobuf = feature.method("protobuf_predicate").load(classLoader);
                Method instance = feature.method("instance_predicate").load(classLoader);
                Method modelFlag = feature.method("model_flag_getter").load(classLoader);
                Method modelGetter = feature.method("badge_model_getter").load(classLoader);
                Method binder = feature.method("badge_binder").load(classLoader);
                Class<?> owner = message.getDeclaringClass();
                Class<?> view = modelGetter.getDeclaringClass();
                return owner.equals(protobuf.getDeclaringClass())
                        && owner.equals(instance.getDeclaringClass())
                        && DiscoveryRules.reflectionShape(
                                message, "boolean", true, DiscoveryRules.MESSAGE)
                        && DiscoveryRules.reflectionShape(
                                protobuf, "boolean", true, DiscoveryRules.PB_MESSAGE)
                        && DiscoveryRules.reflectionShape(instance, "boolean", false)
                        && DiscoveryRules.reflectionShape(modelFlag, "int", false)
                        && modelFlag.getDeclaringClass().isAssignableFrom(owner)
                        && DiscoveryRules.MESSAGE_ITEM_VIEW.equals(view.getTypeName())
                        && "getMessageItem".equals(modelGetter.getName())
                        && DiscoveryRules.reflectionShape(
                                modelGetter, modelGetter.getReturnType().getTypeName(), false)
                        && binder.getDeclaringClass().equals(view)
                        && DiscoveryRules.reflectionShape(
                                binder,
                                "void",
                                false,
                                null,
                                modelGetter.getReturnType().getTypeName())
                        && owner.isAssignableFrom(modelGetter.getReturnType());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static final class VoiceForwardResolver implements FeatureResolver {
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
                    for (MethodData method : returnTypeMethods(
                            context, getter, anti.instancePredicate)) {
                        if (!DiscoveryRules.shape(method, "boolean", false)
                                || !Modifier.isFinal(method.getModifiers())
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

                    for (MethodData method : structural) {
                        Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
                        methods.put("forward_check", ResolvedMethod.from(method));
                        methods.put(
                                "revoke_state_dependency",
                                ResolvedMethod.from(anti.instancePredicate));
                        methods.put("message_item_getter", ResolvedMethod.from(getter));
                        results.add(feature(
                                id(),
                                methods,
                                List.of(
                                        "stable view getter/binder -> message model",
                                        "call chain=forward check -> revoke-state predicate",
                                        "final boolean method + two stable name-card capability calls"
                                                + " + int content field",
                                        "runtime validation=exact loaded getter/model/dependency relation")));
                    }
                }
            }
            return deduplicate(results);
        }

        @Override
        public boolean validate(ResolvedFeature feature, ClassLoader classLoader) {
            try {
                if (!roles(
                        feature,
                        "forward_check",
                        "revoke_state_dependency",
                        "message_item_getter")) {
                    return false;
                }
                Method forward = feature.method("forward_check").load(classLoader);
                Method revoke = feature.method("revoke_state_dependency").load(classLoader);
                Method getter = feature.method("message_item_getter").load(classLoader);
                Class<?> owner = forward.getDeclaringClass();
                return DiscoveryRules.MESSAGE_ITEM_VIEW.equals(
                                    getter.getDeclaringClass().getTypeName())
                        && "getMessageItem".equals(getter.getName())
                        && DiscoveryRules.reflectionShape(
                                getter, owner.getTypeName(), false)
                        && DiscoveryRules.reflectionShape(forward, "boolean", false)
                        && Modifier.isFinal(forward.getModifiers())
                        && DiscoveryRules.reflectionShape(revoke, "boolean", false)
                        && revoke.getDeclaringClass().isAssignableFrom(owner);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return false;
            }
        }
    }

    private static List<ReceiptChain> receiptChains(DiscoveryContext context) {
        Map<String, MethodData> primaryCandidates = methodsByDescriptor(
                context.anchored(FeatureCatalog.SEED_RECEIPT_PRIMARY));

        List<MethodData> primaryMethods = new ArrayList<>();
        for (MethodData primary : primaryCandidates.values()) {
            if (!DiscoveryRules.shape(
                    primary, "boolean", false, DiscoveryRules.MESSAGE)) {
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

        Map<String, MethodData> orchestratorCandidates = methodsByDescriptor(
                context.anchored(FeatureCatalog.SEED_RECEIPT_ORCHESTRATOR));

        List<ReceiptChain> chains = new ArrayList<>();
        for (MethodData orchestrator : orchestratorCandidates.values()) {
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

    private static List<ReceiptCapability> receiptCapabilities(DiscoveryContext context) {
        List<ReceiptCapability> results = new ArrayList<>();
        for (MethodData api : namedShape(
                context.methodsInClass(DiscoveryRules.ENTERPRISE_API),
                "isNewPersonalMessageStateEnabled",
                "boolean",
                false)) {
            for (MethodData invoked : api.getInvokes()) {
                if (DiscoveryRules.shape(invoked, "boolean", true)
                        && !DiscoveryRules.ENTERPRISE_API.equals(invoked.getClassName())
                        && !invoked.getClassName().startsWith("java.")
                        && !invoked.getClassName().startsWith("android.")) {
                    results.add(new ReceiptCapability(api, invoked));
                }
            }
        }
        Map<String, ReceiptCapability> unique = new LinkedHashMap<>();
        for (ReceiptCapability value : results) {
            unique.put(value.api.getDescriptor() + '|' + value.model.getDescriptor(), value);
        }
        return new ArrayList<>(unique.values());
    }

    private static List<MessageBinder> messageBinders(DiscoveryContext context) {
        List<MethodData> viewMethods = context.methodsInClass(
                DiscoveryRules.MESSAGE_ITEM_VIEW);
        List<MessageBinder> results = new ArrayList<>();
        for (MethodData getter : viewMethods) {
            if (!"getMessageItem".equals(getter.getMethodName())
                    || getter.getParamTypes().size() != 0
                    || "void".equals(getter.getReturnTypeName())) {
                continue;
            }
            String model = getter.getReturnTypeName();
            for (MethodData candidate : viewMethods) {
                if (!DiscoveryRules.shape(candidate, "void", false, null, model)
                        || DiscoveryRules.countInvokes(
                                candidate,
                                invoked -> model.equals(invoked.getClassName())) < 2) {
                    continue;
                }
                results.add(new MessageBinder(getter, candidate));
            }
        }
        Map<String, MessageBinder> unique = new LinkedHashMap<>();
        for (MessageBinder value : results) {
            unique.put(value.binder.getDescriptor(), value);
        }
        return new ArrayList<>(unique.values());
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
                Map<String, MethodData> protobufCandidates = new LinkedHashMap<>();
                for (MethodData invoked : messagePredicate.getInvokes()) {
                    if (messagePredicate.getClassName().equals(invoked.getClassName())
                            && DiscoveryRules.shape(
                                    invoked,
                                    "boolean",
                                    true,
                                    DiscoveryRules.PB_MESSAGE)
                            && DiscoveryRules.invokes(invoked, nested ->
                                    messagePredicate.getClassName().equals(
                                            nested.getClassName())
                                            && DiscoveryRules.shape(
                                                    nested, "boolean", true, "int"))) {
                        protobufCandidates.put(invoked.getDescriptor(), invoked);
                    }
                }
                if (protobufCandidates.size() != 1) {
                    continue;
                }
                MethodData protobuf = protobufCandidates.values().iterator().next();

                List<MethodData> structuralInstances = new ArrayList<>();
                for (MethodData candidate : ownerMethods(context, messagePredicate)) {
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
                for (MethodData instance : structuralInstances) {
                    Map<String, MethodData> modelFlagGetters = new LinkedHashMap<>();
                    for (MethodData invoked : instance.getInvokes()) {
                        if (DiscoveryRules.shape(invoked, "int", false)) {
                            modelFlagGetters.put(invoked.getDescriptor(), invoked);
                        }
                    }
                    if (modelFlagGetters.size() == 1) {
                        chains.add(new AntiChain(
                                messagePredicate,
                                protobuf,
                                instance,
                                modelFlagGetters.values().iterator().next()));
                    }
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

    private static List<MethodData> ownerMethods(
            DiscoveryContext context,
            MethodData anchor) {
        Map<String, MethodData> methods = methodsByDescriptor(
                context.methodsInClass(anchor.getClassName()));
        try {
            for (MethodData method : anchor.getDeclaredClass().getMethods()) {
                if (anchor.getClassName().equals(method.getClassName())) {
                    methods.put(method.getDescriptor(), method);
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            // The direct DexKit class query above remains authoritative.
        }
        try {
            for (MethodData caller : anchor.getCallers()) {
                if (anchor.getClassName().equals(caller.getClassName())) {
                    methods.put(caller.getDescriptor(), caller);
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Caller metadata is an optional expansion, never a requirement.
        }
        return new ArrayList<>(methods.values());
    }

    private static List<MethodData> returnTypeMethods(
            DiscoveryContext context,
            MethodData getter,
            MethodData calledDependency) {
        String owner = getter.getReturnTypeName();
        Map<String, MethodData> methods = methodsByDescriptor(
                context.methodsInClass(owner));
        try {
            for (MethodData method : getter.getReturnType().getMethods()) {
                if (owner.equals(method.getClassName())) {
                    methods.put(method.getDescriptor(), method);
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            // The direct DexKit class query above remains authoritative.
        }
        try {
            for (MethodData caller : calledDependency.getCallers()) {
                if (owner.equals(caller.getClassName())) {
                    methods.put(caller.getDescriptor(), caller);
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Reverse callers only expand candidates; they never gate discovery.
        }
        return new ArrayList<>(methods.values());
    }

    private static ResolvedFeature feature(
            String id,
            Map<String, ResolvedMethod> methods,
            List<String> evidence) {
        return new ResolvedFeature(id, methods, evidence);
    }

    private static Map<String, MethodData> methodsByDescriptor(List<MethodData> methods) {
        Map<String, MethodData> unique = new LinkedHashMap<>();
        for (MethodData method : methods) {
            unique.put(method.getDescriptor(), method);
        }
        return unique;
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
        return actual.size() == expected.length
                && actual.containsAll(new LinkedHashSet<>(List.of(expected)));
    }

    private static List<MethodData> namedShape(
            List<MethodData> methods,
            String name,
            String returnType,
            Boolean isStatic,
            String... parameters) {
        List<MethodData> matches = new ArrayList<>();
        for (MethodData method : methods) {
            if (name.equals(method.getMethodName())
                    && DiscoveryRules.shape(method, returnType, isStatic, parameters)) {
                matches.add(method);
            }
        }
        return matches;
    }

    private static boolean hasParameter(Method method, String typeName) {
        for (Class<?> parameter : method.getParameterTypes()) {
            if (typeName.equals(parameter.getTypeName())) {
                return true;
            }
        }
        return false;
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

    private static final class ReceiptCapability {
        final MethodData api;
        final MethodData model;

        ReceiptCapability(MethodData api, MethodData model) {
            this.api = api;
            this.model = model;
        }
    }

    private static final class MessageBinder {
        final MethodData getter;
        final MethodData binder;

        MessageBinder(MethodData getter, MethodData binder) {
            this.getter = getter;
            this.binder = binder;
        }
    }

    private static final class AntiChain {
        final MethodData messagePredicate;
        final MethodData protobufPredicate;
        final MethodData instancePredicate;
        final MethodData modelFlagGetter;

        AntiChain(
                MethodData messagePredicate,
                MethodData protobufPredicate,
                MethodData instancePredicate,
                MethodData modelFlagGetter) {
            this.messagePredicate = messagePredicate;
            this.protobufPredicate = protobufPredicate;
            this.instancePredicate = instancePredicate;
            this.modelFlagGetter = modelFlagGetter;
        }
    }
}
