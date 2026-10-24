package com.gberguy.ecpatches.core.patches;

import com.gberguy.ecpatches.core.MethodFingerprint;
import com.gberguy.ecpatches.core.MethodPatch;
import com.gberguy.ecpatches.core.MinecraftNames;
import com.gberguy.ecpatches.core.PatchId;
import com.gberguy.ecpatches.core.PatchSettings;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

public final class TombstoneLostTabletPatch extends MethodPatch {
    public static final String TARGET = "ovh.corail.tombstone.item.ItemLostTablet";
    private static final String OWNER = TARGET.replace('.', '/');
    private static final String HELPER = "ovh/corail/tombstone/helper/Helper";
    private static final String HOOK = "com/gberguy/ecpatches/runtime/LostTabletDestinations";
    private static final String WORLD = "Lnet/minecraft/world/World;";
    private static final String POS = "Lnet/minecraft/util/math/BlockPos;";
    private static final String STACK = "Lnet/minecraft/item/ItemStack;";
    private static final String STRUCTURE_DESC = "(Lnet/minecraft/world/WorldServer;" + POS
            + "Lovh/corail/tombstone/helper/SupportStructures;Z)Lovh/corail/tombstone/helper/Location;";
    private static final String UPDATE_DESC = "(" + STACK + WORLD + "Lnet/minecraft/entity/Entity;IZ)V";
    private static final String[] WAKE_ORIGINAL = {"a9d467bd69344bb1f991d6e804846d28f51aa617f37e3dcec78f36ff6dda88ea", "c60d310cfa4b5bf57c48f406a1bd6cf1bf3ed869b5dac8f65fbcaf0ed1a23e33"};
    private static final String[] WAKE_FIXED = {"3c339971ab3c0b6cae15b92b682144c327096da37bc56c0f347cab44ffd0222c", "8edc9c5067286358e58d3d0502e6ba63b22798bace3be689daa8492751770e93"};
    private static final String[] UPDATE_ORIGINAL = {"6c260c745df95ad96deca5ee43001b4f2cd4db684175e490e9ab627ecdfa688f", "55d06ced790050d475c7f633e8159ad2f1b531d60d11caec58ba2e7fc68084de"};
    private static final String[] UPDATE_FIXED = {"76e6346e0f57ff86fb71f7e7448fb23979d461ed47134aa911b951d86b86e4d0", "786d576380253ff87bf0907a0a790425b871583808cb664a8c08922fc040ae5c"};
    private static final String[] HELPER_ORIGINAL = {"ed4036617444b563081d52c5b61cbb08c23b35cee22cd70718de26fe057276d4", "58aa04c23abb4ab6f3b359e13d355c15e907bb22717ffba225b3ebc101370b05"};
    private static final String[] HELPER_FIXED = {"18a138afb5fa056f772ca1b0a8fd2778b0d91b5283f9b4907c3d96454670781e", "b2c1215b028a10109a40622644916073b84f36edd9eff47fb3472d9e1ea0d33d"};

    private static final Properties NAMES = new Properties();
    static {
        try (InputStream input = TombstoneLostTabletPatch.class.getResourceAsStream("/ecpatches/tombstone-names.properties")) {
            if (input == null) throw new IllegalStateException("Missing Tombstone mappings");
            NAMES.load(input);
        } catch (IOException error) {
            throw new IllegalStateException(error);
        }
    }

    private static String tabletName(String srg, boolean deobfuscated) {
        return deobfuscated ? NAMES.getProperty(srg, name(srg, true)) : srg;
    }

    private static String canonical(String name) {
        for (String srg : NAMES.stringPropertyNames()) if (NAMES.getProperty(srg).equals(name)) return srg;
        return MinecraftNames.canonical(name);
    }

    public TombstoneLostTabletPatch() {
        super(PatchId.TOMBSTONE_TABLET_STRUCTURE, TARGET, "wakeUpMagic",
                "(Lnet/minecraft/entity/player/EntityPlayerMP;" + STACK + "I)Z", WAKE_ORIGINAL, WAKE_FIXED);
    }

    @Override
    public boolean enabled(PatchSettings settings) {
        return settings.enabled(PatchId.TOMBSTONE_TABLET_STRUCTURE)
                || settings.enabled(PatchId.TOMBSTONE_TABLET_EXPLORATION)
                || settings.enabled(PatchId.TOMBSTONE_TABLET_OCEANS);
    }

    @Override
    public int readerFlags() {
        return ClassReader.EXPAND_FRAMES;
    }

    private static MethodNode find(ClassNode owner, String name, String descriptor) {
        MethodNode found = null;
        for (Object value : owner.methods) {
            MethodNode method = (MethodNode) value;
            if ((method.name.equals(name) || MinecraftNames.canonical(method.name).equals(name) || method.name.equals(NAMES.getProperty(name))) && method.desc.equals(descriptor)) {
                if (found != null) return null;
                found = method;
            }
        }
        return found;
    }

    private static MethodNode structureSource() {
        try (InputStream input = TombstoneLostTabletPatch.class.getClassLoader().getResourceAsStream(HELPER + ".class")) {
            if (input == null) return null;
            ClassNode source = new ClassNode();
            new ClassReader(input).accept(source, 0);
            return find(source, "findNearestStructure", STRUCTURE_DESC);
        } catch (IOException | RuntimeException error) {
            return null;
        }
    }

    private static boolean matches(MethodNode method, String... fingerprints) {
        return method != null && java.util.Arrays.asList(fingerprints).contains(MethodFingerprint.of(method));
    }

    @Override
    protected boolean compatible(ClassNode owner, boolean fixed) {
        MethodNode update = find(owner, "func_77663_a", UPDATE_DESC);
        MethodNode clone = find(owner, "ect$findTabletStructure", STRUCTURE_DESC);
        if (fixed) return matches(update, UPDATE_FIXED) && matches(clone, HELPER_FIXED);
        return matches(update, UPDATE_ORIGINAL) && clone == null && matches(structureSource(), HELPER_ORIGINAL);
    }

    @Override
    protected void edit(MethodNode method, boolean deobfuscated) {
        throw new UnsupportedOperationException();
    }

    @Override
    protected void edit(ClassNode owner, MethodNode method, boolean deobfuscated) {
        deobfuscated = java.util.Arrays.stream(method.instructions.toArray()).anyMatch(instruction ->
                instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).name.equals("getServerWorld"));
        MethodNode clone = structureSource();
        if (!matches(clone, HELPER_ORIGINAL)) throw new IllegalStateException("Unsupported Tombstone structure helper");
        clone.name = "ect$findTabletStructure";
        clone.access = ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC;
        for (AbstractInsnNode instruction : clone.instructions.toArray()) {
            if (instruction instanceof LdcInsnNode && Double.valueOf(1000.0).equals(((LdcInsnNode) instruction).cst)) {
                clone.instructions.set(instruction, new MethodInsnNode(INVOKESTATIC, HOOK, "structureDistance", "()D", false));
            } else if (instruction instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.owner.startsWith("net/minecraft/")) call.name = tabletName(canonical(call.name), deobfuscated);
            } else if (instruction instanceof FieldInsnNode) {
                FieldInsnNode field = (FieldInsnNode) instruction;
                if (field.owner.startsWith("net/minecraft/")) field.name = tabletName(canonical(field.name), deobfuscated);
            }
        }
        owner.methods.add(clone);
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.owner.equals(HELPER) && call.name.equals("findNearestStructure")) {
                    call.owner = OWNER;
                    call.name = clone.name;
                }
            }
        }
        AbstractInsnNode start = null, end = null;
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (start == null && instruction instanceof TypeInsnNode && instruction.getOpcode() == NEW
                    && ((TypeInsnNode) instruction).desc.equals("ovh/corail/tombstone/helper/Location")) start = instruction;
            if (start != null && instruction instanceof VarInsnNode && instruction.getOpcode() == ASTORE
                    && ((VarInsnNode) instruction).var == 7) {
                end = instruction;
                break;
            }
        }
        if (start == null || end == null) throw new IllegalStateException("Missing Tombstone exploration branch");
        InsnList exploration = new InsnList();
        exploration.add(new VarInsnNode(ALOAD, 6));
        exploration.add(new VarInsnNode(ALOAD, 1));
        exploration.add(new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/entity/player/EntityPlayerMP",
                tabletName("func_180425_c", deobfuscated), "()" + POS, false));
        exploration.add(new FieldInsnNode(GETSTATIC, HELPER, "RANDOM", "Ljava/util/Random;"));
        exploration.add(new InvokeDynamicInsnNode("apply", "()Ljava/util/function/BiFunction;",
                new Handle(H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory",
                        "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;", false),
                Type.getMethodType("(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
                new Handle(H_INVOKESTATIC, HELPER, "getCloserValidPos", "(" + WORLD + POS + ")" + POS, false),
                Type.getMethodType("(" + WORLD + POS + ")" + POS)));
        exploration.add(new MethodInsnNode(INVOKESTATIC, HOOK, "exploration",
                "(" + WORLD + POS + "Ljava/util/Random;Ljava/util/function/BiFunction;)" + POS, false));
        exploration.add(new InsnNode(DUP));
        LabelNode selected = new LabelNode();
        exploration.add(new JumpInsnNode(IFNONNULL, selected));
        exploration.add(new InsnNode(POP));
        exploration.add(new VarInsnNode(ALOAD, 0));
        exploration.add(new VarInsnNode(ALOAD, 6));
        exploration.add(new VarInsnNode(ALOAD, 2));
        exploration.add(new IntInsnNode(SIPUSH, 12000));
        exploration.add(new MethodInsnNode(INVOKEVIRTUAL, OWNER, "setCooldown", "(" + WORLD + STACK + "I)V", false));
        exploration.add(new InsnNode(ICONST_0));
        exploration.add(new InsnNode(IRETURN));
        exploration.add(selected);
        exploration.add(new FrameNode(F_NEW, 7, new Object[]{OWNER, "net/minecraft/entity/player/EntityPlayerMP",
                "net/minecraft/item/ItemStack", INTEGER, INTEGER, "ovh/corail/tombstone/helper/SupportStructures",
                "net/minecraft/world/WorldServer"}, 1, new Object[]{"net/minecraft/util/math/BlockPos"}));
        exploration.add(new VarInsnNode(ASTORE, 7));
        exploration.add(new TypeInsnNode(NEW, "ovh/corail/tombstone/helper/Location"));
        exploration.add(new InsnNode(DUP));
        exploration.add(new VarInsnNode(ALOAD, 7));
        exploration.add(new VarInsnNode(ALOAD, 6));
        exploration.add(new MethodInsnNode(INVOKESPECIAL, "ovh/corail/tombstone/helper/Location", "<init>", "(" + POS + WORLD + ")V", false));
        exploration.add(new VarInsnNode(ASTORE, 7));
        method.instructions.insertBefore(start, exploration);
        AbstractInsnNode after = end.getNext();
        while (start != after) {
            AbstractInsnNode following = start.getNext();
            method.instructions.remove(start);
            start = following;
        }
        MethodNode update = find(owner, "func_77663_a", UPDATE_DESC);
        for (AbstractInsnNode instruction : update.instructions.toArray()) {
            if (!(instruction instanceof MethodInsnNode) || !((MethodInsnNode) instruction).name.equals("wakeUpMagic")) continue;
            JumpInsnNode failure = (JumpInsnNode) next(instruction);
            LabelNode originalFailure = failure.label;
            LabelNode deferred = new LabelNode();
            failure.label = deferred;
            InsnList guard = new InsnList();
            guard.add(deferred);
            guard.add(new FrameNode(F_NEW, 9, new Object[]{OWNER, "net/minecraft/item/ItemStack", "net/minecraft/world/World",
                    "net/minecraft/entity/Entity", INTEGER, INTEGER, "net/minecraft/entity/player/EntityPlayerMP", INTEGER, INTEGER}, 0, new Object[]{}));
            guard.add(new VarInsnNode(ALOAD, 0));
            guard.add(new VarInsnNode(ALOAD, 2));
            guard.add(new VarInsnNode(ALOAD, 1));
            guard.add(new MethodInsnNode(INVOKEVIRTUAL, OWNER, "getCooldown", "(" + WORLD + STACK + ")I", false));
            guard.add(new InsnNode(ICONST_1));
            guard.add(new JumpInsnNode(IF_ICMPLE, originalFailure));
            guard.add(new InsnNode(RETURN));
            update.instructions.insertBefore(originalFailure, guard);
            break;
        }
    }
}
