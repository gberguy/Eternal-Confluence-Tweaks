package com.gberguy.ecpatches.runtime;

import com.gberguy.ecpatches.core.PatchId;
import com.gberguy.ecpatches.core.PatchPolicySession;
import com.gberguy.ecpatches.core.PatchSettings;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraftforge.fml.common.FMLCommonHandler;

public final class PatchPolicyHooks {
    public static final PatchPolicySession CLIENT = new PatchPolicySession();
    private static final Map<Object, Boolean> ROOTS = new WeakHashMap<>();

    private PatchPolicyHooks() { }

    public static boolean physicalClient() {
        return FMLCommonHandler.instance().getSide().isClient();
    }

    public static PatchSettings settings() {
        return CLIENT.settings(PatchSettings.current(), physicalClient() && FMLCommonHandler.instance().getEffectiveSide().isClient());
    }

    public static boolean active(String key) {
        PatchSettings settings = settings();
        if (key.equals("ghostly")) {
            for (PatchId id : PatchId.values()) if (id.ghostly() && settings.enabled(id)) return true;
            return false;
        }
        for (PatchId id : PatchId.values()) if (id.key.equals(key)) {
            if (id == PatchId.TOMBSTONE_TABLET_STRUCTURE) return settings.enabled(id)
                    || settings.enabled(PatchId.TOMBSTONE_TABLET_EXPLORATION) || settings.enabled(PatchId.TOMBSTONE_TABLET_OCEANS);
            if (id == PatchId.MORECHIDS && physicalClient() && !FMLCommonHandler.instance().getEffectiveSide().isServer()) {
                return CLIENT.settings(PatchSettings.current(), true) == PatchSettings.current() || settings.enabled(id);
            }
            return settings.enabled(id);
        }
        throw new IllegalArgumentException("Unknown ECT policy " + key);
    }

    public static synchronized void roots(Object matcher) {
        boolean enabled = settings().enabled(PatchId.ROOTS);
        Boolean previous = ROOTS.put(matcher, enabled);
        if (previous == null || previous == enabled) return;
        try {
            for (String name : new String[]{"state", "tester", "pairList", "invalid"}) {
                Class<?> owner = matcher.getClass();
                Field field = null;
                while (owner != null && field == null) {
                    try { field = owner.getDeclaredField(name); }
                    catch (NoSuchFieldException missing) { owner = owner.getSuperclass(); }
                }
                if (field == null) throw new NoSuchFieldException(name);
                field.setAccessible(true);
                if (name.equals("invalid")) field.setBoolean(matcher, false);
                else field.set(matcher, null);
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot reset Roots matcher for server policy", error);
        }
    }
}
