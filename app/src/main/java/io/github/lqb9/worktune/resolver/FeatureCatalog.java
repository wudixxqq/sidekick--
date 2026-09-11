package io.github.lqb9.worktune.resolver;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class FeatureCatalog {
    public static final String PHOTO_REPLACEMENT = "photo_replacement";
    public static final String READ_RECEIPT_GUARD = "read_receipt_guard";
    public static final String ANTI_REVOKE = "anti_revoke";
    public static final String VOICE_FORWARD = "voice_forward";

    static final String SEED_PHOTO = "seed.photo_pipeline";
    static final String SEED_RECEIPT_PRIMARY = "seed.receipt_primary";
    static final String SEED_RECEIPT_ORCHESTRATOR = "seed.receipt_orchestrator";

    private FeatureCatalog() {
    }

    public static List<FeatureResolver> resolvers() {
        return FeatureResolvers.create();
    }

    public static List<String> featureIds() {
        return List.of(
                PHOTO_REPLACEMENT,
                READ_RECEIPT_GUARD,
                ANTI_REVOKE,
                VOICE_FORWARD);
    }

    static Map<String, Collection<String>> semanticGroups() {
        Map<String, Collection<String>> groups = new LinkedHashMap<>();
        groups.put(SEED_PHOTO, List.of(
                "CameraPostWaterMarkHelper",
                "6909e854:unknown"));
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
