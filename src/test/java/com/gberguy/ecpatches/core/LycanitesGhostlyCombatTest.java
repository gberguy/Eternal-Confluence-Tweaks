package com.gberguy.ecpatches.core;

import com.gberguy.ecpatches.core.patches.GhostlyPatches;
import com.gberguy.ecpatches.runtime.GhostlyShape;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import net.minecraft.entity.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import static org.junit.jupiter.api.Assertions.*;

public class LycanitesGhostlyCombatTest implements Opcodes {
    @TempDir Path directory;

    public static class Policy {
        public static final PatchPolicySession CLIENT = new PatchPolicySession();
        public static PatchSettings local;
        public static boolean client;
        public static boolean active(String key) {
            assertEquals("ghostly", key);
            for (PatchId id : PatchId.values()) if (id.ghostly() && settings().enabled(id)) return true;
            return false;
        }
        public static PatchSettings settings() { return CLIENT.settings(local, client); }
        public static boolean shouldIgnore(Object mob, Object target) { return GhostlyShape.shouldIgnore(mob, target, settings()); }
    }

    private PatchSettings settings(PatchId enabled) throws Exception {
        StringBuilder content = new StringBuilder();
        for (PatchId id : PatchId.values()) content.append(id.key).append('=').append(id == enabled).append('\n');
        Path file = directory.resolve(enabled == null ? "none.cfg" : enabled.key + ".cfg");
        Files.write(file, content.toString().getBytes(StandardCharsets.UTF_8));
        return PatchSettings.read(file.toFile());
    }

    private static byte[] bytes(ClassNode owner) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        owner.accept(writer);
        byte[] output = writer.toByteArray();
        new ClassReader(output).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
        return output;
    }

    private static void counter(MethodNode method, String owner, String field, boolean result) {
        method.instructions.add(new VarInsnNode(ALOAD, 0));
        method.instructions.add(new InsnNode(DUP));
        method.instructions.add(new FieldInsnNode(GETFIELD, owner, field, "I"));
        method.instructions.add(new InsnNode(ICONST_1));
        method.instructions.add(new InsnNode(IADD));
        method.instructions.add(new FieldInsnNode(PUTFIELD, owner, field, "I"));
        if (result) method.instructions.add(new InsnNode(ICONST_1));
        method.instructions.add(new InsnNode(result ? IRETURN : RETURN));
    }

    private static void constructor(ClassNode owner) {
        MethodNode method = new MethodNode(ACC_PUBLIC, "<init>", "()V", null, null);
        method.instructions.add(new VarInsnNode(ALOAD, 0));
        method.instructions.add(new MethodInsnNode(INVOKESPECIAL, owner.superName, "<init>", "()V", false));
        method.instructions.add(new InsnNode(RETURN));
        owner.methods.add(method);
    }

    private Class<?> fixture() throws Exception {
        MethodPatch patch = GhostlyPatches.create()[7];
        byte[] input = GhostlyFixtureTest.fixture(patch, false);
        byte[] transformed = new PatchTransformer(settings(null), true).transform(patch.className, patch.className, input);
        ClassNode target = GhostlyFixtureTest.node(transformed);
        assertNotSame(input, transformed);
        assertTrue(PolicyMethodDispatch.installed(target, patch));
        assertTrue(PolicyMethodDispatch.installed(target, GhostlyPatches.create()[8]));
        ClassNode host = new ClassNode();
        host.version = V1_8;
        host.access = ACC_PUBLIC;
        host.name = target.name;
        host.superName = "net/minecraft/entity/EntityLiving";
        host.fields.add(new FieldNode(ACC_PUBLIC, "calls", "I", null, null));
        host.fields.add(new FieldNode(ACC_PUBLIC, "pickups", "I", null, null));
        constructor(host);
        for (Object entry : target.methods) {
            MethodNode method = (MethodNode) entry;
            if (!(method.name.equals("canAttackEntity") || method.name.equals("attackMelee")
                    || method.name.startsWith("ect$original$LYCANITES_GHOST$"))) continue;
            method.tryCatchBlocks.clear();
            method.localVariables = null;
            if (method.name.startsWith("ect$original$")) method.instructions.clear();
            else {
                LabelNode proceed = null;
                for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).name.equals("shouldIgnore")) {
                        proceed = ((JumpInsnNode) instruction.getNext()).label;
                        break;
                    }
                }
                assertNotNull(proceed);
                while (proceed.getNext() != null) method.instructions.remove(proceed.getNext());
                method.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
            }
            counter(method, host.name, "calls", true);
            host.methods.add(method);
        }
        MethodNode passenger = new MethodNode(ACC_PUBLIC, "func_184179_bs", "()Lnet/minecraft/entity/Entity;", null, null);
        passenger.instructions.add(new InsnNode(ACONST_NULL));
        passenger.instructions.add(new InsnNode(ARETURN));
        host.methods.add(passenger);
        MethodNode canPickup = new MethodNode(ACC_PUBLIC, "canPickupEntity", "(Lnet/minecraft/entity/EntityLivingBase;)Z", null, null);
        canPickup.instructions.add(new InsnNode(ICONST_1));
        canPickup.instructions.add(new InsnNode(IRETURN));
        host.methods.add(canPickup);
        MethodNode pickup = new MethodNode(ACC_PUBLIC, "pickupEntity", "(Lnet/minecraft/entity/EntityLivingBase;)V", null, null);
        counter(pickup, host.name, "pickups", false);
        host.methods.add(pickup);

        ClassNode raiko = new ClassNode();
        raiko.version = V1_8;
        raiko.access = ACC_PUBLIC;
        raiko.name = "com/lycanitesmobs/core/entity/creature/EntityRaiko";
        raiko.superName = "com/lycanitesmobs/core/entity/RideableCreatureEntity";
        constructor(raiko);
        String mods = System.getProperty("ecpatches.ghostlyMods");
        try (JarFile jar = new JarFile(Paths.get(mods, "lycanitesmobs-1.12.2-2.0.8.10.jar").toFile())) {
            ClassNode released = new ClassNode();
            new ClassReader(jar.getInputStream(jar.getJarEntry(raiko.name + ".class"))).accept(released, 0);
            for (Object entry : released.methods) {
                MethodNode method = (MethodNode) entry;
                if (method.name.equals("attackMelee")) raiko.methods.add(method);
            }
        }
        assertEquals(2, raiko.methods.size());
        Map<String, String> mappings = new HashMap<>();
        mappings.put(host.name, "ect/GhostlyCombatHost");
        mappings.put(raiko.name, "ect/GhostlyRaiko");
        mappings.put(raiko.superName, "ect/GhostlyCombatHost");
        mappings.put("com/gberguy/ecpatches/runtime/GhostlyShape", Type.getInternalName(Policy.class));
        mappings.put("com/gberguy/ecpatches/runtime/PatchPolicyHooks", Type.getInternalName(Policy.class));
        Map<String, byte[]> definitions = new HashMap<>();
        for (ClassNode source : new ClassNode[]{host, raiko}) {
            ClassNode renamed = new ClassNode();
            source.accept(new ClassRemapper(renamed, new SimpleRemapper(mappings)));
            definitions.put(renamed.name.replace('/', '.'), bytes(renamed));
        }
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] data = definitions.get(name);
                if (data == null) throw new ClassNotFoundException(name);
                return defineClass(name, data, 0, data.length);
            }
        };
        return loader.loadClass("ect.GhostlyRaiko");
    }

    @Test
    void releasedRaikoPickupRequiresAnAttackAllowedByTheEffectiveServerPolicy() throws Exception {
        Class<?> type = fixture();
        EntityLiving raiko = (EntityLiving) type.getConstructor().newInstance();
        raiko.registryKey = new ResourceLocation("lycanitesmobs:raiko");
        EntityPlayer player = new EntityPlayer();
        player.activePotion = Potion.registered = new Potion();
        java.lang.reflect.Method melee = type.getMethod("attackMelee", Entity.class, double.class);
        java.lang.reflect.Method eligibility = type.getMethod("canAttackEntity", EntityLivingBase.class);
        PatchSettings enabled = settings(PatchId.LYCANITES_GHOST), disabled = settings(null);
        Object first = new Object(), second = new Object(), vanilla = new Object();
        try {
            Policy.local = disabled;
            Policy.client = false;
            Policy.CLIENT.observe(first, true);
            assertTrue(Policy.CLIENT.accept(first, enabled));
            assertEquals(true, eligibility.invoke(raiko, player));
            Policy.client = true;
            assertEquals(false, eligibility.invoke(raiko, player));
            assertEquals(false, melee.invoke(raiko, player, 1.0));
            assertEquals(1, type.getField("calls").getInt(raiko));
            assertEquals(0, type.getField("pickups").getInt(raiko));
            Policy.local = enabled;
            Policy.CLIENT.observe(second, true);
            assertTrue(Policy.CLIENT.accept(second, disabled));
            assertEquals(true, eligibility.invoke(raiko, player));
            assertEquals(true, melee.invoke(raiko, player, 1.0));
            assertEquals(1, type.getField("pickups").getInt(raiko));
            assertFalse(Policy.CLIENT.accept(first, enabled));
            Policy.CLIENT.end(second);
            assertEquals(false, melee.invoke(raiko, player, 1.0));
            player.activePotion = null;
            assertEquals(true, melee.invoke(raiko, player, 1.0));
            player.activePotion = Potion.registered;
            Potion.registered = null;
            assertEquals(true, melee.invoke(raiko, player, 1.0));
            Potion.registered = player.activePotion;
            Policy.local = settings(PatchId.WIZARDRY_GHOST);
            assertEquals(true, melee.invoke(raiko, player, 1.0));
            Policy.local = enabled;
            assertEquals(true, melee.invoke(raiko, new EntityLiving(), 1.0));
            Policy.CLIENT.observe(vanilla, false);
            assertEquals(true, melee.invoke(raiko, player, 1.0));
        } finally {
            Policy.CLIENT.end(vanilla);
            Policy.CLIENT.end(second);
            Policy.CLIENT.end(first);
            Policy.client = false;
            Potion.registered = null;
        }
    }
}
