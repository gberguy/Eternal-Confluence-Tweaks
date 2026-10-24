package net.minecraft.world;
public class World {
    public boolean isRemote;
    public java.util.function.Function<net.minecraft.util.math.BlockPos, net.minecraft.world.biome.Biome> biomes;
    public net.minecraft.world.biome.Biome getBiome(net.minecraft.util.math.BlockPos pos) { return biomes.apply(pos); }
}
