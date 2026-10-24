package net.minecraft.util.math;

public class BlockPos {
    private final int x, y, z;
    public BlockPos(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getZ() { return z; }
    public BlockPos add(double x, double y, double z) {
        return new BlockPos((int) Math.floor(this.x + x), (int) Math.floor(this.y + y), (int) Math.floor(this.z + z));
    }
}
