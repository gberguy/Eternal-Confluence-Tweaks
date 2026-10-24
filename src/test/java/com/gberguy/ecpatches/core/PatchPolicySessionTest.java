package com.gberguy.ecpatches.core;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

public class PatchPolicySessionTest {
    @TempDir Path directory;

    private PatchSettings settings(boolean enabled, int weight, int structure, int exploration) throws Exception {
        StringBuilder config = new StringBuilder();
        for (PatchId id : PatchId.values()) config.append(id.key).append('=').append(enabled).append('\n');
        config.append("villageWaystoneWeight=").append(weight).append("\nlostTabletStructureDistance=").append(structure)
                .append("\nlostTabletExplorationDistance=").append(exploration).append("\nastralPerkLevelFormula=prev + 2000 * i\n");
        Path file = directory.resolve("ect.cfg");
        Files.write(file, config.toString().getBytes(StandardCharsets.UTF_8));
        return PatchSettings.read(file.toFile());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void serverOverridesEverySharedFlagAndNumberWhileClientPreferencesStayLocal(boolean serverEnabled) throws Exception {
        PatchSettings local = settings(!serverEnabled, 42, 12345, 34567);
        PatchSettings server = settings(serverEnabled, 777, 1234567, 7654321);
        PatchPolicySession session = new PatchPolicySession();
        Object connection = new Object();
        session.observe(connection, true);
        assertTrue(session.waiting(connection));
        assertTrue(session.accept(connection, PatchSettings.decodePolicy(server.encodePolicy())));
        PatchSettings client = session.settings(local, true);
        for (PatchId id : PatchId.values()) assertEquals(id.clientOnly() ? !serverEnabled : serverEnabled, client.enabled(id), id.key);
        assertEquals(777, client.villageWaystoneWeight());
        assertEquals(serverEnabled ? 1234567 : 1000, client.lostTabletStructureDistance());
        assertEquals(serverEnabled ? 7654321 : 10000, client.lostTabletExplorationDistance());
        assertEquals("prev + 2000 * i", client.astralPerkLevelFormula());
        assertSame(local, session.settings(local, false));
        assertFalse(session.waiting(connection));
    }

    @Test
    void clearsPoliciesAcrossServersDisconnectsAndSinglePlayerAndRejectsStalePackets() throws Exception {
        PatchSettings local = settings(true, 10, 12345, 23456), server = settings(false, 99, 1000, 10000);
        PatchPolicySession session = new PatchPolicySession();
        Object first = new Object(), second = new Object(), vanilla = new Object();
        session.observe(first, true);
        assertTrue(session.accept(first, server));
        assertEquals(99, session.settings(local, true).villageWaystoneWeight());
        assertThrows(IllegalArgumentException.class, () -> session.accept(first, server));
        session.observe(second, true);
        assertTrue(session.waiting(second));
        assertEquals(3, session.settings(local, true).villageWaystoneWeight());
        assertFalse(session.accept(first, server));
        session.end(first);
        assertTrue(session.accept(second, local));
        session.end(second);
        assertSame(local, session.settings(local, true));
        session.observe(vanilla, false);
        for (PatchId id : PatchId.values()) if (!id.clientOnly()) assertFalse(session.settings(local, true).enabled(id));
        assertEquals(3, session.settings(local, true).villageWaystoneWeight());
        session.end(vanilla);
        session.observe(first, true);
        assertFalse(session.accept(first, server));
        assertSame(local, session.settings(local, true));
    }

    @Test
    void rejectsMalformedPoliciesAndDoesNotRewriteLocalConfiguration() throws Exception {
        PatchSettings server = settings(true, 100, 250000, 250000);
        Path file = directory.resolve("ect.cfg");
        byte[] original = Files.readAllBytes(file), valid = server.encodePolicy();
        assertThrows(IllegalArgumentException.class, () -> PatchSettings.decodePolicy(new byte[9000]));
        for (int length : new int[]{0, 10, valid.length - 1}) {
            byte[] truncated = Arrays.copyOf(valid, length);
            assertThrows(IllegalArgumentException.class, () -> PatchSettings.decodePolicy(truncated));
        }
        byte[] wrongVersion = valid.clone();
        wrongVersion[3] = 99;
        assertThrows(IllegalArgumentException.class, () -> PatchSettings.decodePolicy(wrongVersion));
        assertThrows(IllegalArgumentException.class, () -> PatchSettings.decodePolicy(Arrays.copyOf(valid, valid.length + 1)));
        PatchSettings.decodePolicy(valid);
        assertArrayEquals(original, Files.readAllBytes(file));
        String rendered = new String(original, StandardCharsets.UTF_8);
        assertFalse(rendered.toLowerCase().contains("restart"));
        assertFalse(rendered.contains("Use the same setting"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void playerSaturationCorrectionUsesReceivedPolicyInsteadOfTheClientSwitch(boolean enabled) throws Exception {
        PatchSettings local = settings(!enabled, 42, 10000, 10000), server = settings(enabled, 100, 250000, 250000);
        Object connection = new Object();
        PatchPolicySession session = com.gberguy.ecpatches.runtime.PatchPolicyHooks.CLIENT;
        session.observe(connection, true);
        assertTrue(session.accept(connection, server));
        try {
            net.minecraft.entity.player.EntityPlayer player = new net.minecraft.entity.player.EntityPlayer();
            player.world.isRemote = true;
            Field saturation = net.minecraft.util.FoodStats.class.getDeclaredField("foodSaturationLevel");
            saturation.setAccessible(true);
            saturation.setFloat(player.getFoodStats(), -5);
            new com.gberguy.ecpatches.runtime.SaturationGuardEvents(local).onPlayerTick(
                    new net.minecraftforge.fml.common.gameevent.TickEvent.PlayerTickEvent(
                            net.minecraftforge.fml.common.gameevent.TickEvent.Phase.END, player));
            assertEquals(enabled ? 0.0F : -5.0F, player.getFoodStats().getSaturationLevel());
        } finally {
            session.end(connection);
        }
    }
}
