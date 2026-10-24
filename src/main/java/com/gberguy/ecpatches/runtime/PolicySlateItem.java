package com.gberguy.ecpatches.runtime;

import com.gberguy.ecpatches.core.PatchId;
import net.minecraft.block.Block;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IStringSerializable;
import net.minecraft.util.ResourceLocation;

public final class PolicySlateItem extends ItemBlock {
    private final Object[] types;

    private PolicySlateItem(Block block) throws ReflectiveOperationException {
        super(block);
        types = (Object[]) block.getClass().getMethod("getTypes").invoke(block);
    }

    public static ItemBlock adapt(ItemBlock original, Block block) {
        if (!PatchPolicyHooks.physicalClient() || !block.getClass().getName().equals("arcaratus.bloodarsenal.block.BlockSlate")) return original;
        if (original instanceof PolicySlateItem) return original;
        try {
            PolicySlateItem item = new PolicySlateItem(block);
            Object name = original.getClass().getMethod("getRegistryName").invoke(original);
            item.getClass().getMethod("setRegistryName", ResourceLocation.class).invoke(item, name);
            return item;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot install server-controlled Blood Arsenal slate item", error);
        }
    }

    @Override
    public boolean getHasSubtypes() {
        return types.length > 1 && PatchPolicyHooks.settings().enabled(PatchId.BLOOD_ARSENAL);
    }

    @Override
    public int getMetadata(int damage) {
        return PatchPolicyHooks.settings().enabled(PatchId.BLOOD_ARSENAL) ? damage : super.getMetadata(damage);
    }

    @Override
    public String getTranslationKey(ItemStack stack) {
        if (!PatchPolicyHooks.settings().enabled(PatchId.BLOOD_ARSENAL)) return super.getTranslationKey(stack);
        int index = Math.max(0, Math.min(stack.getItemDamage(), types.length - 1));
        return getBlock().getTranslationKey() + ((IStringSerializable) types[index]).getName();
    }
}
