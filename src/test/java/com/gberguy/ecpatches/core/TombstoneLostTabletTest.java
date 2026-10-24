package com.gberguy.ecpatches.core;

import com.gberguy.ecpatches.core.patches.TombstoneLostTabletPatch;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.jar.JarFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class TombstoneLostTabletTest implements Opcodes {
    @TempDir Path directory;
    private byte[] original;

    @BeforeEach
    void fixture() throws Exception {
        String path = System.getProperty("ecpatches.tombstoneJar");
        assumeTrue(path != null, "Tombstone 4.7.6 fixture not supplied");
        try (JarFile jar = new JarFile(path); InputStream input = jar.getInputStream(jar.getJarEntry(TombstoneLostTabletPatch.TARGET.replace('.', '/') + ".class"))) {
            original = read(input);
        }
    }

    private static byte[] read(InputStream input) throws Exception {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toByteArray();
    }

    private PatchTransformer transformer(String config) throws Exception {
        Path file = directory.resolve("ect.cfg");
        Files.write(file, config.getBytes(StandardCharsets.UTF_8));
        return new PatchTransformer(PatchSettings.read(file.toFile()));
    }

    private static ClassNode node(byte[] data) {
        ClassNode node = new ClassNode();
        new ClassReader(data).accept(node, 0);
        return node;
    }

    private static byte[] bytes(ClassNode node) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static MethodNode method(ClassNode node, String name) {
        for (Object value : node.methods) if (((MethodNode) value).name.equals(name)) return (MethodNode) value;
        throw new AssertionError("Missing " + name);
    }

    private byte[] transform(PatchTransformer transformer, byte[] input) {
        return transformer.transform(TombstoneLostTabletPatch.TARGET, TombstoneLostTabletPatch.TARGET, input);
    }

    private static Map<String, String> unchanged(ClassNode node) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Object value : node.methods) {
            MethodNode method = (MethodNode) value;
            if (!method.name.equals("wakeUpMagic") && !method.name.equals("func_77663_a") && !method.name.equals("onUpdate")
                    && !method.name.equals("ect$findTabletStructure")) result.put(method.name + method.desc, MethodFingerprint.of(method));
        }
        return result;
    }

    @Test
    void allToggleCombinationsAndRepeatedTransformation() throws Exception {
        for (int mask = 0; mask < 8; mask++) {
            PatchTransformer transformer = transformer("tombstoneLostTabletStructureDistance=" + ((mask & 1) != 0)
                    + "\ntombstoneLostTabletExplorationDistance=" + ((mask & 2) != 0)
                    + "\ntombstoneLostTabletExcludeOceans=" + ((mask & 4) != 0));
            byte[] output = transform(transformer, original);
            if (mask == 0) assertSame(original, output);
            else {
                assertNotSame(original, output);
                new ClassReader(output).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
                assertEquals(unchanged(node(original)), unchanged(node(output)));
                assertSame(output, transform(transformer, output));
                assertEquals(MethodPatch.Result.ALREADY_PRESENT, new TombstoneLostTabletPatch().apply(node(output)));
            }
        }
    }

    @Test
    void rejectsUnsupportedOrMissingMethodsAndPartialPriorTransformations() throws Exception {
        PatchTransformer transformer = transformer("");
        for (String name : new String[]{"wakeUpMagic", "func_77663_a"}) {
            ClassNode changed = node(original);
            method(changed, name).instructions.insert(new InsnNode(NOP));
            byte[] input = bytes(changed);
            assertSame(input, transform(transformer, input));
            changed = node(original);
            changed.methods.remove(method(changed, name));
            input = bytes(changed);
            assertSame(input, transform(transformer, input));
        }
        ClassNode partial = node(transform(transformer, original));
        partial.methods.remove(method(partial, "ect$findTabletStructure"));
        byte[] input = bytes(partial);
        assertSame(input, transform(transformer, input));
        assertEquals(MethodPatch.Result.UNSUPPORTED, new TombstoneLostTabletPatch().apply(partial));
    }

    @Test
    void supportsDevelopmentNamesWithoutChangingOtherPatchFingerprints() throws Exception {
        Properties mappings = new Properties();
        try (InputStream input = getClass().getResourceAsStream("/ecpatches/tombstone-names.properties")) { mappings.load(input); }
        ClassNode dev = node(original);
        for (Object value : dev.methods) {
            MethodNode method = (MethodNode) value;
            method.name = mappings.getProperty(method.name, method.name);
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if (call.owner.startsWith("net/minecraft/")) call.name = mappings.getProperty(call.name, call.name);
                } else if (instruction instanceof FieldInsnNode) {
                    FieldInsnNode field = (FieldInsnNode) instruction;
                    if (field.owner.startsWith("net/minecraft/")) field.name = mappings.getProperty(field.name, field.name);
                }
            }
        }
        byte[] input = bytes(dev);
        PatchTransformer transformer = transformer("");
        byte[] output = transform(transformer, input);
        assertNotSame(input, output);
        new ClassReader(output).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
        assertSame(output, transform(transformer, output));
        assertEquals(unchanged(dev), unchanged(node(output)));
        for (AbstractInsnNode instruction : method(node(output), "ect$findTabletStructure").instructions.toArray()) {
            if (instruction instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.owner.startsWith("net/minecraft/")) assertFalse(call.name.startsWith("func_"));
            }
        }
    }

    @Test
    void keepsSharedHelperUntouchedAndPreservesItsSearchChecksInThePrivateCopy() throws Exception {
        PatchTransformer transformer = transformer("");
        byte[] helper;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("ovh/corail/tombstone/helper/Helper.class")) { helper = read(input); }
        assertSame(helper, transformer.transform("ovh.corail.tombstone.helper.Helper", "ovh.corail.tombstone.helper.Helper", helper));
        MethodNode source = method(node(helper), "findNearestStructure");
        source.name = "ect$findTabletStructure";
        source.access = ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC;
        int replaced = 0;
        for (AbstractInsnNode instruction : source.instructions.toArray()) {
            if (instruction instanceof LdcInsnNode && Double.valueOf(1000).equals(((LdcInsnNode) instruction).cst)) {
                source.instructions.set(instruction, new MethodInsnNode(INVOKESTATIC, "com/gberguy/ecpatches/runtime/LostTabletDestinations", "structureDistance", "()D", false));
                replaced++;
            }
        }
        assertEquals(2, replaced);
        assertEquals(MethodFingerprint.of(source), MethodFingerprint.of(method(node(transform(transformer, original)), "ect$findTabletStructure")));
    }

    @Test
    void missingOrChangedHelperSkipsTheWholePatchWithoutLoadingTombstoneClasses() throws Exception {
        byte[] patchCode;
        try (InputStream input = getClass().getResourceAsStream("/com/gberguy/ecpatches/core/patches/TombstoneLostTabletPatch.class")) { patchCode = read(input); }
        for (boolean missing : new boolean[]{true, false}) {
            ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
                @Override
                protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                    if (name.startsWith("ovh.corail.tombstone.") || name.startsWith("net.minecraft.client.")) throw new ClassNotFoundException(name);
                    if (!name.equals(TombstoneLostTabletPatch.class.getName())) return super.loadClass(name, resolve);
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) loaded = defineClass(name, patchCode, 0, patchCode.length);
                    if (resolve) resolveClass(loaded);
                    return loaded;
                }

                @Override
                public InputStream getResourceAsStream(String name) {
                    if (name.equals("ovh/corail/tombstone/helper/Helper.class")) {
                        if (missing) return null;
                        try {
                            ClassNode helper = node(read(super.getResourceAsStream(name)));
                            method(helper, "findNearestStructure").instructions.insert(new InsnNode(NOP));
                            return new java.io.ByteArrayInputStream(bytes(helper));
                        } catch (Exception error) { throw new AssertionError(error); }
                    }
                    return super.getResourceAsStream(name);
                }
            };
            MethodPatch patch = (MethodPatch) loader.loadClass(TombstoneLostTabletPatch.class.getName()).getConstructor().newInstance();
            ClassNode item = node(original);
            Map<String, String> before = unchanged(item);
            assertEquals(MethodPatch.Result.UNSUPPORTED, patch.apply(item));
            assertEquals(before, unchanged(item));
            assertEquals(node(original).methods.size(), item.methods.size());
        }
    }

    @Test
    void executedDeferGuardAvoidsSuccessAndBreakageButPreservesOrdinaryFailures() throws Exception {
        ClassNode patched = node(transform(transformer(""), original));
        String owner = patched.name;
        ClassNode harness = new ClassNode();
        harness.version = V1_8;
        harness.access = ACC_PUBLIC;
        harness.name = owner;
        harness.superName = "java/lang/Object";
        harness.fields.add(new FieldNode(ACC_PUBLIC, "cooldown", "I", null, null));
        MethodNode constructor = new MethodNode(ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.instructions.add(new VarInsnNode(ALOAD, 0));
        constructor.instructions.add(new MethodInsnNode(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
        constructor.instructions.add(new InsnNode(RETURN));
        harness.methods.add(constructor);
        MethodNode cooldown = new MethodNode(ACC_PUBLIC, "getCooldown", "(Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;)I", null, null);
        cooldown.instructions.add(new VarInsnNode(ALOAD, 0));
        cooldown.instructions.add(new FieldInsnNode(GETFIELD, owner, "cooldown", "I"));
        cooldown.instructions.add(new InsnNode(IRETURN));
        harness.methods.add(cooldown);
        MethodNode probe = new MethodNode(ACC_PUBLIC, "probe", "(Lnet/minecraft/item/ItemStack;Lnet/minecraft/world/World;Z)I", null, null);
        probe.instructions.add(new VarInsnNode(ILOAD, 3));
        JumpInsnNode failure = null;
        for (AbstractInsnNode instruction : method(patched, "func_77663_a").instructions.toArray()) {
            if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).name.equals("wakeUpMagic")) {
                failure = (JumpInsnNode) instruction.getNext();
                break;
            }
        }
        assertNotNull(failure);
        LabelNode deferred = new LabelNode(), originalFailure = new LabelNode();
        probe.instructions.add(new JumpInsnNode(IFEQ, deferred));
        probe.instructions.add(new InsnNode(ICONST_1));
        probe.instructions.add(new InsnNode(IRETURN));
        probe.instructions.add(deferred);
        Map<LabelNode, LabelNode> labels = new java.util.IdentityHashMap<>();
        for (AbstractInsnNode instruction = failure.label.getNext(); instruction != null; instruction = instruction.getNext()) {
            if (instruction instanceof FrameNode || instruction instanceof LineNumberNode || instruction instanceof LabelNode) continue;
            if (instruction instanceof JumpInsnNode) {
                labels.put(((JumpInsnNode) instruction).label, originalFailure);
            }
            if (instruction.getOpcode() == RETURN) {
                probe.instructions.add(new InsnNode(ICONST_2));
                probe.instructions.add(new InsnNode(IRETURN));
                break;
            }
            probe.instructions.add(instruction.clone(labels));
        }
        probe.instructions.add(originalFailure);
        probe.instructions.add(new InsnNode(ICONST_3));
        probe.instructions.add(new InsnNode(IRETURN));
        harness.methods.add(probe);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        harness.accept(writer);
        byte[] definition = writer.toByteArray();
        Class<?> type = new ClassLoader(getClass().getClassLoader()) {
            Class<?> define() { return defineClass(null, definition, 0, definition.length); }
        }.define();
        Object item = type.getConstructor().newInstance();
        java.lang.reflect.Method run = type.getMethod("probe", net.minecraft.item.ItemStack.class, net.minecraft.world.World.class, boolean.class);
        type.getField("cooldown").setInt(item, 12000);
        assertEquals(2, run.invoke(item, null, null, false));
        assertEquals(1, run.invoke(item, null, null, true));
        for (int ticks : new int[]{0, 1}) {
            type.getField("cooldown").setInt(item, ticks);
            assertEquals(3, run.invoke(item, null, null, false));
        }
        MethodNode wake = method(patched, "wakeUpMagic");
        assertTrue(java.util.Arrays.stream(wake.instructions.toArray()).anyMatch(ins -> ins instanceof IntInsnNode && ((IntInsnNode) ins).operand == 12000));
    }
}
