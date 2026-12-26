package baritone.command.defaults;

import baritone.api.IBaritone;
import baritone.api.command.Command;
import baritone.api.command.argument.IArgConsumer;
import baritone.api.command.exception.CommandException;
import baritone.utils.AutomationTargets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.Player;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Pursues a named online player and attacks them when in reach. */
public final class KillCommand extends Command {
    public KillCommand(IBaritone baritone) { super(baritone, "kill"); }

    @Override public void execute(String label, IArgConsumer args) throws CommandException {
        args.requireMax(1);
        if (!args.hasAny()) {
            logDirect("Online players:");
            onlineNames().forEach(this::logDirect);
            logDirect("Use #kill <name> to pursue a player, or #kill stop to cancel.");
            return;
        }
        String requested = args.getString();
        if (requested.equalsIgnoreCase("stop")) {
            AutomationTargets.setPlayerName(null);
            baritone.getFollowProcess().cancel();
            baritone.getPathingBehavior().cancelEverything();
            logDirect("Player pursuit stopped");
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (requested.equalsIgnoreCase(mc.player.getGameProfile().getName())) {
            AutomationTargets.setPlayerName(null);
            baritone.getFollowProcess().cancel();
            baritone.getPathingBehavior().cancelEverything();
            logDirect("Ignoring self target; player pursuit stopped");
            return;
        }
        String match = onlineNames().filter(name -> name.equalsIgnoreCase(requested)).findFirst().orElse(null);
        if (match == null) {
            logDirect("Player is not in the server player list: " + requested);
            return;
        }
        AutomationTargets.setPlayerName(match);
        baritone.getFollowProcess().follow(entity -> entity instanceof Player
                && ((Player) entity).getGameProfile().getName().equalsIgnoreCase(match)
                && !entity.equals(mc.player));
        logDirect("Pursuing " + match + "; the target must be loaded in the current dimension to path to them");
    }

    private static Stream<String> onlineNames() {
        Minecraft mc = Minecraft.getInstance();
        return mc.getConnection() == null ? Stream.empty() : mc.getConnection().getOnlinePlayers().stream()
                .map(PlayerInfo::getProfile).map(profile -> profile.getName()).distinct().sorted(String.CASE_INSENSITIVE_ORDER);
    }

    @Override public Stream<String> tabComplete(String label, IArgConsumer args) throws CommandException {
        if (args.hasAny()) {
            String prefix = args.peekString().toLowerCase(Locale.ROOT);
            return Stream.concat(Stream.of("stop"), onlineNames()).filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix));
        }
        return Stream.concat(Stream.of("stop"), onlineNames());
    }
    @Override public String getShortDesc() { return "Pursue an online player"; }
    @Override public List<String> getLongDesc() { return List.of("Usage:", "> kill - List server player names", "> kill <name> - Pursue and attack the named player", "> kill stop - Stop pursuing"); }
}
