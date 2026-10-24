package com.gberguy.ecpatches.core;

import com.gberguy.ecpatches.core.patches.GhostlyTargetPatch;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

public final class PolicyMethodDispatch implements Opcodes {
    private static final String HOOK = "com/gberguy/ecpatches/runtime/PatchPolicyHooks";

    private PolicyMethodDispatch() { }

    private static String marker(MethodPatch patch) {
        return "ect$policy$" + patch.methodName + "$" + Integer.toHexString(patch.descriptor.hashCode());
    }

    public static boolean installed(ClassNode owner, MethodPatch patch) {
        for (Object value : owner.fields) {
            FieldNode field = (FieldNode) value;
            if (field.name.equals(marker(patch))) return field.desc.equals("I") && Integer.valueOf(1).equals(field.value);
        }
        return false;
    }

    private static ClassNode expanded(byte[] bytes) {
        ClassNode result = new ClassNode();
        new ClassReader(bytes).accept(result, ClassReader.EXPAND_FRAMES);
        return result;
    }

    private static MethodNode find(ClassNode node, String name, String descriptor) {
        for (Object value : node.methods) {
            MethodNode method = (MethodNode) value;
            if (name.equals(method.name) && descriptor.equals(method.desc)) return method;
        }
        return null;
    }

    private static boolean subscription(Object annotation) {
        String descriptor = ((AnnotationNode) annotation).desc;
        return descriptor.equals("Lnet/minecraftforge/fml/common/eventhandler/SubscribeEvent;")
                || descriptor.equals("Lnet/minecraftforge/fml/common/Mod$EventHandler;");
    }

    public static byte[] install(MethodPatch patch, byte[] original, byte[] fixed) {
        ClassNode before = expanded(original), after = expanded(fixed);
        boolean itf = (after.access & ACC_INTERFACE) != 0;
        List<MethodNode> copies = new ArrayList<>();
        for (Object value : new ArrayList<>(after.methods)) {
            MethodNode method = (MethodNode) value;
            MethodNode old = find(before, method.name, method.desc);
            if (old == null || MethodFingerprint.of(old).equals(MethodFingerprint.of(method))) continue;
            if (method.name.startsWith("<")) throw new IllegalStateException("Cannot dispatch a constructor");
            String copyName = "ect$original$" + patch.id.name() + "$" + method.name + "$" + Integer.toHexString(method.desc.hashCode());
            if (find(after, copyName, method.desc) != null) throw new IllegalStateException("Duplicate ECT original method");
            old.name = copyName;
            old.access = (method.access & ACC_STATIC) | ACC_SYNTHETIC | (itf ? ACC_PUBLIC : ACC_PRIVATE);
            if (old.visibleAnnotations != null) old.visibleAnnotations.removeIf(PolicyMethodDispatch::subscription);
            if (old.invisibleAnnotations != null) old.invisibleAnnotations.removeIf(PolicyMethodDispatch::subscription);
            copies.add(old);
            InsnList dispatch = new InsnList();
            dispatch.add(new LdcInsnNode(patch instanceof GhostlyTargetPatch ? "ghostly" : patch.id.key));
            dispatch.add(new MethodInsnNode(INVOKESTATIC, HOOK, "active", "(Ljava/lang/String;)Z", false));
            LabelNode enabled = new LabelNode();
            dispatch.add(new JumpInsnNode(IFNE, enabled));
            int slot = 0;
            List<Object> locals = new ArrayList<>();
            if ((method.access & ACC_STATIC) == 0) {
                dispatch.add(new VarInsnNode(ALOAD, 0));
                locals.add(after.name);
                slot = 1;
            }
            for (Type argument : Type.getArgumentTypes(method.desc)) {
                dispatch.add(new VarInsnNode(argument.getOpcode(ILOAD), slot));
                slot += argument.getSize();
                switch (argument.getSort()) {
                    case Type.OBJECT: locals.add(argument.getInternalName()); break;
                    case Type.ARRAY: locals.add(argument.getDescriptor()); break;
                    case Type.DOUBLE: locals.add(DOUBLE); break;
                    case Type.LONG: locals.add(LONG); break;
                    case Type.FLOAT: locals.add(FLOAT); break;
                    default: locals.add(INTEGER);
                }
            }
            int opcode = (method.access & ACC_STATIC) != 0 ? INVOKESTATIC : itf ? INVOKEINTERFACE : INVOKESPECIAL;
            dispatch.add(new MethodInsnNode(opcode, after.name, copyName, method.desc, itf));
            dispatch.add(new InsnNode(Type.getReturnType(method.desc).getOpcode(IRETURN)));
            dispatch.add(enabled);
            dispatch.add(new FrameNode(F_NEW, locals.size(), locals.toArray(), 0, new Object[]{}));
            method.instructions.insert(dispatch);
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if (call.owner.equals("com/gberguy/ecpatches/core/PatchSettings") && call.name.equals("current")) {
                        call.owner = HOOK;
                        call.name = "settings";
                    }
                }
            }
        }
        after.methods.addAll(copies);
        if (patch.id == PatchId.BLOOD_ARSENAL) {
            MethodNode item = find(after, patch.methodName, patch.descriptor);
            for (AbstractInsnNode instruction : item.instructions.toArray()) if (instruction.getOpcode() == ARETURN) {
                InsnList hook = new InsnList();
                hook.add(new VarInsnNode(ALOAD, 1));
                hook.add(new MethodInsnNode(INVOKESTATIC, "com/gberguy/ecpatches/runtime/PolicySlateItem", "adapt",
                        "(Lnet/minecraft/item/ItemBlock;Lnet/minecraft/block/Block;)Lnet/minecraft/item/ItemBlock;", false));
                item.instructions.insertBefore(instruction, hook);
            }
        }
        if (patch.id == PatchId.ROOTS) {
            for (String name : new String[]{"getState", "test"}) {
                for (Object value : after.methods) {
                    MethodNode method = (MethodNode) value;
                    if (!method.name.equals(name)) continue;
                    InsnList reset = new InsnList();
                    reset.add(new VarInsnNode(ALOAD, 0));
                    reset.add(new MethodInsnNode(INVOKESTATIC, HOOK, "roots", "(Ljava/lang/Object;)V", false));
                    method.instructions.insert(reset);
                }
            }
        }
        after.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC | ACC_FINAL | ACC_SYNTHETIC, marker(patch), "I", null, 1));
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        after.accept(writer);
        return writer.toByteArray();
    }
}
