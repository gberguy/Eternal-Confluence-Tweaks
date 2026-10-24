package com.gberguy.ecpatches.runtime;

import com.gberguy.ecpatches.core.PatchId;
import com.gberguy.ecpatches.core.PatchPolicySession;
import com.gberguy.ecpatches.core.PatchSettings;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarFile;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class PatchPolicyHooksTest {
    @TempDir Path directory;
    public enum TestSide {
        CLIENT, SERVER;
        public boolean isClient() { return this == CLIENT; }
        public boolean isServer() { return this == SERVER; }
    }
    public static class Common {
        public static TestSide physical = TestSide.CLIENT, logical = TestSide.CLIENT;
        public static Common instance() { return new Common(); }
        public TestSide getSide() { return physical; }
        public TestSide getEffectiveSide() { return logical; }
    }
    public static class Matcher {
        public Object state = new Object(), tester = new Object(), pairList = new Object();
        public boolean invalid = true;
    }
    public interface Named { String getName(); }
    public enum SlateType implements Named {
        FIRST, SECOND;
        public String getName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static class Block {
        public String getTranslationKey() { return "slate."; }
    }
    public static class Slate extends Block {
        public SlateType[] getTypes() { return SlateType.values(); }
    }
    public static class Stack {
        private final int damage;
        public Stack(int damage) { this.damage = damage; }
        public int getItemDamage() { return damage; }
    }
    public static class ItemBlock {
        private final Block block;
        private String name;
        public ItemBlock(Block block) { this.block = block; }
        public Block getBlock() { return block; }
        public int getMetadata(int damage) { return 0; }
        public boolean getHasSubtypes() { return false; }
        public String getTranslationKey(Stack stack) { return block.getTranslationKey(); }
        public String getRegistryName() { return name; }
        public ItemBlock setRegistryName(String name) { this.name = name; return this; }
    }

    private PatchSettings settings(boolean enabled) throws Exception {
        StringBuilder config = new StringBuilder();
        for (PatchId id : PatchId.values()) config.append(id.key).append('=').append(enabled).append('\n');
        Path file = directory.resolve("ect.cfg");
        Files.write(file, config.toString().getBytes(StandardCharsets.UTF_8));
        return PatchSettings.read(file.toFile());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sourceAndReleaseHooksUseServerPolicyAndResetCachedRootsAndRegisteredSlateBehavior(boolean release) throws Exception {
        PatchSettings local = settings(false), server = settings(true);
        Field current = PatchSettings.class.getDeclaredField("current");
        current.setAccessible(true);
        Object previous = current.get(null);
        current.set(null, local);
        try {
            Common.physical = TestSide.CLIENT;
            Common.logical = TestSide.CLIENT;
            ClassLoader loader = loader(release);
            Class<?> hooks = loader.loadClass("com.gberguy.ecpatches.runtime.PatchPolicyHooks");
            PatchPolicySession session = (PatchPolicySession) hooks.getField("CLIENT").get(null);
            assertEquals(true, hooks.getMethod("active", String.class).invoke(null, PatchId.MORECHIDS.key));
            assertEquals(false, hooks.getMethod("active", String.class).invoke(null, PatchId.ROOTS.key));
            Matcher matcher = new Matcher();
            hooks.getMethod("roots", Object.class).invoke(null, matcher);
            Class<?> slateType = loader.loadClass("arcaratus.bloodarsenal.block.BlockSlate");
            Block block = (Block) slateType.getConstructor().newInstance();
            ItemBlock original = new ItemBlock(block).setRegistryName("slates");
            Class<?> adapter = loader.loadClass("com.gberguy.ecpatches.runtime.PolicySlateItem");
            ItemBlock item = (ItemBlock) adapter.getMethod("adapt", ItemBlock.class, Block.class).invoke(null, original, block);
            assertNotSame(original, item);
            assertEquals("slates", item.getRegistryName());
            assertEquals(0, item.getMetadata(1));
            Object first = new Object(), second = new Object();
            session.observe(first, true);
            assertTrue(session.accept(first, server));
            assertEquals(true, hooks.getMethod("active", String.class).invoke(null, PatchId.ROOTS.key));
            hooks.getMethod("roots", Object.class).invoke(null, matcher);
            assertNull(matcher.state);
            assertNull(matcher.tester);
            assertNull(matcher.pairList);
            assertFalse(matcher.invalid);
            assertTrue(item.getHasSubtypes());
            assertEquals(1, item.getMetadata(1));
            assertEquals("slate.second", item.getTranslationKey(new Stack(100)));
            Common.logical = TestSide.SERVER;
            assertEquals(false, hooks.getMethod("active", String.class).invoke(null, PatchId.ROOTS.key));
            assertEquals(0, item.getMetadata(1));
            Common.logical = TestSide.CLIENT;
            session.observe(second, true);
            assertTrue(session.accept(second, local));
            assertFalse(item.getHasSubtypes());
            assertEquals(0, item.getMetadata(1));
            assertEquals("slate.", item.getTranslationKey(new Stack(1)));
            session.end(second);
            assertSame(local, hooks.getMethod("settings").invoke(null));
            Common.physical = TestSide.SERVER;
            assertSame(original, adapter.getMethod("adapt", ItemBlock.class, Block.class).invoke(null, original, block));
        } finally {
            current.set(null, previous);
            Common.physical = TestSide.CLIENT;
            Common.logical = TestSide.CLIENT;
        }
    }

    private ClassLoader loader(boolean release) throws Exception {
        Map<String, String> types = new HashMap<>();
        types.put("net/minecraftforge/fml/common/FMLCommonHandler", Type.getInternalName(Common.class));
        types.put("net/minecraftforge/fml/relauncher/Side", Type.getInternalName(TestSide.class));
        types.put("net/minecraft/block/Block", Type.getInternalName(Block.class));
        types.put("net/minecraft/item/ItemBlock", Type.getInternalName(ItemBlock.class));
        types.put("net/minecraft/item/ItemStack", Type.getInternalName(Stack.class));
        types.put("net/minecraft/util/IStringSerializable", Type.getInternalName(Named.class));
        types.put("net/minecraft/util/ResourceLocation", "java/lang/String");
        types.put(Type.getInternalName(Slate.class), "arcaratus/bloodarsenal/block/BlockSlate");
        Map<String, String> methods = new HashMap<>();
        methods.put("func_77614_k", "getHasSubtypes");
        methods.put("func_77647_b", "getMetadata");
        methods.put("func_77667_c", "getTranslationKey");
        methods.put("func_149739_a", "getTranslationKey");
        methods.put("func_179223_d", "getBlock");
        methods.put("func_77952_i", "getItemDamage");
        methods.put("func_176610_l", "getName");
        Remapper remapper = new Remapper() {
            @Override public String map(String name) { return types.getOrDefault(name, name); }
            @Override public String mapMethodName(String owner, String name, String descriptor) { return methods.getOrDefault(name, name); }
        };
        Map<String, byte[]> definitions = new HashMap<>();
        for (String name : new String[]{"com/gberguy/ecpatches/runtime/PatchPolicyHooks", "com/gberguy/ecpatches/runtime/PolicySlateItem", Type.getInternalName(Slate.class)}) {
            byte[] code;
            if (release && !name.equals(Type.getInternalName(Slate.class))) {
                String path = System.getProperty("ecpatches.releaseJar");
                assumeTrue(path != null, "Standalone release artifact not supplied");
                try (JarFile jar = new JarFile(path); InputStream input = jar.getInputStream(jar.getJarEntry(name + ".class"))) { code = read(input); }
            } else {
                try (InputStream input = getClass().getResourceAsStream("/" + name + ".class")) { code = read(input); }
            }
            ClassWriter writer = new ClassWriter(0);
            new ClassReader(code).accept(new ClassRemapper(writer, remapper), 0);
            definitions.put(types.getOrDefault(name, name).replace('/', '.'), writer.toByteArray());
        }
        return new ClassLoader(getClass().getClassLoader()) {
            @Override protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                byte[] bytes = definitions.get(name);
                if (bytes == null) {
                    if (name.startsWith("net.minecraft.client.") || name.startsWith("ovh.corail.tombstone.")) throw new ClassNotFoundException(name);
                    return super.loadClass(name, resolve);
                }
                Class<?> type = findLoadedClass(name);
                if (type == null) type = defineClass(name, bytes, 0, bytes.length);
                if (resolve) resolveClass(type);
                return type;
            }
        };
    }

    private static byte[] read(InputStream input) throws Exception {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toByteArray();
    }
}
