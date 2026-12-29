package com.gberguy.ecpatches.core;

import com.gberguy.ecpatches.core.patches.TombstoneSeasonalPerksPatch;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class TombstoneSeasonalPerksTest implements Opcodes {
    private static final String ROOT = "ovh/corail/tombstone/";
    private static final String PLAYER = "net/minecraft/entity/player/EntityPlayer";
    private static final String ITEM = "net/minecraft/item/Item";
    private static final String STACK = "net/minecraft/item/ItemStack";
    private static final String SLOT = "net/minecraft/inventory/EntityEquipmentSlot";
    private static final String PERK = ROOT + "api/capability/Perk";
    private static final String CAP = ROOT + "capability/TBCapabilityDefault";
    private static final String TIME = ROOT + "helper/TimeHelper";
    private static final String EVENT = TIME + "$SpecialEvent";
    private static final String HAT = ROOT + "item/ItemChristmasHat";
    private static final String MASK = ROOT + "item/ItemRabbitMask";
    private static final Map<String, int[]> BONUSES = new LinkedHashMap<>();
    static {
        BONUSES.put("Alchemist", new int[]{0, 5, 5, 0, 5});
        BONUSES.put("Concentration", new int[]{0, 3, 0, 0, 3});
        BONUSES.put("Jailer", new int[]{0, 0, 5, 5, 0});
        BONUSES.put("MementoMori", new int[]{0, 3, 0, 0, 3});
        BONUSES.put("Scribe", new int[]{0, 0, 5, 0, 0});
        BONUSES.put("ShadowWalker", new int[]{0, 0, 0, 3, 0});
        BONUSES.put("TreasureSeeker", new int[]{0, 3, 3, 5, 3});
        BONUSES.put("WitchDoctor", new int[]{0, 5, 5, 0, 5});
    }
    @TempDir Path directory;
    private Path jarPath;
    private boolean legacy;

    @BeforeEach
    void fixture() throws Exception {
        String path = System.getProperty("ecpatches.tombstoneJar");
        assumeTrue(path != null, "Tombstone fixture not supplied");
        jarPath = java.nio.file.Paths.get(path);
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            legacy = jar.getJarEntry(MASK + ".class") != null;
        }
    }

    static boolean inheritsBonus(MethodPatch patch, ClassNode source) {
        return (patch.className.equals("ovh.corail.tombstone.perk.PerkConcentration")
                || patch.className.equals("ovh.corail.tombstone.perk.PerkMementoMori"))
                && source.methods.stream().noneMatch(value -> ((MethodNode) value).name.equals("getLevelBonus"));
    }

    @Test
    void coversEveryPerkBonusOverride() throws Exception {
        java.util.Set<String> expected = new java.util.HashSet<>(BONUSES.keySet());
        if (!legacy) expected.removeAll(Arrays.asList("Concentration", "MementoMori"));
        java.util.Set<String> actual = new java.util.HashSet<>();
        String prefix = ROOT + "perk/Perk";
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            for (java.util.jar.JarEntry entry : Collections.list(jar.entries())) {
                if (!entry.getName().startsWith(prefix) || !entry.getName().endsWith(".class")) continue;
                String name = entry.getName().substring(0, entry.getName().length() - 6);
                ClassNode perk = node(original(name));
                if (perk.methods.stream().anyMatch(value -> ((MethodNode) value).name.equals("getLevelBonus"))) {
                    actual.add(name.substring(prefix.length()));
                }
            }
        }
        assertEquals(expected, actual);
    }

    private byte[] original(String name) throws Exception {
        try (JarFile jar = new JarFile(jarPath.toFile()); InputStream input = jar.getInputStream(jar.getJarEntry(name + ".class"))) {
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }

    private static ClassNode node(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    private static byte[] bytes(ClassNode node) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static MethodNode method(ClassNode node, String name) {
        for (Object value : node.methods) if (((MethodNode) value).name.equals(name)) return (MethodNode) value;
        throw new AssertionError("Missing " + name);
    }

    private static ClassNode development(ClassNode node) {
        for (Object value : node.methods) {
            for (AbstractInsnNode instruction : ((MethodNode) value).instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (!call.owner.startsWith("net/minecraft/")) continue;
                if (call.name.equals("func_135052_a")) call.name = "format";
                if (call.name.equals("func_184582_a")) call.name = "getItemStackFromSlot";
                if (call.name.equals("func_77973_b")) call.name = "getItem";
            }
        }
        return node;
    }

    private PatchSettings settings(boolean enabled) throws Exception {
        Path file = directory.resolve("ect.cfg");
        Files.write(file, (PatchId.TOMBSTONE_SEASONAL_PERKS.key + "=" + enabled + "\n# keep\ncustom=unchanged\n").getBytes(StandardCharsets.UTF_8));
        PatchSettings settings = PatchSettings.read(file.toFile());
        byte[] rendered = Files.readAllBytes(file);
        assertTrue(new String(rendered, StandardCharsets.UTF_8).contains("# keep\ncustom=unchanged"));
        assertEquals(enabled, settings.enabled(PatchId.TOMBSTONE_SEASONAL_PERKS));
        assertTrue(settings.enabled(PatchId.TOMBSTONE_TABLET_STRUCTURE));
        PatchSettings.read(file.toFile());
        assertArrayEquals(rendered, Files.readAllBytes(file));
        return settings;
    }

    private static Map<String, String> otherMethods(ClassNode node, String target) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Object value : node.methods) {
            MethodNode method = (MethodNode) value;
            if (!method.name.equals(target)) result.put(method.name + method.desc, MethodFingerprint.of(method));
        }
        return result;
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void targetsOnlyBonusMethodsAndHolidayIconAndRecognizesRepeatedApplication(boolean enabled, boolean dev) throws Exception {
        PatchTransformer transformer = new PatchTransformer(settings(enabled));
        for (MethodPatch patch : TombstoneSeasonalPerksPatch.create()) {
            ClassNode source = node(original(patch.className.replace('.', '/')));
            if (dev) development(source);
            byte[] input = bytes(source);
            byte[] output = transformer.transform(patch.className, patch.className, input);
            if (inheritsBonus(patch, source)) {
                assertFalse(legacy);
                assertSame(input, output);
                assertEquals(MethodPatch.Result.ALREADY_PRESENT, patch.apply(source));
            } else if (!enabled) assertSame(input, output);
            else {
                assertNotSame(input, output);
                new ClassReader(output).accept(new CheckClassAdapter(new ClassWriter(0), true), 0);
                assertEquals(otherMethods(source, patch.methodName), otherMethods(node(output), patch.methodName));
                assertSame(output, transformer.transform(patch.className, patch.className, output));
                assertEquals(MethodPatch.Result.ALREADY_PRESENT, patch.apply(node(output)));
                for (AbstractInsnNode instruction : method(node(output), patch.methodName).instructions.toArray()) {
                    if (instruction instanceof MethodInsnNode) assertNotEquals(TIME, ((MethodInsnNode) instruction).owner);
                }
            }
        }
        for (String untouched : new String[]{CAP, PERK, TIME, EVENT, ROOT + "event/EventHandler", ROOT + "event/ClientEventHandler",
                HAT, legacy ? MASK : ROOT + "item/ItemChristmasGift", ROOT + "item/ItemLostTablet"}) {
            byte[] input = original(untouched);
            if (untouched.endsWith("ItemLostTablet")) {
                ClassNode output = node(transformer.transform(untouched.replace('/', '.'), untouched.replace('/', '.'), input));
                assertEquals(MethodFingerprint.of(method(node(input), "getLocation")), MethodFingerprint.of(method(output, "getLocation")));
            } else assertSame(input, transformer.transform(untouched.replace('/', '.'), untouched.replace('/', '.'), input));
        }
    }

    @Test
    void skipsChangedAndMissingTargetsWithoutPartialMethodEdits() throws Exception {
        PatchTransformer transformer = new PatchTransformer(settings(true));
        for (MethodPatch patch : TombstoneSeasonalPerksPatch.create()) {
            ClassNode changed = node(original(patch.className.replace('.', '/')));
            if (inheritsBonus(patch, changed)) {
                method(changed, "getLevelMax").instructions.insert(new InsnNode(NOP));
                assertEquals(MethodPatch.Result.UNSUPPORTED, patch.apply(changed));
                changed = node(original(patch.className.replace('.', '/')));
                changed.methods.add(new MethodNode(ACC_PUBLIC, patch.methodName, "()I", null, null));
                assertEquals(MethodPatch.Result.UNSUPPORTED, patch.apply(changed));
                continue;
            }
            method(changed, patch.methodName).instructions.insert(new InsnNode(NOP));
            assertEquals(MethodPatch.Result.UNSUPPORTED, patch.apply(changed));
            byte[] input = bytes(changed);
            assertSame(input, transformer.transform(patch.className, patch.className, input));
            changed.methods.remove(method(changed, patch.methodName));
            input = bytes(changed);
            assertSame(input, transformer.transform(patch.className, patch.className, input));
        }
    }

    public static class PolicyBridge {
        public static final PatchPolicySession CLIENT = new PatchPolicySession();
        public static PatchSettings local;
        public static PatchSettings settings() { return CLIENT.settings(local, true); }
        public static boolean active(String key) {
            for (PatchId id : PatchId.values()) if (id.key.equals(key)) return settings().enabled(id);
            throw new IllegalArgumentException(key);
        }
    }

    private void addTimeHelper(Map<String, byte[]> definitions) throws Exception {
        ClassNode time = node(original(TIME));
        time.methods.removeIf(value -> !Arrays.asList("<clinit>", "getSpecialEvent", "setSpecialEvent", "isDateAroundHalloween", "isDateAroundChristmas",
                "isDateAroundEaster", "isAprilFoolsDay").contains(((MethodNode) value).name));
        definitions.put(TIME, bytes(time));
        definitions.put(EVENT, original(EVENT));
    }

    private ClassLoader runtimeLoader(Map<String, byte[]> definitions, PatchSettings local, PatchSettings server) throws Exception {
        if (server != null) {
            String bridgeName = Type.getInternalName(PolicyBridge.class);
            ClassWriter bridge = new ClassWriter(0);
            try (InputStream input = getClass().getResourceAsStream("/" + bridgeName + ".class")) {
                new ClassReader(input).accept(new ClassRemapper(bridge,
                        new SimpleRemapper(bridgeName, "com/gberguy/ecpatches/runtime/PatchPolicyHooks")), 0);
            }
            definitions.put("com/gberguy/ecpatches/runtime/PatchPolicyHooks", bridge.toByteArray());
        }
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                byte[] definition = definitions.get(name.replace('.', '/'));
                if (definition == null && (name.startsWith("net.minecraft.client.") || name.startsWith("ovh.corail.tombstone.gui."))) {
                    throw new ClassNotFoundException(name);
                }
                if (definition == null) return super.loadClass(name, resolve);
                Class<?> type = findLoadedClass(name);
                if (type == null) type = defineClass(name, definition, 0, definition.length);
                if (resolve) resolveClass(type);
                return type;
            }
        };
        if (server != null) {
            Class<?> bridge = loader.loadClass("com.gberguy.ecpatches.runtime.PatchPolicyHooks");
            bridge.getField("local").set(null, local);
            PatchPolicySession session = (PatchPolicySession) bridge.getField("CLIENT").get(null);
            Object connection = new Object();
            session.observe(connection, true);
            assertTrue(session.accept(connection, server));
        }
        return loader;
    }

    public interface Alignment {
        int getAlignmentLevel();
    }

    public enum IconItem {
        GHOST, EXORCISM, PRAY_OF_PROTECTION, SKULL, REVIVE, christmas_gift;

        public IconStack getItemStack() { return new IconStack(this); }
    }

    public static class IconStack {
        final IconItem item;
        public IconStack(IconItem item) { this.item = item; }
    }

    public static class BonusIcon {
        final IconItem item;
        final List<String> tooltip;

        public BonusIcon(IconStack stack, List<String> tooltip) {
            this.item = stack.item;
            this.tooltip = tooltip;
        }
    }

    public static class IconScreen {
        public final List<BonusIcon> bonusIcons = new ArrayList<>();
        public final IconStack stackSkull = IconItem.SKULL.getItemStack();
        public final IconStack stackRevive = IconItem.REVIVE.getItemStack();
        public static final IconScreen GOLD = null;
        public static final IconScreen BOLD = null;
        public static String format(String key, Object... args) { return key; }
        public static String getRomanNumber(int level) { return Integer.toString(level); }
    }

    @Test
    void knowledgeIconsFollowServerPolicyAndPreserveAlignmentBonuses() throws Exception {
        String screen = ROOT + "gui/ScreenKnowledge";
        String name = screen.replace('/', '.');
        PatchSettings local = settings(true);
        byte[] output = new PatchTransformer(local, true).transform(name, name, original(screen));
        ClassNode harness = empty(screen, Type.getInternalName(IconScreen.class));
        ClassNode transformed = new ClassNode();
        new ClassReader(output).accept(transformed, ClassReader.EXPAND_FRAMES);
        for (Object value : transformed.methods) {
            MethodNode method = (MethodNode) value;
            if (method.name.equals("initBonusIcons") || method.name.startsWith("ect$original$")) harness.methods.add(method);
        }
        Map<String, String> names = new HashMap<>();
        names.put(screen + "$BonusIcon", Type.getInternalName(BonusIcon.class));
        names.put(ROOT + "api/capability/ITBCapability", Type.getInternalName(Alignment.class));
        names.put(STACK, Type.getInternalName(IconStack.class));
        for (String type : new String[]{ITEM, ROOT + "item/ItemAdvancement$IconType", ROOT + "item/ItemChristmasGift", ROOT + "registry/ModItems"}) {
            names.put(type, Type.getInternalName(IconItem.class));
        }
        for (String type : new String[]{"net/minecraft/client/resources/I18n", "net/minecraft/util/text/TextFormatting", ROOT + "helper/Helper"}) {
            names.put(type, Type.getInternalName(IconScreen.class));
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        development(harness).accept(new ClassRemapper(writer, new SimpleRemapper(names)));
        Map<String, byte[]> definitions = new HashMap<>();
        definitions.put(screen, writer.toByteArray());
        addTimeHelper(definitions);
        ClassLoader loader = runtimeLoader(definitions, local, settings(false));
        Class<?> eventType = loader.loadClass(EVENT.replace('/', '.'));
        Class<?> time = loader.loadClass(TIME.replace('/', '.'));
        Method setEvent = time.getMethod("setSpecialEvent", eventType);
        Class<?> bridge = loader.loadClass("com.gberguy.ecpatches.runtime.PatchPolicyHooks");
        PatchPolicySession session = (PatchPolicySession) bridge.getField("CLIENT").get(null);
        IconScreen gui = (IconScreen) loader.loadClass(name).getConstructor().newInstance();
        Method init = gui.getClass().getDeclaredMethod("initBonusIcons", Alignment.class);
        init.setAccessible(true);
        for (boolean enabled : new boolean[]{false, true, false}) {
            Object connection = new Object();
            session.observe(connection, true);
            assertTrue(session.accept(connection, settings(enabled)));
            for (Object event : eventType.getEnumConstants()) {
                setEvent.invoke(null, event);
                for (int level : new int[]{-1, 0, 1}) {
                    gui.bonusIcons.clear();
                    init.invoke(gui, (Alignment) () -> level);
                    List<IconItem> expected = new ArrayList<>();
                    if (!enabled && !Arrays.asList("NONE", "EASTER").contains(event.toString())) {
                        expected.add(event.toString().equals("CHRISTMAS") ? IconItem.christmas_gift : IconItem.GHOST);
                        assertTrue(gui.bonusIcons.get(0).tooltip.contains("tombstone.message.holiday_event_bonus"));
                    }
                    if (level != 0) expected.add(level < 0 ? IconItem.SKULL : IconItem.REVIVE);
                    expected.add(IconItem.EXORCISM);
                    if (level > 0) expected.add(IconItem.PRAY_OF_PROTECTION);
                    assertArrayEquals(expected.toArray(), gui.bonusIcons.stream().map(icon -> icon.item).toArray());
                    assertSame(event, time.getMethod("getSpecialEvent").invoke(null));
                }
            }
            session.end(connection);
        }
    }

    @ParameterizedTest
    @CsvSource({"false,false,false", "true,false,false", "false,true,false", "true,true,false",
            "false,false,true", "true,false,true", "false,true,true", "true,true,true"})
    void executesAllSeasonsAndEquipmentWithoutChangingEarnedLevelsOrSavedState(boolean enabled, boolean dev, boolean policy) throws Exception {
        PatchSettings local = settings(policy ? !enabled : enabled), server = settings(enabled);
        PatchTransformer transformer = new PatchTransformer(local, policy);
        Map<String, byte[]> definitions = runtimeDefinitions(transformer, dev);
        ClassLoader loader = runtimeLoader(definitions, local, policy ? server : null);
        Class<?> playerType = loader.loadClass(PLAYER.replace('/', '.'));
        Class<?> itemType = loader.loadClass(ITEM.replace('/', '.'));
        Class<?> stackType = loader.loadClass(STACK.replace('/', '.'));
        Class<?> perkType = loader.loadClass(PERK.replace('/', '.'));
        Class<?> capType = loader.loadClass(CAP.replace('/', '.'));
        Class<?> eventType = loader.loadClass(EVENT.replace('/', '.'));
        Object player = playerType.getConstructor().newInstance();
        Object capability = capType.getConstructor().newInstance();
        Class<?> config = loader.loadClass((ROOT + "config/ConfigTombstone").replace('/', '.'));
        for (String field : new String[]{"general", "player_death"}) {
            Field category = config.getField(field);
            Object value = category.getType().getConstructor().newInstance();
            category.set(null, value);
            category.getType().getField("value").setInt(value, field.equals("general") ? 40 : 60);
        }
        Field perksField = capType.getDeclaredField("perks");
        perksField.setAccessible(true);
        Map<Object, Integer> earned = (Map<Object, Integer>) perksField.get(capability);
        Field knowledge = capType.getDeclaredField("knowledge");
        knowledge.setAccessible(true);
        knowledge.setLong(capability, 123456);
        Method effective = capType.getMethod("getPerkLevelWithBonus", playerType, perkType);
        Method purchased = capType.getMethod("getPerkLevel", playerType, perkType);
        Method setEvent = loader.loadClass(TIME.replace('/', '.')).getMethod("setSpecialEvent", eventType);
        Object[] events = (Object[]) eventType.getMethod("values").invoke(null);
        String[] allEvents = {"NONE", "APRIL_FOOLS", "HALLOWEEN", "CHRISTMAS", "EASTER"};
        assertArrayEquals(legacy ? allEvents : new String[]{"NONE", "HALLOWEEN", "CHRISTMAS"},
                Arrays.stream(events).map(Object::toString).toArray(String[]::new));
        Class<?> items = loader.loadClass((ROOT + "registry/ModItems").replace('/', '.'));
        Object hat = loader.loadClass(HAT.replace('/', '.')).getConstructor().newInstance();
        items.getField("christmas_hat").set(null, hat);
        Object[] equipment = {itemType.getConstructor().newInstance(), hat};
        if (legacy) {
            Object mask = loader.loadClass(MASK.replace('/', '.')).getConstructor().newInstance();
            items.getField("rabbit_mask").set(null, mask);
            equipment = new Object[]{equipment[0], hat, mask};
        }
        for (int event = 0; event < events.length; event++) {
            setEvent.invoke(null, events[event]);
            int bonusIndex = Arrays.asList(allEvents).indexOf(events[event].toString());
            for (int gear = 0; gear < equipment.length; gear++) {
                playerType.getField("head").set(player, stackType.getConstructor(itemType).newInstance(equipment[gear]));
                for (Map.Entry<String, int[]> bonus : BONUSES.entrySet()) {
                    Object perk = loader.loadClass((ROOT + "perk/Perk" + bonus.getKey()).replace('/', '.')).getConstructor().newInstance();
                    int equipmentBonus = (bonus.getKey().equals("TreasureSeeker") && gear == 1)
                            || (bonus.getKey().equals("ShadowWalker") && gear == 2) ? 2 : 0;
                    int seasonal = enabled ? 0 : bonus.getValue()[bonusIndex];
                    int maximum = (Integer) perkType.getMethod("getLevelMax").invoke(perk);
                    assertEquals(equipmentBonus + seasonal, perkType.getMethod("getLevelBonus", playerType).invoke(perk, player));
                    for (int level = 0; level <= maximum; level++) {
                        earned.clear();
                        earned.put(perk, level);
                        Map<Object, Integer> before = new HashMap<>(earned);
                        assertEquals(level, purchased.invoke(capability, player, perk));
                        assertEquals(Math.min(level + equipmentBonus + seasonal, maximum), effective.invoke(capability, player, perk),
                                bonus.getKey() + ": " + events[event] + ", gear " + gear + ", earned " + level);
                        assertEquals(before, earned);
                        assertEquals(123456, knowledge.getLong(capability));
                    }
                }
            }
        }
    }

    private Map<String, byte[]> runtimeDefinitions(PatchTransformer transformer, boolean dev) throws Exception {
        Map<String, byte[]> definitions = new HashMap<>();
        for (String suffix : BONUSES.keySet()) {
            String name = ROOT + "perk/Perk" + suffix;
            ClassNode node = node(original(name));
            if (dev) development(node);
            node = node(transformer.transform(name.replace('/', '.'), name.replace('/', '.'), bytes(node)));
            node.methods.removeIf(value -> !Arrays.asList("getLevelBonus", "getLevelMax").contains(((MethodNode) value).name)
                    && !((MethodNode) value).name.startsWith("ect$original$"));
            node.fields.clear();
            node.methods.add(constructor(PERK));
            definitions.put(name, bytes(node));
        }
        ClassNode perk = node(original(PERK));
        perk.superName = "java/lang/Object";
        perk.interfaces.clear();
        perk.fields.clear();
        perk.methods.removeIf(value -> !Arrays.asList("getLevelBonus", "getLevelMax", "isDisabled").contains(((MethodNode) value).name));
        perk.methods.add(constructor("java/lang/Object"));
        definitions.put(PERK, bytes(perk));
        ClassNode capability = node(original(CAP));
        capability.interfaces.clear();
        capability.methods.removeIf(value -> !Arrays.asList("<init>", "getPerkLevel", "getPerkLevelWithBonus").contains(((MethodNode) value).name));
        definitions.put(CAP, bytes(capability));
        addTimeHelper(definitions);
        definitions.put(ROOT + "perk/PerkTreasureSeeker$1", original(ROOT + "perk/PerkTreasureSeeker$1"));
        definitions.put(ITEM, bytes(empty(ITEM, "java/lang/Object")));
        definitions.put(HAT, bytes(empty(HAT, ITEM)));
        if (legacy) definitions.put(MASK, bytes(empty(MASK, ITEM)));
        ClassNode slot = empty(SLOT, "java/lang/Object");
        slot.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "HEAD", "L" + SLOT + ";", null, null));
        definitions.put(SLOT, bytes(slot));
        ClassNode player = empty(PLAYER, "java/lang/Object");
        player.fields.add(new FieldNode(ACC_PUBLIC, "head", "L" + STACK + ";", null, null));
        MethodNode getHead = new MethodNode(ACC_PUBLIC, dev ? "getItemStackFromSlot" : "func_184582_a", "(L" + SLOT + ";)L" + STACK + ";", null, null);
        getHead.instructions.add(new VarInsnNode(ALOAD, 0));
        getHead.instructions.add(new FieldInsnNode(GETFIELD, PLAYER, "head", "L" + STACK + ";"));
        getHead.instructions.add(new InsnNode(ARETURN));
        player.methods.add(getHead);
        definitions.put(PLAYER, bytes(player));
        ClassNode stack = empty(STACK, "java/lang/Object");
        stack.fields.add(new FieldNode(ACC_PUBLIC, "item", "L" + ITEM + ";", null, null));
        MethodNode stackConstructor = constructor("java/lang/Object");
        stackConstructor.desc = "(L" + ITEM + ";)V";
        stackConstructor.instructions.insertBefore(stackConstructor.instructions.getLast(), new VarInsnNode(ALOAD, 0));
        stackConstructor.instructions.insertBefore(stackConstructor.instructions.getLast(), new VarInsnNode(ALOAD, 1));
        stackConstructor.instructions.insertBefore(stackConstructor.instructions.getLast(), new FieldInsnNode(PUTFIELD, STACK, "item", "L" + ITEM + ";"));
        stack.methods.add(stackConstructor);
        MethodNode getItem = new MethodNode(ACC_PUBLIC, dev ? "getItem" : "func_77973_b", "()L" + ITEM + ";", null, null);
        getItem.instructions.add(new VarInsnNode(ALOAD, 0));
        getItem.instructions.add(new FieldInsnNode(GETFIELD, STACK, "item", "L" + ITEM + ";"));
        getItem.instructions.add(new InsnNode(ARETURN));
        stack.methods.add(getItem);
        definitions.put(STACK, bytes(stack));
        ClassNode items = empty(ROOT + "registry/ModItems", "java/lang/Object");
        items.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "christmas_hat", "L" + HAT + ";", null, null));
        if (legacy) items.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "rabbit_mask", "L" + MASK + ";", null, null));
        definitions.put(items.name, bytes(items));
        ClassNode helper = empty(ROOT + "helper/EntityHelper", "java/lang/Object");
        MethodNode valid = new MethodNode(ACC_PUBLIC | ACC_STATIC, "isValidPlayer", "(L" + PLAYER + ";)Z", null, null);
        valid.instructions.add(new VarInsnNode(ALOAD, 0));
        valid.instructions.add(new MethodInsnNode(INVOKESTATIC, "java/util/Objects", "nonNull", "(Ljava/lang/Object;)Z", false));
        valid.instructions.add(new InsnNode(IRETURN));
        helper.methods.add(valid);
        definitions.put(helper.name, bytes(helper));
        String config = ROOT + "config/ConfigTombstone";
        ClassNode configNode = empty(config, "java/lang/Object");
        for (String[] category : new String[][]{{"general", "CatGeneral", "getChanceEnchantedGraveKey"},
                {"player_death", "CatPlayerDeath", "getXpLoss"}}) {
            String name = config + "$" + category[1];
            ClassNode type = empty(name, "java/lang/Object");
            type.fields.add(new FieldNode(ACC_PUBLIC, "value", "I", null, null));
            MethodNode value = new MethodNode(ACC_PUBLIC, category[2], "()I", null, null);
            value.instructions.add(new VarInsnNode(ALOAD, 0));
            value.instructions.add(new FieldInsnNode(GETFIELD, name, "value", "I"));
            value.instructions.add(new InsnNode(IRETURN));
            type.methods.add(value);
            definitions.put(name, bytes(type));
            configNode.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, category[0], "L" + name + ";", null, null));
        }
        definitions.put(config, bytes(configNode));
        ClassNode math = empty("net/minecraft/util/math/MathHelper", "java/lang/Object");
        MethodNode ceil = new MethodNode(ACC_PUBLIC | ACC_STATIC, "func_76143_f", "(D)I", null, null);
        ceil.instructions.add(new VarInsnNode(DLOAD, 0));
        ceil.instructions.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "ceil", "(D)D", false));
        ceil.instructions.add(new InsnNode(D2I));
        ceil.instructions.add(new InsnNode(IRETURN));
        math.methods.add(ceil);
        definitions.put(math.name, bytes(math));
        return definitions;
    }

    private static ClassNode empty(String name, String parent) {
        ClassNode node = new ClassNode();
        node.version = V1_8;
        node.access = ACC_PUBLIC;
        node.name = name;
        node.superName = parent;
        node.methods.add(constructor(parent));
        return node;
    }

    private static MethodNode constructor(String parent) {
        MethodNode constructor = new MethodNode(ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.instructions.add(new VarInsnNode(ALOAD, 0));
        constructor.instructions.add(new MethodInsnNode(INVOKESPECIAL, parent, "<init>", "()V", false));
        constructor.instructions.add(new InsnNode(RETURN));
        return constructor;
    }
}
