/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.launch.mixins;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.event.events.PlayerUpdateEvent;
import baritone.api.event.events.TickEvent;
import baritone.api.event.events.WorldEvent;
import baritone.api.event.events.type.EventState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BiFunction;
import baritone.utils.MiningBlockTracker;
import org.lwjgl.glfw.GLFW;
import baritone.api.Settings;
import baritone.utils.AutomationTargets;
import baritone.utils.FreecamCompatibility;

/**
 * @author Brady
 * @since 7/31/2018
 */
@Mixin(Minecraft.class)
public class MixinMinecraft {

    @Unique private boolean baritone$rightShiftWasDown;
    @Unique private boolean baritone$leftAltWasDown;
    @Unique private int baritone$attackCooldown;
    @Unique private int baritone$clutchCooldown;
    @Unique private int baritone$eatSlot = -1;
    @Unique private boolean baritone$autoToolWasEnabled;
    @Unique private net.minecraft.world.entity.LivingEntity baritone$lastAttacker;

    @Shadow
    public LocalPlayer player;
    @Shadow
    public ClientLevel level;

    @Unique
    private BiFunction<EventState, TickEvent.Type, TickEvent> tickProvider;

    @Inject(
            method = "<init>",
            at = @At("RETURN")
    )
    private void postInit(CallbackInfo ci) {
        BaritoneAPI.getProvider().getPrimaryBaritone();
    }

    @Inject(
            method = "tick",
            at = @At(
                    value = "FIELD",
                    opcode = Opcodes.GETFIELD,
                    target = "net/minecraft/client/Minecraft.screen:Lnet/minecraft/client/gui/screens/Screen;",
                    ordinal = 0,
                    shift = At.Shift.BEFORE
            ),
            slice = @Slice(
                    from = @At(
                            value = "FIELD",
                            opcode = Opcodes.PUTFIELD,
                            target = "net/minecraft/client/Minecraft.missTime:I"
                    )
            )
    )
    private void runTick(CallbackInfo ci) {
        Minecraft minecraft = (Minecraft) (Object) this;
        boolean leftAltDown = GLFW.glfwGetKey(minecraft.getWindow().getWindow(), GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS;
        if (leftAltDown && !baritone$leftAltWasDown) {
            Settings settings = BaritoneAPI.getSettings();
            settings.modEnabled.value = !settings.modEnabled.value;
            if (!settings.modEnabled.value) {
                settings.automationEnabled.value = false;
                for (IBaritone b : BaritoneAPI.getProvider().getAllBaritones()) b.getPathingBehavior().cancelEverything();
                minecraft.options.keyUse.setDown(false);
                baritone$endEating();
            } else {
                settings.automationEnabled.value = true;
            }
            minecraft.gui.getChat().addMessage(net.minecraft.network.chat.Component.literal(
                    "Baritone " + (settings.modEnabled.value ? "enabled" : "disabled")));
        }
        baritone$leftAltWasDown = leftAltDown;
        boolean rightShiftDown = GLFW.glfwGetKey(minecraft.getWindow().getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
        if (rightShiftDown && !baritone$rightShiftWasDown && BaritoneAPI.getSettings().modEnabled.value) {
            Settings settings = BaritoneAPI.getSettings();
            settings.automationEnabled.value = !settings.automationEnabled.value;
            if (!settings.automationEnabled.value) {
                for (IBaritone b : BaritoneAPI.getProvider().getAllBaritones()) b.getPathingBehavior().cancelEverything();
                minecraft.options.keyUse.setDown(false);
            }
            minecraft.gui.getChat().addMessage(net.minecraft.network.chat.Component.literal(
                    "Automation " + (settings.automationEnabled.value ? "enabled" : "paused")));
        }
        baritone$rightShiftWasDown = rightShiftDown;
        if (!BaritoneAPI.getSettings().modEnabled.value) {
            for (IBaritone b : BaritoneAPI.getProvider().getAllBaritones()) b.getPathingBehavior().cancelEverything();
        }
        IBaritone primary = BaritoneAPI.getProvider().getPrimaryBaritone();
        FreecamCompatibility.update(BaritoneAPI.getSettings().modEnabled.value
                && (primary.getPathingBehavior().isPathing()
                || ((baritone.Baritone) primary).getLongTaskProcess().isActive()));
        if (player != null && level != null && BaritoneAPI.getSettings().modEnabled.value
                && BaritoneAPI.getSettings().automationEnabled.value && BaritoneAPI.getSettings().autoEat.value) {
            baritone$eat(minecraft);
        }
        this.tickProvider = TickEvent.createNextProvider();

        for (IBaritone baritone : BaritoneAPI.getProvider().getAllBaritones()) {
            TickEvent.Type type = baritone.getPlayerContext().player() != null && baritone.getPlayerContext().world() != null
                    ? TickEvent.Type.IN
                    : TickEvent.Type.OUT;
            baritone.getGameEventHandler().onTick(this.tickProvider.apply(EventState.PRE, type));
        }
    }

    @Inject(
            method = "tick",
            at = @At("RETURN")
    )
    private void postRunTick(CallbackInfo ci) {
        Minecraft minecraft = (Minecraft) (Object) this;
        MiningBlockTracker.tick(minecraft);
        if (player != null && level != null && BaritoneAPI.getSettings().modEnabled.value && BaritoneAPI.getSettings().automationEnabled.value) {
            boolean pathing = BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing();
            if ((pathing && BaritoneAPI.getSettings().autoDefend.value)
                    || (!pathing && BaritoneAPI.getSettings().assistedGameplay.value)) baritone$assist(minecraft, !pathing);
        } else if (minecraft.options != null) {
            minecraft.options.keyUse.setDown(false);
            baritone$endEating();
        }
        if (this.tickProvider == null) {
            return;
        }

        for (IBaritone baritone : BaritoneAPI.getProvider().getAllBaritones()) {
            TickEvent.Type type = baritone.getPlayerContext().player() != null && baritone.getPlayerContext().world() != null
                    ? TickEvent.Type.IN
                    : TickEvent.Type.OUT;
            baritone.getGameEventHandler().onPostTick(this.tickProvider.apply(EventState.POST, type));
        }

        this.tickProvider = null;
    }

    @Unique
    private void baritone$eat(Minecraft mc) {
        int food = player.getFoodData().getFoodLevel();
        boolean low = food <= 8 || (player.getHealth() < player.getMaxHealth() && food < 20
                && player.getFoodData().getSaturationLevel() < 20);
        if (baritone$eatSlot < 0 && low) {
            for (int slot = 0; slot < 9; slot++) {
                if (player.getInventory().getItem(slot).getItem().isEdible()) {
                    baritone$eatSlot = slot;
                    break;
                }
            }
        }
        if (baritone$eatSlot >= 0 && (low || player.isUsingItem())) {
            if (!baritone$autoToolWasEnabled && BaritoneAPI.getSettings().autoTool.value) {
                baritone$autoToolWasEnabled = true;
                BaritoneAPI.getSettings().autoTool.value = false;
            }
            player.getInventory().selected = baritone$eatSlot;
            mc.options.keyUse.setDown(true);
        } else {
            mc.options.keyUse.setDown(false);
            baritone$endEating();
        }
    }

    @Unique
    private void baritone$endEating() {
        baritone$eatSlot = -1;
        if (baritone$autoToolWasEnabled) {
            BaritoneAPI.getSettings().autoTool.value = true;
            baritone$autoToolWasEnabled = false;
        }
    }

    @Unique
    private void baritone$assist(Minecraft mc, boolean idleAssist) {
        if (idleAssist && baritone$clutchCooldown > 0) baritone$clutchCooldown--;
        if (idleAssist && baritone$clutchCooldown == 0 && player.fallDistance > 2.5F && !level.dimensionType().ultraWarm() && mc.gameMode != null) {
            int bucketSlot = -1;
            for (int slot = 0; slot < 9; slot++) {
                if (player.getInventory().getItem(slot).is(net.minecraft.world.item.Items.WATER_BUCKET)) { bucketSlot = slot; break; }
            }
            if (bucketSlot >= 0) {
                player.getInventory().selected = bucketSlot;
                player.setXRot(90.0F);
                for (int dy = 1; dy <= 4; dy++) {
                    net.minecraft.core.BlockPos support = net.minecraft.core.BlockPos.containing(player.getX(), player.getY() - dy, player.getZ());
                    net.minecraft.world.level.block.state.BlockState state = level.getBlockState(support);
                    if (!state.isAir() && state.getFluidState().isEmpty() && !state.getCollisionShape(level, support).isEmpty()) {
                        net.minecraft.world.phys.Vec3 hitLocation = net.minecraft.world.phys.Vec3.atCenterOf(support).add(0, 0.5, 0);
                        mc.gameMode.useItemOn(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                                new net.minecraft.world.phys.BlockHitResult(hitLocation, net.minecraft.core.Direction.UP, support, false));
                        baritone$clutchCooldown = 3;
                        return;
                    }
                }
            }
        }
        if (baritone$attackCooldown > 0) baritone$attackCooldown--;
        if (baritone$attackCooldown != 0) return;
        if (player.hurtTime > 0 && player.getLastHurtByMob() != null) baritone$lastAttacker = player.getLastHurtByMob();
        String killName = AutomationTargets.playerName();
        net.minecraft.world.entity.Entity target = killName == null ? null : level.players().stream()
                .filter(other -> other != player && other.isAlive() && other.getGameProfile().getName().equalsIgnoreCase(killName)
                        && player.distanceToSqr(other) <= 16.0)
                .min(java.util.Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        if (target == null) {
            if (baritone$lastAttacker != null && baritone$lastAttacker.isAlive()
                    && player.distanceToSqr(baritone$lastAttacker) <= 256.0) target = baritone$lastAttacker;
        }
        if (target == null) {
            target = level.getEntities(player, player.getBoundingBox().inflate(4.0), entity -> {
                if (!entity.isAlive() || entity == player) return false;
                if (entity == baritone$lastAttacker) return true;
                if (entity instanceof net.minecraft.world.entity.monster.Monster
                        || entity instanceof net.minecraft.world.entity.monster.Slime) return true;
                return entity instanceof net.minecraft.world.entity.Mob
                        && ((net.minecraft.world.entity.Mob) entity).getTarget() == player;
            }).stream().min(java.util.Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        }
        if (target == null || mc.gameMode == null || baritone$eatSlot >= 0 || player.isUsingItem()) return;
        int weapon = -1;
        for (int slot = 0; slot < 9; slot++) {
            net.minecraft.world.item.Item item = player.getInventory().getItem(slot).getItem();
            if (item instanceof net.minecraft.world.item.SwordItem || item instanceof net.minecraft.world.item.AxeItem) { weapon = slot; break; }
        }
        if (weapon >= 0) player.getInventory().selected = weapon;
        mc.gameMode.attack(player, target);
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        baritone$attackCooldown = 10;
    }

    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "net/minecraft/client/multiplayer/ClientLevel.tickEntities()V",
                    shift = At.Shift.AFTER
            )
    )
    private void postUpdateEntities(CallbackInfo ci) {
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer(this.player);
        if (baritone != null) {
            // Intentionally call this after all entities have been updated. That way, any modification to rotations
            // can be recognized by other entity code. (Fireworks and Pigs, for example)
            baritone.getGameEventHandler().onPlayerUpdate(new PlayerUpdateEvent(EventState.POST));
        }
    }

    @Inject(
            method = "setLevel",
            at = @At("HEAD")
    )
    private void preLoadWorld(ClientLevel world, CallbackInfo ci) {
        // If we're unloading the world but one doesn't exist, ignore it
        if (this.level == null && world == null) {
            return;
        }

        // mc.world changing is only the primary baritone

        BaritoneAPI.getProvider().getPrimaryBaritone().getGameEventHandler().onWorldEvent(
                new WorldEvent(
                        world,
                        EventState.PRE
                )
        );
    }

    @Inject(
            method = "setLevel",
            at = @At("RETURN")
    )
    private void postLoadWorld(ClientLevel world, CallbackInfo ci) {
        // still fire event for both null, as that means we've just finished exiting a world

        // mc.world changing is only the primary baritone
        BaritoneAPI.getProvider().getPrimaryBaritone().getGameEventHandler().onWorldEvent(
                new WorldEvent(
                        world,
                        EventState.POST
                )
        );
    }

    @Redirect(
            method = "tick",
            at = @At(
                    value = "FIELD",
                    opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/client/Minecraft;screen:Lnet/minecraft/client/gui/screens/Screen;"
            ),
            slice = @Slice(
                    from = @At(
                            value = "FIELD",
                            opcode = Opcodes.GETFIELD,
                            target = "Lnet/minecraft/client/Options;renderDebug:Z"
                    ),
                    to = @At(
                            value = "CONSTANT",
                            args = "stringValue=Keybindings"
                    )
            )
    )
    private Screen passEvents(Minecraft instance) {
        // allow user input is only the primary baritone
        if (BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing() && player != null) {
            return null;
        }
        return instance.screen;
    }

    // TODO
    // FIXME
    // bradyfix
    // i cant mixin
    // lol
    // https://discordapp.com/channels/208753003996512258/503692253881958400/674760939681349652
    // https://discordapp.com/channels/208753003996512258/503692253881958400/674756457966862376
    /*@Inject(
            method = "rightClickMouse",
            at = @At(
                    value = "INVOKE",
                    target = "net/minecraft/client/entity/player/ClientPlayerEntity.swingArm(Lnet/minecraft/util/Hand;)V",
                    ordinal = 1
            ),
            locals = LocalCapture.CAPTURE_FAILHARD
    )
    private void onBlockUse(CallbackInfo ci, Hand var1[], int var2, int var3, Hand enumhand, ItemStack itemstack, EntityRayTraceResult rt, Entity ent, ActionResultType art, BlockRayTraceResult raytrace, int i, ActionResultType enumactionresult) {
        // rightClickMouse is only for the main player
        BaritoneAPI.getProvider().getPrimaryBaritone().getGameEventHandler().onBlockInteract(new BlockInteractEvent(raytrace.getPos(), BlockInteractEvent.Type.USE));
    }*/
}
