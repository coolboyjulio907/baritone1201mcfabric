package baritone.utils;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Optional reflective bridge for Freecam. Does nothing when Freecam is not installed. */
public final class FreecamCompatibility {
    private static boolean active;
    private static boolean changedControl;
    private static Object utility;
    private static boolean oldAllowInteract;
    private static Object oldInteractionMode;
    private static Field allowInteractField;
    private static Field interactionModeField;

    private FreecamCompatibility() { }

    public static void update(boolean baritonePathing) {
        try {
            Class<?> freecam = Class.forName("net.xolt.freecam.Freecam");
            boolean enabled = (boolean) freecam.getMethod("isEnabled").invoke(null);
            if (!enabled || !baritonePathing) {
                restore(freecam, enabled);
                return;
            }
            if (!active) {
                Class<?> configClass = Class.forName("net.xolt.freecam.config.ModConfig");
                Object config = configClass.getMethod("get").invoke(null);
                Object data = config.getClass().getMethod("getData").invoke(config);
                utility = data.getClass().getField("utility").get(data);
                allowInteractField = utility.getClass().getField("allowInteract");
                interactionModeField = utility.getClass().getField("interactionMode");
                oldAllowInteract = allowInteractField.getBoolean(utility);
                oldInteractionMode = interactionModeField.get(utility);
                Object playerMode = Enum.valueOf((Class) interactionModeField.getType(), "PLAYER");
                allowInteractField.setBoolean(utility, true);
                interactionModeField.set(utility, playerMode);
                active = true;
            }
            boolean playerControl = (boolean) freecam.getMethod("isPlayerControlEnabled").invoke(null);
            if (!playerControl) {
                freecam.getMethod("switchControls").invoke(null);
                changedControl = true;
            }
        } catch (ClassNotFoundException ignored) {
            // Freecam is an optional mod.
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            restoreAfterFailure();
        }
    }

    private static void restore(Class<?> freecam, boolean enabled) {
        if (changedControl && enabled) {
            try {
                if ((boolean) freecam.getMethod("isPlayerControlEnabled").invoke(null)) {
                    freecam.getMethod("switchControls").invoke(null);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        changedControl = false;
        restoreConfig();
    }

    private static void restoreAfterFailure() {
        changedControl = false;
        restoreConfig();
    }

    private static void restoreConfig() {
        if (!active || utility == null) return;
        try {
            allowInteractField.setBoolean(utility, oldAllowInteract);
            interactionModeField.set(utility, oldInteractionMode);
        } catch (IllegalAccessException ignored) { }
        active = false;
        utility = null;
        allowInteractField = null;
        interactionModeField = null;
    }
}
