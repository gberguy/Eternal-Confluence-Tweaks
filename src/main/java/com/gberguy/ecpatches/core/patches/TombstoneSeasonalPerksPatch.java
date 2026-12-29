package com.gberguy.ecpatches.core.patches;

import com.gberguy.ecpatches.core.MethodFingerprint;
import com.gberguy.ecpatches.core.MethodPatch;
import com.gberguy.ecpatches.core.PatchId;
import java.util.Arrays;
import org.objectweb.asm.tree.*;

public final class TombstoneSeasonalPerksPatch extends MethodPatch {
    private static final String TIME = "ovh/corail/tombstone/helper/TimeHelper";
    private static final String EVENT = TIME + "$SpecialEvent";
    private static final String PERK = "ovh.corail.tombstone.perk.Perk";
    private static final Variant HALLOWEEN = new Variant(1, "4d172a41e7f2c8651a616883534b2ba3ab5e89f2cf2b8e3ac80c475885d6f7dd",
                    "fa48a4c7fd0d234a155e2870fff12b939dffe0ced69680ffed210d0cac3d6583");
    private static final Variant HALLOWEEN_EASTER_APRIL = new Variant(3, "1db58e74ce02dc74128847d5f63e373e4ddaef3602326f55d70c1fb88611c4a1",
                    "d52bd6d11b0d247a73eb185255423054e1fd2a40c7e6955cef1a9c9bf0b8783c");
    private static final Variant EASTER_APRIL = new Variant(2, "2f5e6d18d392ff310411fcb3f25b94b02de563ade2650c26244c872f80b0af1e",
                    "0c9b14a224a9079e69a97eb873946ad2371c685d00f998245de1783fc8b7dbd3");
    private final Variant[] variants;

    public static MethodPatch[] create() {
        return new MethodPatch[]{
            perk("Alchemist", HALLOWEEN_EASTER_APRIL, HALLOWEEN),
            perk("Concentration", EASTER_APRIL),
            perk("Jailer", new Variant(2, "681a9e8714f3542c33aeabe757aa9d08191da862cf57229b82736c8a5b95aa50",
                    "f9c201dddb0bec5448751531b4adb93d7743b0f9b9acd103053efb262a2ee8b7")),
            perk("MementoMori", EASTER_APRIL),
            perk("Scribe", HALLOWEEN),
            perk("ShadowWalker",
                new Variant(1, "591d6221cb649d766d8b3269c83b00541c666d215aed9107e775f0e8474afda8",
                    "3559f72b5eda7e11d215ac2c49764e5fa83caa95fbeee12c22d19b67adb34ad2"),
                new Variant(1, "a90c0e83614b96add64ff421b0a0641fdd10d6576a4235611d61fa328d088cdc",
                    "e77cc15bcad438bcaa2a60c4fe926f1b9570c7155bbb216e30fcae55d0ad01c6"),
                new Variant(1, "925c032855ab6f126383a5e9e415b441976af85c17a1246dd09f3116ecaa0efa",
                    "da089ae5e81dd1cde08d428be5ca34fb1ef178b24f3070346d68b7297046c486")),
            perk("TreasureSeeker",
                new Variant(1, "f500f558d2cba737820999e1ac42970f16d77999b60fcc49df733363181b5688",
                    "e39c2b78784b27187ee7d0dd9e69cbde757eb54403f17ca1a32f338222580307"),
                new Variant(1, "a5b861a8212faa4efb6ae265fd6b1b06abc7146fea2e566aba49428e2d96c88f",
                    "a33c9eceed2bfb107a2e8cc14fff2a53f1f9c7d22ebcb13b0527e50d91d7a206"),
                new Variant(1, "90771b10ba83596a196fa3b8bb4741bdfa075001331007f36f21646c50e8483b",
                    "47b2b6b1a2b9066bb60f0cb1fe7abca45f60f9342e8ea05a8468f7218953ec50"),
                new Variant(1, "9d5ccbd31db63118d2782426ee092ba7981ec81609627fb869fb5c338404b567",
                    "282bcc29f2f219156fb3fcbfb027dfc78b0f8af53278a9161d422e3995884ece")),
            perk("WitchDoctor", HALLOWEEN_EASTER_APRIL, HALLOWEEN),
            new TombstoneSeasonalPerksPatch("ovh.corail.tombstone.gui.ScreenKnowledge", "initBonusIcons",
                "(Lovh/corail/tombstone/api/capability/ITBCapability;)V",
                new Variant(4, "8f852dbfab1d2933be5bc88add4477bd3af6f5a9681fd562643d3d8611854f9f",
                    "040b3ca887c43c298e086d5414b9ee95e27b63f8d8d24690387a31edcb587e0c"),
                new Variant(4, "c9f946dfc6e4e278ea28f7342f375e40659144409a509c982127bf56b5c4da43",
                    "560f7b72d4f0a396c2c7fa12455194798b0b190fa1545739783431f7cd33127f"),
                new Variant(1, "8729aab8d8dafc802ba07ea8bc6ffb2d2a91665c3835dac462dfc46b789d80b4",
                    "71c1a7e313ab9f0c4d6b5b934f1ef009c1f8f70b506c65d76546825593569da1"),
                new Variant(1, "95ba2fd2017f406d88805989f6243b8d39cf80e9bd92c0ae1bf8e6e6742bc9e4",
                    "f988425121752aa9dcc6ca7b6d0ab4f9966566a7f9fea8daa6923fd1f379fb2c"))
        };
    }

    private static final class Variant {
        final int calls;
        final String original;
        final String fixed;

        Variant(int calls, String original, String fixed) {
            this.calls = calls;
            this.original = original;
            this.fixed = fixed;
        }
    }

    private static MethodPatch perk(String suffix, Variant... variants) {
        return new TombstoneSeasonalPerksPatch(PERK + suffix, "getLevelBonus",
                "(Lnet/minecraft/entity/player/EntityPlayer;)I", variants);
    }

    private TombstoneSeasonalPerksPatch(String owner, String method, String descriptor, Variant... variants) {
        super(PatchId.TOMBSTONE_SEASONAL_PERKS, owner, method, descriptor,
                Arrays.stream(variants).map(v -> v.original).toArray(String[]::new),
                Arrays.stream(variants).map(v -> v.fixed).toArray(String[]::new));
        this.variants = variants;
    }

    @Override
    protected boolean matchesWithoutTarget(ClassNode owner) {
        if (!"ovh/corail/tombstone/api/capability/Perk".equals(owner.superName)) return false;
        String maximum;
        if (className.equals(PERK + "Concentration")) {
            maximum = "a4c999e8a223b31efa6196af84185c337a42cbd91ae5d8913528e33848b32a10";
        } else if (className.equals(PERK + "MementoMori")) {
            maximum = "c96b8b7fca5ff6e158ece93a7814b586446ee6c51ef488baf200bfc07fd0d5b9";
        } else {
            return false;
        }
        boolean recognized = false;
        for (Object value : owner.methods) {
            MethodNode method = (MethodNode) value;
            if (methodName.equals(method.name)) return false;
            if ("getLevelMax".equals(method.name)) recognized = maximum.equals(MethodFingerprint.of(method));
        }
        return recognized;
    }

    @Override
    protected void edit(MethodNode method, boolean deobfuscated) {
        String original = MethodFingerprint.of(method);
        Variant variant = Arrays.stream(variants).filter(v -> v.original.equals(original)).findFirst().get();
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
        if (replaced != variant.calls || !variant.fixed.equals(MethodFingerprint.of(method))) {
            throw new IllegalStateException("Unexpected Tombstone seasonal bonus checks in " + className);
        }
    }
}
