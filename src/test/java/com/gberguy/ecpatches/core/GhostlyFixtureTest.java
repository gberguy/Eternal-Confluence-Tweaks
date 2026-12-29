package com.gberguy.ecpatches.core;

import com.gberguy.ecpatches.core.patches.GhostlyPatches;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import static org.junit.jupiter.api.Assertions.*;

public class GhostlyFixtureTest {
    @TempDir Path directory;

    @Test
    void sourceAndMappingFollowIndividualOverridesBeforeDirectories() throws Exception {
        Properties properties = new Properties();
        Path original = Files.createDirectory(directory.resolve("original"));
        Path ghostly = Files.createDirectory(directory.resolve("ghostly"));
        Path mcp = Files.createDirectory(directory.resolve("mcp"));
        properties.setProperty("ecpatches.originalMods", original.toString());
        properties.setProperty("ecpatches.ghostlyMods", ghostly.toString());
        properties.setProperty("ecpatches.ghostlyMcp", mcp.toString());
        String name = "lycanitesmobs-1.12.2-2.0.8.10.jar";
        Path first = Files.createFile(original.resolve(name));
        Path second = Files.createFile(ghostly.resolve(name));
        Path selected = Files.write(directory.resolve("selected.jar"), new byte[]{1});
        Path mapped = Files.write(mcp.resolve(name), new byte[]{2});
        Path stamp = mcp.resolve(name + ".sha256");
        properties.setProperty("ecpatches.lycanitesJar", selected.toString());
        assertEquals(selected, ModFixtures.resolve(properties, "lycanitesJar", false));
        Class<org.opentest4j.TestAbortedException> missing = org.opentest4j.TestAbortedException.class;
        assertThrows(missing, () -> ModFixtures.resolve(properties, "lycanitesJar", true));
        Files.write(stamp, (ModFixtures.sha256(selected) + " " + ModFixtures.sha256(mapped)).getBytes(StandardCharsets.US_ASCII));
        assertEquals(mapped, ModFixtures.resolve(properties, "lycanitesJar", true));
        Files.write(mapped, new byte[]{3});
        assertThrows(missing, () -> ModFixtures.resolve(properties, "lycanitesJar", true));
        Files.write(mapped, new byte[]{2});
        Files.delete(selected);
        assertThrows(missing, () -> ModFixtures.resolve(properties, "lycanitesJar", false));
        assertThrows(missing, () -> ModFixtures.resolve(properties, "lycanitesJar", true));
        properties.remove("ecpatches.lycanitesJar");
        assertEquals(second, ModFixtures.resolve(properties, "lycanitesJar", false));
        assertThrows(missing, () -> ModFixtures.resolve(properties, "lycanitesJar", true));
        Files.delete(second);
        assertThrows(missing, () -> ModFixtures.resolve(properties, "lycanitesJar", false));
        properties.remove("ecpatches.ghostlyMods");
        assertEquals(first, ModFixtures.resolve(properties, "lycanitesJar", false));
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
        ClassNode owner = node(ModFixtures.read(patch, mcp));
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
                    ClassNode original = node(ModFixtures.read(patch, mcp));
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
        ClassNode original = node(ModFixtures.read(first, false));
        assertEquals(MethodPatch.Result.APPLIED, first.apply(original));
        assertEquals(MethodPatch.Result.APPLIED, second.apply(original));
        assertEquals(MethodPatch.Result.ALREADY_PRESENT, first.apply(original));
        assertEquals(MethodPatch.Result.ALREADY_PRESENT, second.apply(original));
    }

    @Test
    void ancientSwitchActivatesSharedGuardsWhenWizardrySwitchIsOff() throws Exception {
        MethodPatch patch = GhostlyPatches.create()[2];
        byte[] original = ModFixtures.read(patch, false);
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
