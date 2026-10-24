package com.gberguy.ecpatches.runtime;

import com.gberguy.ecpatches.core.PatchSettings;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static com.gberguy.ecpatches.runtime.AstralPerkNetworkTest.*;

public class AstralStartupPolicyTest {
    @TempDir Path directory;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void clientLocalFormulaDoesNotPreventJoiningButIntegratedServerValidatesItsOwnSetting(boolean release) throws Exception {
        Field current = PatchSettings.class.getDeclaredField("current");
        current.setAccessible(true);
        Object previous = current.get(null);
        try {
            Path config = directory.resolve("ect.cfg");
            Files.write(config, "astralPerkLevelFormulaEnabled=true\n".getBytes(StandardCharsets.UTF_8));
            current.set(null, PatchSettings.read(config.toFile()));
            Fixture fixture = new Fixture(release);
            Set<String> mods = (Set<String>) fixture.type(ModLoader.class).getField("mods").get(null);
            mods.add("astralsorcery");
            mods.add("astral-level-nerf");
            assertDoesNotThrow(() -> fixture.network.getMethod("initialize").invoke(null));
            InvocationTargetException error = assertThrows(InvocationTargetException.class,
                    () -> fixture.network.getMethod("startServer").invoke(null));
            assertTrue(error.getCause() instanceof IllegalStateException);
            assertTrue(error.getCause().getMessage().contains("Astral Level Nerf"));
            Files.write(config, "astralPerkLevelFormulaEnabled=false\n".getBytes(StandardCharsets.UTF_8));
            current.set(null, PatchSettings.read(config.toFile()));
            assertDoesNotThrow(() -> fixture.network.getMethod("startServer").invoke(null));
        } finally {
            current.set(null, previous);
        }
    }
}
