package io.github.lqb9.worktune.resolver;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class FeatureCatalog {
    public static final String READ_RECEIPT_GUARD = "read_receipt_guard";
    public static final String CHECKIN_PHOTO_PIPELINE = "checkin_photo_pipeline";

    private FeatureCatalog() {
    }

    public static List<FeatureSpec> all() {
        return List.of(
                new FeatureSpec(
                        READ_RECEIPT_GUARD,
                        List.of(
                                "doSendReceiptionAck",
                                "doSendReceiptionAck invalide msg"),
                        "boolean",
                        Collections.singletonList(null)),
                new FeatureSpec(
                        CHECKIN_PHOTO_PIPELINE,
                        List.of(
                                "CameraPostWaterMarkHelper",
                                "6909e854:unknown"),
                        "android.graphics.Bitmap",
                        Arrays.asList("android.graphics.Bitmap", null)));
    }
}
