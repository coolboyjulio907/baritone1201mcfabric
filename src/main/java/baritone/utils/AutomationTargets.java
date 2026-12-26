package baritone.utils;

/** Shared explicit target selected by the kill command. */
public final class AutomationTargets {
    private static volatile String playerName;
    private AutomationTargets() { }
    public static String playerName() { return playerName; }
    public static void setPlayerName(String name) { playerName = name; }
}
