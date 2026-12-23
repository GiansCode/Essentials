package com.earth2me.essentials.spawn;

import com.earth2me.essentials.CommandSource;
import com.earth2me.essentials.commands.EssentialsCommand;
import net.ess3.api.TranslatableException;
import org.bukkit.Server;

public class Commandspawnprotect extends EssentialsCommand {
    public Commandspawnprotect() {
        super("spawnprotect");
    }

    @Override
    public void run(final Server server, final CommandSource sender, final String commandLabel, final String[] args) throws Exception {
        if (args.length == 0) {
            sender.sendTl("spawnprotectValue", server.getSpawnRadius());
            return;
        }

        if (!sender.isAuthorized("essentials.spawnprotect.set")) {
            throw new TranslatableException("spawnprotectNoSetPermission");
        }

        final int spawnProtection;
        try {
            spawnProtection = Integer.parseInt(args[0]);
        } catch (final NumberFormatException e) {
            throw new TranslatableException("spawnprotectInvalid");
        }
        if (spawnProtection < 0) {
            throw new TranslatableException("spawnprotectBelowZero");
        }

        server.setSpawnRadius(spawnProtection);
        sender.sendTl("spawnprotectSuccess", spawnProtection);
    }
}
