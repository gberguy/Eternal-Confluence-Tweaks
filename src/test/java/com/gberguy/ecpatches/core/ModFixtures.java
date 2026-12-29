package com.gberguy.ecpatches.core;

import com.gberguy.ecpatches.core.patches.GhostlyTargetPatch;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumSet;
import java.util.Properties;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

final class ModFixtures {
    private static final EnumSet<PatchId> ORIGINAL_MODS = EnumSet.of(PatchId.BLOOD_ARSENAL, PatchId.ROOTS,
            PatchId.MORECHIDS, PatchId.LYCANITES_MELEE, PatchId.LYCANITES_GHOST, PatchId.WITCHERY_VILLAGES_TORO_WALLS);
    private static final Properties NAMES = new Properties();

    static {
        try (InputStream input = ModFixtures.class.getResourceAsStream("/fixtures.properties")) {
            NAMES.load(input);
        } catch (IOException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    private ModFixtures() { }

    private static String key(MethodPatch patch) {
        switch (patch.id) {
            case BLOOD_ARSENAL: return "bloodArsenalJar";
            case ROOTS: return "rootsJar";
            case MORECHIDS: return "morechidsJar";
            case LYCANITES_MELEE:
            case LYCANITES_GHOST: return "lycanitesJar";
            case WIZARDRY_GHOST: return "wizardryJar";
            case TORO_GHOST: return "toroQuestJar";
            case WITCHERY_VILLAGES_TORO_WALLS: return "witcheryWallsJar";
            case TOMBSTONE_SEASONAL_PERKS:
            case TOMBSTONE_TABLET_STRUCTURE: return "tombstoneJar";
            case NUTRITION_LUNCHBOX: return "nutritionJar";
            case VFP_FOOD:
            case VFP_FOOD_VALUES: return "vfpJar";
            case WAYSTONES_VILLAGE: return "waystonesJar";
            default: throw new AssertionError("Missing fixture mapping for " + patch.id);
        }
    }

    static boolean usesOriginalMods(MethodPatch patch) {
        return !(patch instanceof GhostlyTargetPatch) && ORIGINAL_MODS.contains(patch.id);
    }

    static Path path(MethodPatch patch, boolean mcp) throws IOException {
        if (patch.className.startsWith("net.minecraft.")) {
            return supplied(mcp ? "minecraftMcp" : "minecraftSrg");
        }
        return resolve(System.getProperties(), key(patch), mcp && patch instanceof GhostlyTargetPatch);
    }

    static Path resolve(Properties properties, String key, boolean mapped) throws IOException {
        String override = properties.getProperty("ecpatches." + key);
        String directory = null;
        if ("lycanitesJar".equals(key) || "wizardryJar".equals(key) || "toroQuestJar".equals(key)) {
            directory = properties.getProperty("ecpatches.ghostlyMods");
        }
        if (directory == null && ("bloodArsenalJar".equals(key) || "rootsJar".equals(key)
                || "morechidsJar".equals(key) || "lycanitesJar".equals(key) || "witcheryWallsJar".equals(key))) {
            directory = properties.getProperty("ecpatches.originalMods");
        }
        assumeTrue(override != null || directory != null, key + " fixture not supplied");
        String name = NAMES.getProperty(key);
        Path source = override != null ? Paths.get(override) : Paths.get(directory, name);
        assumeTrue(Files.isRegularFile(source), "Missing fixture " + source);
        if (!mapped) return source;
        String mcp = properties.getProperty("ecpatches.ghostlyMcp");
        assumeTrue(mcp != null, "ghostlyMcp fixture not supplied");
        Path target = Paths.get(mcp, name);
        Path stamp = Paths.get(mcp, name + ".sha256");
        assumeTrue(Files.isRegularFile(target), "Missing mapped fixture " + target);
        assumeTrue(Files.isRegularFile(stamp) && new String(Files.readAllBytes(stamp), StandardCharsets.US_ASCII)
                .equals(sha256(source) + " " + sha256(target)), "Unverified or stale mapping " + source + " -> " + target);
        return target;
    }

    static String sha256(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
            return String.format("%064x", new BigInteger(1, digest.digest()));
        } catch (NoSuchAlgorithmException error) {
            throw new AssertionError(error);
        }
    }

    private static Path supplied(String key) {
        String path = System.getProperty("ecpatches." + key);
        assumeTrue(path != null, key + " fixture not supplied");
        return Paths.get(path);
    }

    static byte[] patched(MethodPatch patch) throws IOException {
        Path path = supplied("patchedMods").resolve(NAMES.getProperty(key(patch)));
        assumeTrue(Files.isRegularFile(path), "Missing Bansoukou fixture " + path);
        return read(path, patch);
    }

    static byte[] read(MethodPatch patch, boolean mcp) throws IOException {
        return read(path(patch, mcp), patch);
    }

    private static byte[] read(Path path, MethodPatch patch) throws IOException {
        try (JarFile jar = new JarFile(path.toFile())) {
            JarEntry entry = jar.getJarEntry(patch.className.replace('.', '/') + ".class");
            assertNotNull(entry, patch.className + " missing from " + path);
            try (InputStream input = jar.getInputStream(entry)) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                return output.toByteArray();
            }
        }
    }
}
