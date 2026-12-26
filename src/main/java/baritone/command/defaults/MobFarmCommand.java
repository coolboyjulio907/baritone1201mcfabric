/*
 * This file is part of Baritone.
 * Licensed under the GNU Lesser General Public License, version 3 or later.
 */
package baritone.command.defaults;

import baritone.api.IBaritone;
import baritone.api.command.Command;
import baritone.api.command.argument.IArgConsumer;
import baritone.api.command.datatypes.EntityClassById;
import baritone.api.command.exception.CommandException;
import baritone.api.command.helpers.TabCompleteHelper;
import net.minecraft.world.entity.EntityType;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Hunts nearby instances of the supplied mob types and gathers item drops. */
public final class MobFarmCommand extends Command {
    public MobFarmCommand(IBaritone baritone) {
        super(baritone, "mobfarm", "hunt");
    }

    @Override
    public void execute(String label, IArgConsumer args) throws CommandException {
        if (args.hasExactlyOne() && args.peekString().equalsIgnoreCase("stop")) {
            args.getString();
            baritone.getMobFarmProcess().cancel();
            baritone.getPathingBehavior().cancelEverything();
            logDirect("Mob farm stopped");
            return;
        }
        args.requireMin(1);
        Set<EntityType<?>> types = new HashSet<>();
        while (args.hasAny()) {
            types.add((EntityType<?>) args.getDatatypeFor(EntityClassById.INSTANCE));
        }
        baritone.getMobFarmProcess().farm(types);
        logDirect("Hunting selected mob types and collecting nearby item drops");
    }

    @Override
    public Stream<String> tabComplete(String label, IArgConsumer args) throws CommandException {
        if (args.hasExactlyOne() && "stop".startsWith(args.peekString().toLowerCase())) {
            return Stream.of("stop");
        }
        while (args.has(2)) {
            if (args.peekDatatypeOrNull(EntityClassById.INSTANCE) == null) return Stream.empty();
            args.get();
        }
        return args.tabCompleteDatatype(EntityClassById.INSTANCE);
    }

    @Override public String getShortDesc() { return "Hunt selected mobs and collect drops"; }
    @Override public List<String> getLongDesc() {
        return Arrays.asList(
                "Paths to loaded mobs of the selected types, attacks them when close, and collects nearby dropped items.",
                "Equip a sword or axe in your main hand. Only mobs already loaded by Minecraft can be targeted.",
                "Usage:",
                "> mobfarm <mob1> [mob2 ...] - Hunt those mob types and collect item drops",
                "> mobfarm stop - Stop mob farming"
        );
    }
}
