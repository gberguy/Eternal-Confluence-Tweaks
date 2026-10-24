package com.gberguy.ecpatches.core;

import java.io.InputStream;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class LostTabletReleaseLinkageTest {
    @Test
    void releasedRuntimeResolvesSrgApisWithoutClientOrTombstoneClasses() throws Exception {
        String release = System.getProperty("ecpatches.releaseJar"), fixtures = System.getProperty("ecpatches.releaseTestJar");
        assumeTrue(release != null && fixtures != null, "Release-remapped artifacts not supplied");
        Map<String, byte[]> definitions = new HashMap<>();
        for (String entry : new String[]{"com.gberguy.ecpatches.runtime.LostTabletDestinations", "net.minecraft.world.World",
                "net.minecraft.world.biome.Biome", "net.minecraft.util.registry.RegistryNamespaced", "net.minecraft.util.math.BlockPos",
                "net.minecraft.util.ResourceLocation"}) {
            try (JarFile jar = new JarFile(entry.startsWith("com.") ? release : fixtures);
                 InputStream input = jar.getInputStream(jar.getJarEntry(entry.replace('.', '/') + ".class"))) {
                java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                definitions.put(entry, output.toByteArray());
            }
        }
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("ovh.corail.tombstone.") || name.startsWith("net.minecraft.client.")) throw new ClassNotFoundException(name);
                if (!definitions.containsKey(name)) return super.loadClass(name, resolve);
                Class<?> type = findLoadedClass(name);
                byte[] data = definitions.get(name);
                if (type == null) type = defineClass(name, data, 0, data.length);
                if (resolve) resolveClass(type);
                return type;
            }
        };
        Class<?> worldType = loader.loadClass("net.minecraft.world.World"), posType = loader.loadClass("net.minecraft.util.math.BlockPos");
        Class<?> biomeType = loader.loadClass("net.minecraft.world.biome.Biome"), idType = loader.loadClass("net.minecraft.util.ResourceLocation");
        Object world = worldType.getConstructor().newInstance();
        Object origin = posType.getConstructor(int.class, int.class, int.class).newInstance(0, 70, 0);
        java.lang.reflect.Field registryField = java.util.Arrays.stream(biomeType.getFields()).filter(field -> Modifier.isStatic(field.getModifiers())).findFirst().get();
        Object registry = registryField.get(null);
        java.lang.reflect.Method register = java.util.Arrays.stream(registry.getClass().getMethods()).filter(method -> method.getParameterCount() == 3).findFirst().get();
        Object reef = biomeType.getConstructor().newInstance(), ocean = biomeType.getConstructor().newInstance();
        register.invoke(registry, 1, idType.getConstructor(String.class).newInstance("biomesoplenty:coral_reef"), reef);
        register.invoke(registry, 2, idType.getConstructor(String.class).newInstance("minecraft:ocean"), ocean);
        java.lang.reflect.Method exploration = loader.loadClass("com.gberguy.ecpatches.runtime.LostTabletDestinations").getDeclaredMethod(
                "exploration", worldType, posType, Random.class, BiFunction.class, double.class, boolean.class);
        exploration.setAccessible(true);
        worldType.getField("biomes").set(world, (Function<Object, Object>) pos -> reef);
        assertNotNull(exploration.invoke(null, world, origin, new Random(1), (BiFunction<Object, Object, Object>) (w, pos) -> pos, 10000.0, true));
        AtomicInteger queries = new AtomicInteger();
        worldType.getField("biomes").set(world, (Function<Object, Object>) pos -> { queries.incrementAndGet(); return ocean; });
        assertNull(exploration.invoke(null, world, origin, new Random(1), (BiFunction<Object, Object, Object>) (w, pos) -> pos, 10000.0, true));
        assertEquals(64, queries.get());
    }
}
