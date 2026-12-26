/*
 * This file is part of Baritone.
 * Licensed under the GNU Lesser General Public License, version 3 or later.
 */
package baritone.command.defaults;

import baritone.Baritone;
import baritone.api.IBaritone;
import baritone.api.command.Command;
import baritone.api.command.argument.IArgConsumer;
import baritone.api.command.exception.CommandException;
import baritone.api.command.exception.CommandInvalidTypeException;
import baritone.api.utils.SettingsUtil;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class AttackSetCommand extends Command {
    public AttackSetCommand(IBaritone baritone) {
        super(baritone, "attackset");
    }

    @Override
    public void execute(String label, IArgConsumer args) throws CommandException {
        if (!args.hasAny()) {
            logDirect("Attack set: " + Baritone.settings().attackMode.value);
            return;
        }
        String mode = args.getString().toLowerCase(Locale.ROOT);
        args.requireMax(0);
        if (!mode.equals("defensive") && !mode.equals("offensive")) {
            throw new CommandInvalidTypeException(args.consumed(), "Defensive or Offensive");
        }
        Baritone.settings().attackMode.value = mode.equals("offensive") ? "Offensive" : "Defensive";
        SettingsUtil.save(Baritone.settings());
        logDirect("Attack set changed to " + Baritone.settings().attackMode.value);
    }

    @Override
    public Stream<String> tabComplete(String label, IArgConsumer args) throws CommandException {
        return args.hasExactlyOne() ? Stream.of("Defensive", "Offensive") : Stream.empty();
    }

    @Override public String getShortDesc() { return "Choose Defensive or Offensive combat behavior"; }
    @Override public List<String> getLongDesc() {
        return Arrays.asList(
                "Defensive backs away from nearby threats while striking; Offensive keeps striking nearby targets.",
                "Skeleton variants and witches are always treated offensively. Piglins switch to Offensive after they hit you.",
                "Usage:",
                "> attackSet Defensive",
                "> attackSet Offensive",
                "> attackSet - Show the current mode"
        );
    }
}
