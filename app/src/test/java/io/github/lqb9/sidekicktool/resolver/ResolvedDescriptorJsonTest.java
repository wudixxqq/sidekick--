package io.github.lqb9.sidekicktool.resolver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Covers the descriptor serialisation used by the resolution cache, and the
 * cache-hit revalidation the engine performs before trusting it.
 *
 * <p>A cache hit is not trusted blindly: {@link ResolvedMethod#load} re-resolves
 * every role through the target class loader and refuses a member whose return type
 * or static flag no longer matches what was recorded, which is how a target upgrade
 * that keeps a method name but changes its shape is caught. Those two rejections
 * carry the fixed messages {@code "Cached return type changed for ..."} and
 * {@code "Cached static flag changed for ..."}, so they are pinned here.</p>
 *
 * <p>The JSON types come from the test-only {@code com.vaadin.external.google:android-json}
 * dependency: the unit-test runtime otherwise resolves {@code org.json} from the
 * mockable {@code android.jar}, whose method bodies throw {@code "Stub!"}. See
 * {@code THIRD_PARTY_NOTICES.md}.</p>
 */
public final class ResolvedDescriptorJsonTest {

    // ---- serialisation ------------------------------------------------------

    @Test
    public void methodJsonRoundTripPreservesEveryField() throws Exception {
        ResolvedMethod original = ResolvedMethod.from(take());
        ResolvedMethod restored = ResolvedMethod.fromJson(original.toJson());

        assertEquals(original.descriptor(), restored.descriptor());
        assertEquals(original.className(), restored.className());
        assertEquals(original.methodName(), restored.methodName());
        assertEquals(original.returnTypeName(), restored.returnTypeName());
        assertEquals(original.parameterTypeNames(), restored.parameterTypeNames());
        assertEquals(original.isStatic(), restored.isStatic());
    }

    @Test
    public void methodJsonRoundTripReloadsToTheSameMember() throws Exception {
        ResolvedMethod original = ResolvedMethod.from(take());
        ResolvedMethod restored = ResolvedMethod.fromJson(original.toJson());
        assertEquals(take(), restored.load(classLoader()));
    }

    @Test
    public void staticFlagSurvivesSerialisation() throws Exception {
        ResolvedMethod original = ResolvedMethod.from(staticTake());
        assertTrue(original.isStatic());
        assertTrue(ResolvedMethod.fromJson(original.toJson()).isStatic());
        assertEquals(staticTake(), ResolvedMethod.fromJson(original.toJson()).load(classLoader()));
    }

    @Test
    public void featureJsonRoundTripPreservesRolesAndEvidence() throws Exception {
        ResolvedFeature original = feature("read_receipt_guard");
        ResolvedFeature restored = ResolvedFeature.fromJson(original.toJson());

        assertEquals(original.featureId(), restored.featureId());
        assertEquals(original.methods().keySet(), restored.methods().keySet());
        assertEquals(original.evidence(), restored.evidence());
        assertEquals(original.canonicalKey(), restored.canonicalKey());
    }

    @Test
    public void emptyEvidenceSurvivesSerialisation() throws Exception {
        ResolvedFeature original = new ResolvedFeature("demo", Map.of(), new ArrayList<>());
        ResolvedFeature restored = ResolvedFeature.fromJson(original.toJson());
        assertEquals("demo", restored.featureId());
        assertTrue(restored.methods().isEmpty());
        assertTrue(restored.evidence().isEmpty());
    }

    // ---- cache-hit revalidation --------------------------------------------

    /**
     * The member still exists and is still named the same, but no longer returns what
     * the cache recorded. Trusting it would install a hook against the wrong shape.
     */
    @Test
    public void cachedReturnTypeChangeIsRejected() throws Exception {
        String json = ResolvedMethod.from(take()).toJson();
        String tampered = replaceOnce(json, "\"returns\":\"java.lang.String\"",
                "\"returns\":\"boolean\"");
        assertNotEquals(json, tampered);

        NoSuchMethodException error = assertThrows(
                NoSuchMethodException.class,
                () -> ResolvedMethod.fromJson(tampered).load(classLoader()));
        assertTrue(error.getMessage(),
                error.getMessage().startsWith("Cached return type changed for "));
        assertTrue(error.getMessage(), error.getMessage().contains("->take("));
    }

    @Test
    public void cachedStaticFlagChangeIsRejected() throws Exception {
        String json = ResolvedMethod.from(take()).toJson();
        assertTrue(json, json.contains("\"static\":false"));
        String tampered = replaceOnce(json, "\"static\":false", "\"static\":true");

        NoSuchMethodException error = assertThrows(
                NoSuchMethodException.class,
                () -> ResolvedMethod.fromJson(tampered).load(classLoader()));
        assertTrue(error.getMessage(),
                error.getMessage().startsWith("Cached static flag changed for "));
    }

    /**
     * A changed parameter list fails earlier, when the member cannot be looked up at
     * all. That path surfaces as a plain reflective miss, not as one of the two
     * cached-shape messages.
     */
    @Test
    public void cachedParameterChangeFailsLookup() throws Exception {
        String json = ResolvedMethod.from(take()).toJson();
        String tampered = replaceOnce(
                json,
                "\"parameters\":[\"java.lang.String\",\"int\"]",
                "\"parameters\":[\"java.lang.String\",\"long\"]");
        assertNotEquals(json, tampered);

        assertThrows(
                NoSuchMethodException.class,
                () -> ResolvedMethod.fromJson(tampered).load(classLoader()));
    }

    @Test
    public void unknownOwnerClassIsRejected() throws Exception {
        String json = ResolvedMethod.from(take()).toJson();
        String tampered = replaceOnce(
                json,
                "\"class\":\"" + Fixture.class.getTypeName() + "\"",
                "\"class\":\"example.Missing\"");
        assertNotEquals(json, tampered);

        assertThrows(
                ClassNotFoundException.class,
                () -> ResolvedMethod.fromJson(tampered).load(classLoader()));
    }

    @Test
    public void malformedJsonIsRejected() {
        assertThrows(JSONException.class, () -> ResolvedMethod.fromJson("{ not json"));
        assertThrows(JSONException.class, () -> ResolvedMethod.fromJson("{}"));
    }

    // ---- helpers ------------------------------------------------------------

    private static ClassLoader classLoader() {
        return ResolvedDescriptorJsonTest.class.getClassLoader();
    }

    private static String replaceOnce(String text, String target, String replacement) {
        int at = text.indexOf(target);
        assertTrue("fixture JSON did not contain " + target, at >= 0);
        return text.substring(0, at) + replacement + text.substring(at + target.length());
    }

    private static Method take() throws Exception {
        Method method = Fixture.class.getDeclaredMethod("take", String.class, int.class);
        method.setAccessible(true);
        return method;
    }

    private static Method staticTake() throws Exception {
        Method method = Fixture.class.getDeclaredMethod("staticTake", String.class);
        method.setAccessible(true);
        return method;
    }

    private static ResolvedFeature feature(String featureId) throws Exception {
        Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
        methods.put("primary", ResolvedMethod.from(take()));
        methods.put("orchestrator", ResolvedMethod.from(staticTake()));
        return new ResolvedFeature(featureId, methods, List.of("fixture evidence"));
    }

    @SuppressWarnings("unused")
    private static final class Fixture {
        private String take(String input, int count) {
            return count > 0 ? input : "";
        }

        private static String staticTake(String input) {
            return input;
        }
    }
}
