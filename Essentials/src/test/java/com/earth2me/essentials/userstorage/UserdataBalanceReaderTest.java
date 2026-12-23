package com.earth2me.essentials.userstorage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class UserdataBalanceReaderTest {
    @TempDir
    Path tempDir;

    @Test
    public void readsConfigurateKeysAndIgnoresNestedData() throws Exception {
        final File file = write("user.yml",
                "money: '1234.50'\n"
                        + "homes:\n"
                        + "  money:\n"
                        + "    world: world\n"
                        + "npc: false\n"
                        + "last-account-name: Steve\n"
                        + "baltop-exempt: true\n");

        final UserdataBalanceReader.Snapshot snapshot = UserdataBalanceReader.read(file);
        assertEquals(new BigDecimal("1234.50"), snapshot.getMoney());
        assertFalse(snapshot.isNpc());
        assertEquals("Steve", snapshot.getLastAccountName());
        assertTrue(snapshot.isBaltopExempt());
    }

    @Test
    public void readsLegacyCamelCaseKeys() throws Exception {
        final File file = write("legacy.yml",
                "money: 50\n"
                        + "npc: true\n"
                        + "lastAccountName: \"Alex\"\n"
                        + "baltopExempt: false\n");

        final UserdataBalanceReader.Snapshot snapshot = UserdataBalanceReader.read(file);
        assertEquals(new BigDecimal("50"), snapshot.getMoney());
        assertTrue(snapshot.isNpc());
        assertEquals("Alex", snapshot.getLastAccountName());
        assertFalse(snapshot.isBaltopExempt());
    }

    @Test
    public void missingFileReturnsNull() throws Exception {
        assertNull(UserdataBalanceReader.read(tempDir.resolve("missing.yml").toFile()));
    }

    @Test
    public void missingMoneyLeavesBalanceUnset() throws Exception {
        final File file = write("nomoney.yml", "last-account-name: Notch\n");
        final UserdataBalanceReader.Snapshot snapshot = UserdataBalanceReader.read(file);
        assertNull(snapshot.getMoney());
        assertEquals("Notch", snapshot.getLastAccountName());
        assertFalse(snapshot.isNpc());
        assertFalse(snapshot.isBaltopExempt());
    }

    private File write(final String name, final String contents) throws Exception {
        final Path path = tempDir.resolve(name);
        Files.write(path, contents.getBytes(StandardCharsets.UTF_8));
        return path.toFile();
    }
}
