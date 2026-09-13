package io.github.lqb9.sidekicktool.resolver;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class FeatureCatalog {
    public static final String SYSTEM_LOCATION = "system_location";
    public static final String TENCENT_LOCATION = "tencent_location";
    public static final String WIFI_IDENTITY = "wifi_identity";
    public static final String QUICK_MENU = "quick_menu";
    public static final String CHAT_WATERMARK = "chat_watermark";
    public static final String PHOTO_REPLACEMENT = "photo_replacement";
    public static final String READ_RECEIPT_GUARD = "read_receipt_guard";
    public static final String ANTI_REVOKE = "anti_revoke";
    public static final String TABLET_MODE = "tablet_mode";
    public static final String VOICE_FORWARD = "voice_forward";

    static final String SEED_PHOTO = "seed.photo_pipeline";
    static final String SEED_PHOTO_UPLOAD = "seed.photo_upload";
    static final String SEED_PHOTO_CAPTURE = "seed.photo_capture";
    static final String SEED_RECEIPT_PRIMARY = "seed.receipt_primary";
    static final String SEED_RECEIPT_ORCHESTRATOR = "seed.receipt_orchestrator";

    private FeatureCatalog() {
    }

    public static List<FeatureResolver> resolvers() {
        return FeatureResolvers.create();
    }

    public static List<String> featureIds() {
        return List.of(
                SYSTEM_LOCATION,
                TENCENT_LOCATION,
                WIFI_IDENTITY,
                QUICK_MENU,
                CHAT_WATERMARK,
                PHOTO_REPLACEMENT,
                READ_RECEIPT_GUARD,
                ANTI_REVOKE,
                TABLET_MODE,
                VOICE_FORWARD);
    }

    public static List<String> resolverFeatureIds() {
        java.util.ArrayList<String> ids = new java.util.ArrayList<>();
        for (FeatureResolver resolver : resolvers()) {
            ids.add(resolver.id());
        }
        return java.util.Collections.unmodifiableList(ids);
    }

    static Map<String, Collection<String>> semanticGroups() {
        Map<String, Collection<String>> groups = new LinkedHashMap<>();
        groups.put(SEED_PHOTO, List.of(
                "CameraPostWaterMarkHelper",
                "6909e854:unknown"));
        groups.put(SEED_PHOTO_UPLOAD, List.of(
                "doUploadFace,vid:",
                ",forceAdd:"));
        groups.put(SEED_PHOTO_CAPTURE, List.of(
                "Photo captured: ",
                "Photo displayed: "));
        groups.put(SEED_RECEIPT_PRIMARY, List.of(
                "doSendReceiptionAck",
                "doSendReceiptionAck invalide msg"));
        groups.put(SEED_RECEIPT_ORCHESTRATOR, List.of(
                "sendReceiptionAck",
                "isRevoked",
                "isExpired"));
        return groups;
    }
}
