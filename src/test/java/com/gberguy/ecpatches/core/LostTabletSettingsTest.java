package com.gberguy.ecpatches.core;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

public class LostTabletSettingsTest {
    @TempDir Path directory;

    private PatchSettings read(String contents) throws Exception {
        Path file = directory.resolve("ect.cfg");
        Files.write(file, contents.getBytes(StandardCharsets.UTF_8));
        PatchSettings settings = PatchSettings.read(file.toFile());
        byte[] rendered = Files.readAllBytes(file);
        PatchSettings.read(file.toFile());
        assertArrayEquals(rendered, Files.readAllBytes(file));
        return settings;
    }

    @Test
    void defaultsAndIndependentToggles() throws Exception {
        PatchSettings defaults = read("");
        assertEquals(250000, defaults.lostTabletStructureDistance());
        assertEquals(250000, defaults.lostTabletExplorationDistance());
        for (int mask = 0; mask < 8; mask++) {
            boolean structure = (mask & 1) != 0, exploration = (mask & 2) != 0, ocean = (mask & 4) != 0;
            PatchSettings settings = read("tombstoneLostTabletStructureDistance=" + structure
                    + "\ntombstoneLostTabletExplorationDistance=" + exploration + "\ntombstoneLostTabletExcludeOceans=" + ocean
                    + "\nlostTabletStructureDistance=123456\nlostTabletExplorationDistance=654321\n# keep\ncustom=value\n");
            assertEquals(structure ? 123456 : 1000, settings.lostTabletStructureDistance());
            assertEquals(exploration ? 654321 : 10000, settings.lostTabletExplorationDistance());
            assertEquals(ocean, settings.enabled(PatchId.TOMBSTONE_TABLET_OCEANS));
            assertTrue(new String(Files.readAllBytes(directory.resolve("ect.cfg")), StandardCharsets.UTF_8).contains("# keep\ncustom=value"));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1000, 250000, 10000000})
    void acceptsStructureRange(int distance) throws Exception {
        assertEquals(distance, read("lostTabletStructureDistance=" + distance).lostTabletStructureDistance());
    }

    @ParameterizedTest
    @ValueSource(ints = {10000, 250000, 10000000})
    void acceptsExplorationRange(int distance) throws Exception {
        assertEquals(distance, read("lostTabletExplorationDistance=" + distance).lostTabletExplorationDistance());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "999", "1.5", "invalid", "10000001", "9999999999999999"})
    void invalidStructureValueDisablesOnlyItsDistance(String value) throws Exception {
        PatchSettings settings = read("lostTabletStructureDistance=" + value);
        for (PatchId id : PatchId.values()) assertEquals(id != PatchId.TOMBSTONE_TABLET_STRUCTURE, settings.enabled(id));
        assertEquals(1000, settings.lostTabletStructureDistance());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "9999", "1.5", "invalid", "10000001", "9999999999999999"})
    void invalidExplorationValueLeavesOceanFilterActive(String value) throws Exception {
        PatchSettings settings = read("lostTabletExplorationDistance=" + value);
        for (PatchId id : PatchId.values()) assertEquals(id != PatchId.TOMBSTONE_TABLET_EXPLORATION, settings.enabled(id));
        assertEquals(10000, settings.lostTabletExplorationDistance());
    }
}
