package com.gberguy.ecpatches.core;

import com.gberguy.ecpatches.core.patches.GhostlyPatches;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class GhostlyFixtureTest {
    @TempDir Path directory;
    static byte[] fixture(MethodPatch patch, boolean mcp) throws Exception {
        Path jar;
        if (patch.className.startsWith("net.minecraft.")) {
            String path = System.getProperty(mcp ? "ecpatches.minecraftMcp" : "ecpatches.minecraftSrg");
            assumeTrue(path != null, "Minecraft fixture not supplied");
            jar = Paths.get(path);
        } else {
            String directory = System.getProperty(mcp ? "ecpatches.ghostlyMcp" : "ecpatches.ghostlyMods");
            assumeTrue(directory != null, "Ghostly mod fixtures not supplied");
            jar = Paths.get(directory, patch.className.startsWith("electroblob.") ? "ElectroblobsWizardry-4.3.19.jar"
                    : patch.className.startsWith("com.lycanitesmobs.") ? "lycanitesmobs-1.12.2-2.0.8.10.jar" : "ToroQuest-Revamped-3-25-2022-fix.jar");
        }
        try (JarFile zip = new JarFile(jar.toFile());
             InputStream input = zip.getInputStream(zip.getJarEntry(patch.className.replace('.', '/') + ".class"))) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }

    static ClassNode node(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    static MethodNode method(ClassNode node, MethodPatch patch) {
        for (Object entry : node.methods) {
            MethodNode method = (MethodNode) entry;
            if (MinecraftNames.canonical(method.name).equals(patch.methodName) && method.desc.equals(patch.descriptor)) return method;
        }
        throw new AssertionError("Missing target method");
    }

    static ClassNode recompiledTarget(boolean mcp) throws Exception {
        MethodPatch patch = GhostlyPatches.create()[0];
        ClassNode owner = node(fixture(patch, mcp));
        MethodNode method = method(owner, patch);
        AbstractInsnNode start = null;
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction.getOpcode() == Opcodes.ILOAD && ((VarInsnNode) instruction).var == 3) start = instruction;
        }
        assertNotNull(start);
        List<MethodInsnNode> calls = new ArrayList<>();
        for (AbstractInsnNode instruction = start; instruction != null; instruction = instruction.getNext()) {
            if (instruction instanceof MethodInsnNode) calls.add((MethodInsnNode) instruction);
        }
        assertEquals(2, calls.size());
        while (start.getNext() != null) method.instructions.remove(start.getNext());
        LabelNode yes = new LabelNode(), no = new LabelNode(), end = new LabelNode();
        method.instructions.add(new JumpInsnNode(Opcodes.IFEQ, yes));
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        method.instructions.add(calls.get(0).clone(new HashMap<LabelNode, LabelNode>()));
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        method.instructions.add(calls.get(1).clone(new HashMap<LabelNode, LabelNode>()));
        method.instructions.add(new JumpInsnNode(Opcodes.IFEQ, no));
        method.instructions.add(yes);
        method.instructions.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        method.instructions.add(new InsnNode(Opcodes.ICONST_1));
        method.instructions.add(new JumpInsnNode(Opcodes.GOTO, end));
        method.instructions.add(no);
        method.instructions.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        method.instructions.add(new InsnNode(Opcodes.ICONST_0));
        method.instructions.add(end);
        method.instructions.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[]{Opcodes.INTEGER}));
        method.instructions.add(new InsnNode(Opcodes.IRETURN));
        method.localVariables = null;
        return owner;
    }

    @TestFactory
    Stream<DynamicTest> acceptsVerifiedRecompiledTargetWithPolicyDispatchAndStillRejectsUnknownCode() {
        return Stream.of(false, true).map(mcp -> DynamicTest.dynamicTest(mcp ? "MCP recompiled target" : "SRG recompiled target", () -> {
            MethodPatch patch = GhostlyPatches.create()[0];
            ClassNode original = recompiledTarget(mcp);
            assertEquals(mcp ? "461d46f15b430c6456ea2614ebbb7193e9882f954abd057de6ebacd4578303ce"
                    : "a7c9407d0e419173e89f052d440d4c926b2a6de622bdd4f6dcae8dd67af5e497", MethodFingerprint.of(method(original, patch)));
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            original.accept(writer);
            byte[] input = writer.toByteArray();
            byte[] output = new PatchTransformer(PatchSettings.original(), true).transform(patch.className, patch.className, input);
            assertNotSame(input, output);
            assertTrue(PolicyMethodDispatch.installed(node(output), patch));
            new ClassReader(output).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
            assertSame(output, new PatchTransformer(PatchSettings.original(), true).transform(patch.className, patch.className, output));
            method(original, patch).instructions.insert(new InsnNode(Opcodes.NOP));
            assertEquals(MethodPatch.Result.UNSUPPORTED, patch.apply(original));
        }));
    }

    @TestFactory
    Stream<DynamicTest> guardsBothNameEnvironmentsAndPreservesOriginalLogic() {
        return Arrays.stream(GhostlyPatches.create()).flatMap(patch -> Stream.of(false, true).map(mcp ->
                DynamicTest.dynamicTest(patch.className + "#" + patch.methodName + (mcp ? " MCP" : " SRG"), () -> {
                    ClassNode original = node(fixture(patch, mcp));
                    String before = MethodFingerprint.of(method(original, patch));
                    assertEquals(MethodPatch.Result.APPLIED, patch.apply(original));
                    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                    original.accept(writer);
                    new ClassReader(writer.toByteArray()).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
                    assertEquals(MethodPatch.Result.ALREADY_PRESENT, patch.apply(node(writer.toByteArray())));
                    MethodNode modified = method(original, patch);
                    LabelNode end = null;
                    for (AbstractInsnNode instruction : modified.instructions.toArray()) {
                        if (instruction instanceof JumpInsnNode) { end = ((JumpInsnNode) instruction).label; break; }
                    }
                    assertNotNull(end);
                    while (modified.instructions.getFirst() != end) modified.instructions.remove(modified.instructions.getFirst());
                    modified.instructions.remove(end);
                    modified.instructions.remove(modified.instructions.getFirst());
                    assertEquals(before, MethodFingerprint.of(modified));
                    modified.instructions.insert(new InsnNode(Opcodes.NOP));
                    assertEquals(MethodPatch.Result.UNSUPPORTED, patch.apply(original));
                })));
    }

    @Test
    void sharedWizardryClassCanReceiveBothGuards() throws Exception {
        MethodPatch[] patches = GhostlyPatches.create();
        MethodPatch first = patches[2], second = patches[3];
        ClassNode original = node(fixture(first, false));
        assertEquals(MethodPatch.Result.APPLIED, first.apply(original));
        assertEquals(MethodPatch.Result.APPLIED, second.apply(original));
        assertEquals(MethodPatch.Result.ALREADY_PRESENT, first.apply(original));
        assertEquals(MethodPatch.Result.ALREADY_PRESENT, second.apply(original));
    }

    @Test
    void ancientSwitchActivatesSharedGuardsWhenWizardrySwitchIsOff() throws Exception {
        MethodPatch patch = GhostlyPatches.create()[2];
        byte[] original = fixture(patch, false);
        for (PatchId enabled : new PatchId[]{PatchId.ANCIENT_GHOST, PatchId.WIZARDRY_GHOST, PatchId.TORO_GHOST}) {
            StringBuilder config = new StringBuilder();
            for (PatchId id : PatchId.values()) config.append(id.key).append('=').append(id == enabled).append('\n');
            Path file = directory.resolve(enabled.key + ".cfg");
            Files.write(file, config.toString().getBytes(StandardCharsets.UTF_8));
            PatchTransformer transformer = new PatchTransformer(PatchSettings.read(file.toFile()));
            byte[] result = transformer.transform(patch.className, patch.className, original);
            if (enabled == PatchId.TORO_GHOST) assertSame(original, result);
            else {
                assertNotSame(original, result);
                assertEquals(MethodPatch.Result.ALREADY_PRESENT, GhostlyPatches.create()[2].apply(node(result)));
                assertEquals(MethodPatch.Result.ALREADY_PRESENT, GhostlyPatches.create()[3].apply(node(result)));
            }
        }
    }
}
