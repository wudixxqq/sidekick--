package io.github.lqb9.sidekicktool.resolver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Method;

/**
 * Locks down the descriptor strings that {@link ResolvedMethod} derives from a
 * reflected method, and that the same values survive a load/save round trip
 * through {@link TypeNames}.
 *
 * <p>Descriptors are not decoration: they are the canonical key used to
 * de-duplicate candidates across base/split APK sources, they are compared
 * literally by {@code DiscoveryRules.invokesDescriptor}, and they are persisted
 * in the resolution cache. A wrong primitive or array mapping here silently
 * breaks candidate matching, so every branch of the mapping is pinned.</p>
 */
public final class DescriptorContractTest {

    private static final String FIXTURE =
            DescriptorContractTest.class.getName() + "$Fixture";
    private static final String FIXTURE_DESCRIPTOR =
            "L" + FIXTURE.replace('.', '/') + ";";

    private static Method fixture(String name, Class<?>... parameters) throws Exception {
        Method method = Fixture.class.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static String descriptorOf(String name, Class<?>... parameters) throws Exception {
        return ResolvedMethod.from(fixture(name, parameters)).descriptor();
    }

    @Test
    public void primitivesAndVoidUseTheJvmShortCodes() throws Exception {
        assertEquals(FIXTURE_DESCRIPTOR + "->noArgs()V", descriptorOf("noArgs"));
        assertEquals(FIXTURE_DESCRIPTOR + "->returnBoolean()Z", descriptorOf("returnBoolean"));
        assertEquals(FIXTURE_DESCRIPTOR + "->returnByte()B", descriptorOf("returnByte"));
        assertEquals(FIXTURE_DESCRIPTOR + "->returnChar()C", descriptorOf("returnChar"));
        assertEquals(FIXTURE_DESCRIPTOR + "->returnShort()S", descriptorOf("returnShort"));
        assertEquals(FIXTURE_DESCRIPTOR + "->returnInt()I", descriptorOf("returnInt"));
        assertEquals(FIXTURE_DESCRIPTOR + "->returnLong()J", descriptorOf("returnLong"));
        assertEquals(FIXTURE_DESCRIPTOR + "->returnFloat()F", descriptorOf("returnFloat"));
        assertEquals(FIXTURE_DESCRIPTOR + "->returnDouble()D", descriptorOf("returnDouble"));
    }

    /** Object types are slash-separated and wrapped in L...; */
    @Test
    public void objectParametersUseSlashSeparatedNames() throws Exception {
        assertEquals(
                FIXTURE_DESCRIPTOR + "->take(Ljava/lang/String;I)Ljava/lang/String;",
                descriptorOf("take", String.class, int.class));
    }

    /**
     * Array parameters keep the JVM's leading-bracket form, not source syntax:
     * {@code int[]} becomes {@code [I} and {@code String[]} becomes
     * {@code [Ljava/lang/String;}.
     */
    @Test
    public void arrayParametersUseTheJvmBracketForm() throws Exception {
        assertEquals(
                FIXTURE_DESCRIPTOR + "->takeArray([I)V",
                descriptorOf("takeArray", int[].class));
        assertEquals(
                FIXTURE_DESCRIPTOR + "->takeArray([Ljava/lang/String;)V",
                descriptorOf("takeArray", String[].class));
        assertEquals(
                FIXTURE_DESCRIPTOR + "->takeNestedArray([[Ljava/lang/Object;)V",
                descriptorOf("takeNestedArray", Object[][].class));
        assertEquals(
                FIXTURE_DESCRIPTOR + "->takePrimitiveArray([B)V",
                descriptorOf("takePrimitiveArray", byte[].class));
    }

    @Test
    public void methodMetadataMatchesTheReflectedMember() throws Exception {
        Method method = fixture("take", String.class, int.class);
        ResolvedMethod resolved = ResolvedMethod.from(method);

        assertEquals(FIXTURE, resolved.className());
        assertEquals("take", resolved.methodName());
        assertEquals("java.lang.String", resolved.returnTypeName());
        assertEquals(2, resolved.parameterTypeNames().size());
        assertEquals("java.lang.String", resolved.parameterTypeNames().get(0));
        assertEquals("int", resolved.parameterTypeNames().get(1));
        assertFalse(resolved.isStatic());
    }

    @Test
    public void staticFlagIsRecorded() throws Exception {
        assertTrue(ResolvedMethod.from(fixture("staticTake", String.class)).isStatic());
        assertFalse(ResolvedMethod.from(fixture("take", String.class, int.class)).isStatic());
    }

    /**
     * The full round trip the resolver performs before installing anything: build
     * a descriptor from the DEX-side data model, then resolve it back through
     * {@code Class.forName} + {@code TypeNames.load} and confirm it names the very
     * same member. Every parameter shape is covered because the cache stores the
     * parameter type names, not the parameter classes.
     */
    @Test
    public void descriptorsReloadThroughTypeNamesForEveryShape() throws Exception {
        assertReloads("noArgs");
        assertReloads("returnInt");
        assertReloads("returnLong");
        assertReloads("take", String.class, int.class);
        assertReloads("takeArray", int[].class);
        assertReloads("takeArray", String[].class);
        assertReloads("takeNestedArray", Object[][].class);
        assertReloads("takePrimitiveArray", byte[].class);
        assertReloads("staticTake", String.class);
    }

    private static void assertReloads(String name, Class<?>... parameters) throws Exception {
        Method expected = fixture(name, parameters);
        ResolvedMethod resolved = ResolvedMethod.from(expected);
        ClassLoader classLoader = DescriptorContractTest.class.getClassLoader();
        assertEquals(
                "reload mismatch for " + resolved.descriptor(),
                expected,
                resolved.load(classLoader));
    }

    @SuppressWarnings("unused")
    private static final class Fixture {
        private void noArgs() {
        }

        private boolean returnBoolean() {
            return false;
        }

        private byte returnByte() {
            return 0;
        }

        private char returnChar() {
            return 0;
        }

        private short returnShort() {
            return 0;
        }

        private int returnInt() {
            return 0;
        }

        private long returnLong() {
            return 0L;
        }

        private float returnFloat() {
            return 0f;
        }

        private double returnDouble() {
            return 0d;
        }

        private String take(String input, int count) {
            return count > 0 ? input : "";
        }

        private void takeArray(int[] values) {
        }

        private void takeArray(String[] values) {
        }

        private void takeNestedArray(Object[][] values) {
        }

        private void takePrimitiveArray(byte[] values) {
        }

        private static String staticTake(String input) {
            return input;
        }
    }
}
