package com.gberguy.ecpatches.runtime;

import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

public class LostTabletDestinationsTest {
    private static Biome biome(String id) {
        Biome biome = new Biome();
        Biome.REGISTRY.register(0, new ResourceLocation(id), biome);
        return biome;
    }

    private static Random gaussians(double... draws) {
        return new Random() {
            private int index;
            @Override public double nextGaussian() { return draws[index++ % draws.length]; }
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"minecraft:plains", "minecraft:beaches", "minecraft:river", "minecraft:swampland",
            "biomesoplenty:coral_reef", "biomesoplenty:kelp_forest", "example:ocean", "example:deep_ocean"})
    void onlyTheTwoVanillaIdsAreExcluded(String id) {
        assertTrue(LostTabletDestinations.eligible(new ResourceLocation(id)));
        assertFalse(LostTabletDestinations.eligible(new ResourceLocation("minecraft:ocean")));
        assertFalse(LostTabletDestinations.eligible(new ResourceLocation("minecraft:deep_ocean")));
    }

    @Test
    void preservesGaussianScaleOffsetsAndOriginWithoutForcingAMinimum() {
        World world = new World();
        world.biomes = pos -> { throw new AssertionError("Disabled filter queried a biome"); };
        for (double distance : new double[]{10000, 250000, 10000000}) {
            BlockPos result = LostTabletDestinations.exploration(world, new BlockPos(10, 70, -20),
                    gaussians(1.25, -0.5), (w, p) -> p, distance, false);
            assertEquals((int) Math.floor(10 + distance * 1.25 + 500), result.getX());
            assertEquals(70, result.getY());
            assertEquals((int) Math.floor(-20 - distance * 0.5 + 500), result.getZ());
        }
        BlockPos near = LostTabletDestinations.exploration(world, new BlockPos(0, 70, 0),
                gaussians(-0.002), (w, p) -> p, 250000, false);
        assertEquals(0, near.getX());
        assertEquals(0, near.getZ());
    }

    @Test
    void filtersTheClampedDestinationAndRerollsFromTheOriginalOrigin() {
        World world = new World();
        Biome ocean = biome("minecraft:ocean"), deep = biome("minecraft:deep_ocean"), reef = biome("biomesoplenty:coral_reef");
        AtomicInteger queries = new AtomicInteger();
        world.biomes = pos -> {
            assertEquals(99, pos.getX());
            int attempt = queries.getAndIncrement();
            return attempt == 0 ? ocean : attempt == 1 ? deep : reef;
        };
        AtomicInteger clamps = new AtomicInteger();
        BlockPos result = LostTabletDestinations.exploration(world, new BlockPos(20, 70, 30), gaussians(1, -1), (w, pos) -> {
            assertSame(world, w);
            assertEquals(10520, pos.getX());
            assertEquals(-9470, pos.getZ());
            clamps.incrementAndGet();
            return new BlockPos(99, pos.getY(), pos.getZ());
        }, 10000, true);
        assertNotNull(result);
        assertEquals(3, queries.get());
        assertEquals(3, clamps.get());
    }

    @Test
    void oceanOnlyWorldHasBoundedWorkAndNoFallbackOceanDestination() {
        World world = new World();
        Biome ocean = biome("minecraft:ocean");
        AtomicInteger queries = new AtomicInteger();
        world.biomes = pos -> { queries.incrementAndGet(); return ocean; };
        assertNull(LostTabletDestinations.exploration(world, new BlockPos(0, 70, 0), gaussians(0),
                (w, p) -> p, 250000, true));
        assertEquals(LostTabletDestinations.MAX_ATTEMPTS, queries.get());
    }
}
