package com.gberguy.ecpatches.core;

import com.gberguy.ecpatches.core.patches.WaystonesVillagePatch;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import static org.junit.jupiter.api.Assertions.*;

public class PolicyMethodDispatchTest implements Opcodes {
    @TempDir Path directory;

    private PatchSettings settings(boolean enabled, int weight) throws Exception {
        StringBuilder config = new StringBuilder("villageWaystoneWeight=" + weight + "\n");
        for (PatchId id : PatchId.values()) config.append(id.key).append('=').append(enabled).append('\n');
        Path file = directory.resolve("ect.cfg");
        Files.write(file, config.toString().getBytes(StandardCharsets.UTF_8));
        return PatchSettings.read(file.toFile());
    }

    private static ClassNode node(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    private static byte[] bytes(ClassNode node) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    @TestFactory
    Stream<DynamicTest> everySupportedSharedPatchInstallsPolicyDispatchEvenWithLocalSwitchOff() throws Exception {
        PatchTransformer transformer = new PatchTransformer(settings(false, 777), true);
        return PatchTransformer.patches().values().stream().filter(p -> !p.id.clientOnly() && p.id != PatchId.ASTRAL_PERK_FORMULA)
                .map(patch -> DynamicTest.dynamicTest(patch.className + "." + patch.methodName, () -> {
                    byte[] input = ModFixtures.read(patch, false);
                    if (TombstoneSeasonalPerksTest.inheritsBonus(patch, node(input))) {
                        assertEquals(MethodPatch.Result.ALREADY_PRESENT, patch.apply(node(input)));
                        assertSame(input, transformer.transform(patch.className, patch.className, input));
                        return;
                    }
                    assertEquals(MethodPatch.Result.APPLIED, patch.apply(node(input)), "Released target must match its supported fingerprint");
                    byte[] output = transformer.transform(patch.className, patch.className, input);
                    assertNotSame(input, output);
                    assertTrue(PolicyMethodDispatch.installed(node(output), patch));
                    new ClassReader(output).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
                    assertSame(output, transformer.transform(patch.className, patch.className, output));
                    assertTrue(node(output).methods.stream().anyMatch(value -> ((MethodNode) value).name.startsWith("ect$original$")));
                }));
    }

    public static class PolicyBridge {
        public static final PatchPolicySession CLIENT = new PatchPolicySession();
        public static PatchSettings local;
        public static PatchSettings settings() { return CLIENT.settings(local, true); }
        public static boolean active(String key) {
            for (PatchId id : PatchId.values()) if (id.key.equals(key)) return settings().enabled(id);
            throw new IllegalArgumentException(key);
        }
    }

    @Test
    void runtimeSwitchesAndNumericArgumentsFollowServerAcrossConnections() throws Exception {
        ClassNode before = new ClassNode();
        before.version = V1_8;
        before.access = ACC_PUBLIC;
        before.name = "ect/PolicyFixture";
        before.superName = "java/lang/Object";
        MethodNode original = new MethodNode(ACC_PUBLIC | ACC_STATIC, "sample", "(JD)D", null, null);
        original.instructions.add(new VarInsnNode(DLOAD, 2));
        original.instructions.add(new LdcInsnNode(3.0));
        original.instructions.add(new InsnNode(DADD));
        original.instructions.add(new InsnNode(DRETURN));
        original.visibleAnnotations = new java.util.ArrayList<>();
        original.visibleAnnotations.add(new AnnotationNode("Lnet/minecraftforge/fml/common/eventhandler/SubscribeEvent;"));
        original.invisibleAnnotations = new java.util.ArrayList<>();
        original.invisibleAnnotations.add(new AnnotationNode("Lnet/minecraftforge/fml/common/Optional$Method;"));
        before.methods.add(original);
        ClassNode fixed = node(bytes(before));
        MethodNode changed = (MethodNode) fixed.methods.get(0);
        changed.instructions.clear();
        changed.instructions.add(new VarInsnNode(DLOAD, 2));
        changed.instructions.add(new MethodInsnNode(INVOKESTATIC, "com/gberguy/ecpatches/core/PatchSettings", "current", "()Lcom/gberguy/ecpatches/core/PatchSettings;", false));
        changed.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, "com/gberguy/ecpatches/core/PatchSettings", "villageWaystoneWeight", "()I", false));
        changed.instructions.add(new InsnNode(I2D));
        changed.instructions.add(new InsnNode(DADD));
        changed.instructions.add(new InsnNode(DRETURN));
        byte[] dispatched = PolicyMethodDispatch.install(new WaystonesVillagePatch(), bytes(before), bytes(fixed));
        ClassNode inspected = node(dispatched);
        MethodNode wrapper = (MethodNode) inspected.methods.get(0), saved = (MethodNode) inspected.methods.get(1);
        assertEquals(1, wrapper.visibleAnnotations.size());
        assertTrue(saved.visibleAnnotations == null || saved.visibleAnnotations.isEmpty());
        assertEquals("Lnet/minecraftforge/fml/common/Optional$Method;", ((AnnotationNode) saved.invisibleAnnotations.get(0)).desc);
        new ClassReader(dispatched).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
        String hook = "com/gberguy/ecpatches/runtime/PatchPolicyHooks";
        ClassWriter bridge = new ClassWriter(0);
        String bridgeName = Type.getInternalName(PolicyBridge.class);
        try (InputStream input = getClass().getResourceAsStream("/" + bridgeName + ".class")) {
            new ClassReader(input).accept(new org.objectweb.asm.commons.ClassRemapper(bridge,
                    new org.objectweb.asm.commons.SimpleRemapper(bridgeName, hook)), 0);
        }
        Map<String, byte[]> definitions = new HashMap<>();
        definitions.put("ect.PolicyFixture", dispatched);
        definitions.put(hook.replace('/', '.'), bridge.toByteArray());
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                byte[] data = definitions.get(name);
                if (data == null) return super.loadClass(name, resolve);
                Class<?> type = findLoadedClass(name);
                if (type == null) type = defineClass(name, data, 0, data.length);
                if (resolve) resolveClass(type);
                return type;
            }
        };
        Class<?> policy = loader.loadClass(hook.replace('/', '.'));
        PatchSettings local = settings(false, 42), server = settings(true, 777);
        policy.getField("local").set(null, local);
        PatchPolicySession session = (PatchPolicySession) policy.getField("CLIENT").get(null);
        java.lang.reflect.Method sample = loader.loadClass("ect.PolicyFixture").getMethod("sample", long.class, double.class);
        Object first = new Object(), second = new Object();
        session.observe(first, true);
        assertTrue(session.accept(first, server));
        assertEquals(779.5, sample.invoke(null, 100L, 2.5));
        session.observe(second, true);
        assertTrue(session.accept(second, settings(false, 999)));
        assertEquals(5.5, sample.invoke(null, 100L, 2.5));
        assertFalse(session.accept(first, server));
        session.end(second);
        policy.getField("local").set(null, settings(true, 123));
        assertEquals(125.5, sample.invoke(null, 100L, 2.5));
    }
}
