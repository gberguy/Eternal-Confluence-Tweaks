package com.gberguy.ecpatches.core.patches;

import com.gberguy.ecpatches.core.MethodPatch;
import com.gberguy.ecpatches.core.PatchId;
import org.objectweb.asm.tree.*;

public final class TombstoneSeasonalPerksPatch extends MethodPatch {
    private static final String TIME = "ovh/corail/tombstone/helper/TimeHelper";
    private static final String EVENT = TIME + "$SpecialEvent";
    private final int expectedCalls;

    public static MethodPatch[] create() {
        return new MethodPatch[]{
            perk("Alchemist", 3, "1db58e74ce02dc74128847d5f63e373e4ddaef3602326f55d70c1fb88611c4a1", "d52bd6d11b0d247a73eb185255423054e1fd2a40c7e6955cef1a9c9bf0b8783c"),
            perk("Concentration", 2, "2f5e6d18d392ff310411fcb3f25b94b02de563ade2650c26244c872f80b0af1e", "0c9b14a224a9079e69a97eb873946ad2371c685d00f998245de1783fc8b7dbd3"),
            perk("Jailer", 2, "681a9e8714f3542c33aeabe757aa9d08191da862cf57229b82736c8a5b95aa50", "f9c201dddb0bec5448751531b4adb93d7743b0f9b9acd103053efb262a2ee8b7"),
            perk("MementoMori", 2, "2f5e6d18d392ff310411fcb3f25b94b02de563ade2650c26244c872f80b0af1e", "0c9b14a224a9079e69a97eb873946ad2371c685d00f998245de1783fc8b7dbd3"),
            perk("Scribe", 1, "4d172a41e7f2c8651a616883534b2ba3ab5e89f2cf2b8e3ac80c475885d6f7dd", "fa48a4c7fd0d234a155e2870fff12b939dffe0ced69680ffed210d0cac3d6583"),
            new TombstoneSeasonalPerksPatch("ovh.corail.tombstone.perk.PerkShadowWalker", "getLevelBonus", "(Lnet/minecraft/entity/player/EntityPlayer;)I", 1,
                    new String[]{"591d6221cb649d766d8b3269c83b00541c666d215aed9107e775f0e8474afda8", "a90c0e83614b96add64ff421b0a0641fdd10d6576a4235611d61fa328d088cdc"},
                    "3559f72b5eda7e11d215ac2c49764e5fa83caa95fbeee12c22d19b67adb34ad2", "e77cc15bcad438bcaa2a60c4fe926f1b9570c7155bbb216e30fcae55d0ad01c6"),
            new TombstoneSeasonalPerksPatch("ovh.corail.tombstone.perk.PerkTreasureSeeker", "getLevelBonus", "(Lnet/minecraft/entity/player/EntityPlayer;)I", 1,
                    new String[]{"f500f558d2cba737820999e1ac42970f16d77999b60fcc49df733363181b5688", "a5b861a8212faa4efb6ae265fd6b1b06abc7146fea2e566aba49428e2d96c88f"},
                    "e39c2b78784b27187ee7d0dd9e69cbde757eb54403f17ca1a32f338222580307", "a33c9eceed2bfb107a2e8cc14fff2a53f1f9c7d22ebcb13b0527e50d91d7a206"),
            perk("WitchDoctor", 3, "1db58e74ce02dc74128847d5f63e373e4ddaef3602326f55d70c1fb88611c4a1", "d52bd6d11b0d247a73eb185255423054e1fd2a40c7e6955cef1a9c9bf0b8783c"),
            new TombstoneSeasonalPerksPatch("ovh.corail.tombstone.gui.ScreenKnowledge", "initBonusIcons", "(Lovh/corail/tombstone/api/capability/ITBCapability;)V", 4,
                    new String[]{"8f852dbfab1d2933be5bc88add4477bd3af6f5a9681fd562643d3d8611854f9f", "c9f946dfc6e4e278ea28f7342f375e40659144409a509c982127bf56b5c4da43"},
                    "040b3ca887c43c298e086d5414b9ee95e27b63f8d8d24690387a31edcb587e0c", "560f7b72d4f0a396c2c7fa12455194798b0b190fa1545739783431f7cd33127f")
        };
    }

    private static MethodPatch perk(String suffix, int calls, String original, String fixed) {
        return new TombstoneSeasonalPerksPatch("ovh.corail.tombstone.perk.Perk" + suffix, "getLevelBonus",
                "(Lnet/minecraft/entity/player/EntityPlayer;)I", calls, new String[]{original}, fixed);
    }

    private TombstoneSeasonalPerksPatch(String owner, String method, String descriptor, int calls,
            String[] original, String... fixed) {
        super(PatchId.TOMBSTONE_SEASONAL_PERKS, owner, method, descriptor, original, fixed);
        expectedCalls = calls;
    }

    @Override
    protected void edit(MethodNode method, boolean deobfuscated) {
        int replaced = 0;
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (!(instruction instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) instruction;
            if (call.getOpcode() != INVOKESTATIC || !call.owner.equals(TIME)) continue;
            if (call.name.equals("getSpecialEvent") && call.desc.equals("()L" + EVENT + ";")) {
                method.instructions.set(call, new FieldInsnNode(GETSTATIC, EVENT, "NONE", "L" + EVENT + ";"));
            } else if (call.desc.equals("()Z") && (call.name.equals("isDateAroundHalloween")
                    || call.name.equals("isDateAroundChristmas") || call.name.equals("isDateAroundEaster")
                    || call.name.equals("isAprilFoolsDay"))) {
                method.instructions.set(call, new InsnNode(ICONST_0));
            } else {
                continue;
            }
            replaced++;
        }
        if (replaced != expectedCalls) throw new IllegalStateException("Unexpected Tombstone seasonal bonus checks in " + className);
    }
}
