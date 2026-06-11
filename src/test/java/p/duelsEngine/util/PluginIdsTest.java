package p.duelsEngine.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginIdsTest {

    @Test
    void acceptsSafeIds() {
        assertTrue(PluginIds.isSafeId("arena_01"));
        assertTrue(PluginIds.isSafeId("kit-pvp"));
    }

    @Test
    void rejectsTraversalAndUnsafeIds() {
        assertFalse(PluginIds.isSafeId("../plugins"));
        assertFalse(PluginIds.isSafeId("bad/id"));
        assertFalse(PluginIds.isSafeId("a"));
        assertFalse(PluginIds.isSafeId("name with spaces"));
        assertFalse(PluginIds.isSafeId(null));
    }
}
