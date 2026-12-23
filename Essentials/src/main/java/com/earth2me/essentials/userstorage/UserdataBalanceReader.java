package com.earth2me.essentials.userstorage;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.charset.StandardCharsets;

/**
 * Reads the userdata fields needed for {@code /baltop} without mapping the full YAML document.
 */
public final class UserdataBalanceReader {
    private UserdataBalanceReader() {
    }

    /**
     * Snapshot of the userdata keys used while ranking balances.
     */
    public static final class Snapshot {
        private final BigDecimal money;
        private final boolean npc;
        private final String lastAccountName;
        private final boolean baltopExempt;

        Snapshot(final BigDecimal money, final boolean npc, final String lastAccountName, final boolean baltopExempt) {
            this.money = money;
            this.npc = npc;
            this.lastAccountName = lastAccountName;
            this.baltopExempt = baltopExempt;
        }

        public BigDecimal getMoney() {
            return money;
        }

        public boolean isNpc() {
            return npc;
        }

        public String getLastAccountName() {
            return lastAccountName;
        }

        public boolean isBaltopExempt() {
            return baltopExempt;
        }
    }

    /**
     * Reads money, NPC, last account name, and baltop exemption from a userdata file.
     *
     * @param file the userdata YAML file
     * @return the snapshot, or null if the file does not exist
     * @throws IOException if the file cannot be read
     */
    public static Snapshot read(final File file) throws IOException {
        if (file == null || !file.isFile()) {
            return null;
        }

        BigDecimal money = null;
        boolean npc = false;
        String lastAccountName = null;
        boolean baltopExempt = false;
        boolean sawMoney = false;
        boolean sawNpc = false;
        boolean sawName = false;
        boolean sawExempt = false;

        try (final BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8), 8192)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    continue;
                }
                final char first = line.charAt(0);
                if (first == ' ' || first == '\t' || first == '#' || first == '-') {
                    continue;
                }

                final int colon = indexOfKeySeparator(line);
                if (colon <= 0) {
                    continue;
                }

                final String key = line.substring(0, colon);
                final String value = unquote(stripComment(line.substring(colon + 1).trim()));
                if ("money".equals(key)) {
                    money = parseMoney(value);
                    sawMoney = true;
                } else if ("npc".equals(key)) {
                    npc = parseBoolean(value);
                    sawNpc = true;
                } else if ("last-account-name".equals(key) || "lastAccountName".equals(key)) {
                    lastAccountName = value.isEmpty() ? null : value;
                    sawName = true;
                } else if ("baltop-exempt".equals(key) || "baltopExempt".equals(key)) {
                    baltopExempt = parseBoolean(value);
                    sawExempt = true;
                }

                if (sawMoney && sawNpc && sawName && sawExempt) {
                    break;
                }
            }
        }

        return new Snapshot(money, npc, lastAccountName, baltopExempt);
    }

    private static int indexOfKeySeparator(final String line) {
        final int colon = line.indexOf(':');
        if (colon <= 0) {
            return -1;
        }
        for (int i = 0; i < colon; i++) {
            final char c = line.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_')) {
                return -1;
            }
        }
        return colon;
    }

    private static String stripComment(final String value) {
        if (value.isEmpty()) {
            return value;
        }
        final char first = value.charAt(0);
        if (first == '\'' || first == '"') {
            return value;
        }
        final int comment = value.indexOf(" #");
        if (comment >= 0) {
            return value.substring(0, comment).trim();
        }
        return value;
    }

    private static String unquote(final String value) {
        if (value.length() >= 2) {
            final char first = value.charAt(0);
            final char last = value.charAt(value.length() - 1);
            if (first == last && (first == '\'' || first == '"')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    private static BigDecimal parseMoney(final String value) {
        if (value == null || value.isEmpty() || "null".equals(value) || "~".equals(value)) {
            return null;
        }
        try {
            return new BigDecimal(value, MathContext.DECIMAL128);
        } catch (final NumberFormatException | ArithmeticException ignored) {
            return null;
        }
    }

    private static boolean parseBoolean(final String value) {
        return "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value) || "on".equalsIgnoreCase(value);
    }
}
