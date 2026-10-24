package com.gberguy.ecpatches.runtime;

import com.gberguy.ecpatches.core.PatchId;
import com.gberguy.ecpatches.core.PatchSettings;
import java.util.Random;
import java.util.function.BiFunction;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

public final class LostTabletDestinations {
    public static final int MAX_ATTEMPTS = 64;

    private LostTabletDestinations() { }

    public static double structureDistance() {
        return PatchPolicyHooks.settings().lostTabletStructureDistance();
    }

    public static BlockPos exploration(World world, BlockPos origin, Random random,
            BiFunction<World, BlockPos, BlockPos> clamp) {
        PatchSettings settings = PatchPolicyHooks.settings();
        return exploration(world, origin, random, clamp, settings.lostTabletExplorationDistance(),
                settings.enabled(PatchId.TOMBSTONE_TABLET_OCEANS));
    }

    static BlockPos exploration(World world, BlockPos origin, Random random,
            BiFunction<World, BlockPos, BlockPos> clamp, double distance, boolean excludeOceans) {
        for (int attempt = 0; attempt < (excludeOceans ? MAX_ATTEMPTS : 1); attempt++) {
            BlockPos candidate = clamp.apply(world, origin.add(random.nextGaussian() * distance + 500.0,
                    0.0, random.nextGaussian() * distance + 500.0));
            if (!excludeOceans || eligible(Biome.REGISTRY.getNameForObject(world.getBiome(candidate)))) return candidate;
        }
        return null;
    }

    static boolean eligible(ResourceLocation biome) {
        return !new ResourceLocation("minecraft", "ocean").equals(biome)
                && !new ResourceLocation("minecraft", "deep_ocean").equals(biome);
    }
}
