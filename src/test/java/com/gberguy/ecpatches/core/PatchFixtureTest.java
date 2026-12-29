package com.gberguy.ecpatches.core;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class PatchFixtureTest {
    @TempDir Path directory;
    private PatchTransformer transformer;

    @BeforeEach
    void setup() {
        transformer = new PatchTransformer(PatchSettings.read(directory.resolve("patches.cfg").toFile()));
    }

    private static Stream<MethodPatch> patches() {
        return PatchTransformer.patches().values().stream().filter(ModFixtures::usesOriginalMods);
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

    private static MethodNode target(ClassNode node, MethodPatch patch) {
        for (Object value : node.methods) {
            MethodNode method = (MethodNode) value;
            if (MinecraftNames.canonical(method.name).equals(patch.methodName) && method.desc.equals(patch.descriptor)) return method;
        }
        throw new AssertionError("Missing target method");
    }

    private static Map<String, String> otherMethods(ClassNode node, MethodPatch patch) {
        Map<String, String> methods = new LinkedHashMap<>();
        MethodNode target = target(node, patch);
        for (Object value : node.methods) {
            MethodNode method = (MethodNode) value;
            if (method != target) methods.put(method.name + method.desc, MethodFingerprint.of(method));
        }
        return methods;
    }

    @TestFactory
    Stream<DynamicTest> transformsOnceAndPreservesOtherMethods() {
        return patches().map(patch -> DynamicTest.dynamicTest(patch.id.name(), () -> {
            byte[] original = ModFixtures.read(patch, false);
            byte[] output = transformer.transform(patch.className, patch.className, original);
            assertNotSame(original, output);
            new ClassReader(output).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
            assertEquals(MethodPatch.Result.ALREADY_PRESENT, patch.apply(node(output)));
            assertEquals(otherMethods(node(original), patch), otherMethods(node(output), patch));
            assertSame(output, transformer.transform(patch.className, patch.className, output));
        }));
    }

    @TestFactory
    Stream<DynamicTest> skipsChangedOrRemovedMethods() {
        return patches().map(patch -> DynamicTest.dynamicTest(patch.id.name(), () -> {
            ClassNode changed = node(ModFixtures.read(patch, false));
            target(changed, patch).instructions.insert(new InsnNode(Opcodes.NOP));
            byte[] input = bytes(changed);
            assertSame(input, transformer.transform(patch.className, patch.className, input));
            changed.methods.remove(target(changed, patch));
            input = bytes(changed);
            assertSame(input, transformer.transform(patch.className, patch.className, input));
        }));
    }

    @TestFactory
    Stream<DynamicTest> switchesAreIndependent() {
        return patches().map(disabled -> DynamicTest.dynamicTest(disabled.id.name(), () -> {
            Path file = directory.resolve(disabled.id.name() + ".cfg");
            Files.write(file, (disabled.id.key + "=false\n").getBytes(StandardCharsets.UTF_8));
            PatchTransformer configured = new PatchTransformer(PatchSettings.read(file.toFile()));
            for (MethodPatch patch : PatchTransformer.patches().values()) {
                if (!ModFixtures.usesOriginalMods(patch)) continue;
                byte[] input = ModFixtures.read(patch, false);
                byte[] output = configured.transform(patch.className, patch.className, input);
                if (patch == disabled) assertSame(input, output);
                else assertNotSame(input, output);
            }
        }));
    }

    @TestFactory
    Stream<DynamicTest> supportsDevelopmentNames() {
        return patches().map(patch -> DynamicTest.dynamicTest(patch.id.name(), () -> {
            Properties mappings = new Properties();
            byte[] input = developmentInput(patch, mappings);
            byte[] output = transformer.transform(patch.className, patch.className, input);
            assertNotSame(input, output);
            new ClassReader(output).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
            assertEquals(MethodPatch.Result.ALREADY_PRESENT, patch.apply(node(output)));
            for (AbstractInsnNode instruction : target(node(output), patch).instructions.toArray()) {
                if (instruction instanceof MethodInsnNode) assertFalse(mappings.containsKey(((MethodInsnNode) instruction).name));
                if (instruction instanceof FieldInsnNode) assertFalse(mappings.containsKey(((FieldInsnNode) instruction).name));
            }
        }));
    }

    private static byte[] developmentInput(MethodPatch patch, Properties mappings) throws Exception {
        try (InputStream input = PatchFixtureTest.class.getResourceAsStream("/ecpatches/minecraft-names.properties")) {
            mappings.load(input);
        }
        ClassNode original = node(ModFixtures.read(patch, false));
        for (Object value : original.methods) {
            MethodNode method = (MethodNode) value;
            method.name = mappings.getProperty(method.name, method.name);
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    call.name = mappings.getProperty(call.name, call.name);
                } else if (instruction instanceof FieldInsnNode) {
                    FieldInsnNode field = (FieldInsnNode) instruction;
                    field.name = mappings.getProperty(field.name, field.name);
                }
            }
        }
        return bytes(original);
    }

    @TestFactory
    Stream<DynamicTest> matchesBansoukouInBothNameEnvironments() {
        assumeTrue(System.getProperty("ecpatches.patchedMods") != null, "Bansoukou fixtures not supplied");
        return patches().map(patch -> DynamicTest.dynamicTest(patch.id.name(), () -> {
            byte[] replacement = ModFixtures.patched(patch);
            String expected = MethodFingerprint.of(target(node(replacement), patch));
            for (byte[] input : new byte[][]{ModFixtures.read(patch, false), developmentInput(patch, new Properties())}) {
                byte[] output = transformer.transform(patch.className, patch.className, input);
                assertEquals(expected, MethodFingerprint.of(target(node(output), patch)));
            }
            assertSame(replacement, transformer.transform(patch.className, patch.className, replacement));
        }));
    }
}
