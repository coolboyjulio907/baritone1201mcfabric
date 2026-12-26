package baritone.command.defaults;

import baritone.api.IBaritone;
import baritone.api.command.Command;
import baritone.api.command.argument.IArgConsumer;
import baritone.api.command.exception.CommandException;
import baritone.api.command.exception.CommandInvalidTypeException;
import java.util.List;
import java.util.Locale;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.stream.Stream;

/** Starts AltoClef's game progression task from Baritone's command prefix. */
public final class LongTaskCommand extends Command {
    public LongTaskCommand(IBaritone baritone) { super(baritone, "longTask"); }

    @Override public void execute(String label, IArgConsumer args) throws CommandException {
        String action = args.getString().toLowerCase(Locale.ROOT);
        if (action.equals("stop")) {
            args.requireExactly(0);
            dispatchAltoClef("@stop");
            return;
        }
        if (!action.equals("beat")) {
            throw new CommandInvalidTypeException(args.consumed(), "beat game or stop");
        }
        String target = args.getString().toLowerCase(Locale.ROOT);
        args.requireExactly(0);
        if (!target.equals("game")) {
            throw new CommandInvalidTypeException(args.consumed(), "game");
        }
        dispatchAltoClef("@gamer");
    }

    private void dispatchAltoClef(String command) {
        try {
            Class<?> altoClef = Class.forName("adris.altoclef.AltoClef");
            Method getExecutor = altoClef.getMethod("getCommandExecutor");
            Object executor = getExecutor.invoke(null);
            if (executor == null) {
                ctx.player().displayClientMessage(net.minecraft.network.chat.Component.literal(
                        "AltoClef is still initializing. Try again after the world finishes loading."), false);
                return;
            }
            Method execute = executor.getClass().getMethod("executeWithPrefix", String.class);
            execute.invoke(executor, command);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
            ctx.player().displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "AltoClef could not start: " + (e.getCause() == null ? e.getMessage() : e.getCause().getMessage())), false);
        }
    }

    @Override public Stream<String> tabComplete(String label, IArgConsumer args) throws CommandException {
        return Stream.empty();
    }
    @Override public String getShortDesc() { return "Start AltoClef's full game progression task"; }
    @Override public List<String> getLongDesc() { return List.of("beat game: begin the AltoClef game progression task", "stop: stop AltoClef's current task"); }
}
