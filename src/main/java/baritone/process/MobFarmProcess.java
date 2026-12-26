/*
 * This file is part of Baritone.
 * Licensed under the GNU Lesser General Public License, version 3 or later.
 */
package baritone.process;

import baritone.Baritone;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalRunAway;
import baritone.api.process.IMobFarmProcess;
import baritone.api.process.PathingCommand;
import baritone.api.process.PathingCommandType;
import baritone.utils.BaritoneProcessHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Paths to selected loaded mobs, attacks them through autoDefend, and collects item drops. */
public final class MobFarmProcess extends BaritoneProcessHelper implements IMobFarmProcess {
    private Set<EntityType<?>> entityTypes = Set.of();
    private boolean active;
    private int emptyScanTicks;
    private BlockPos searchOrigin;
    private BlockPos targetPosition;
    private UUID targetId;
    private boolean collectingDrops;
    private int dropWaitTicks;
    private final Set<UUID> preexistingDrops = new HashSet<>();
    private final Set<UUID> failedTargets = new HashSet<>();

    public MobFarmProcess(Baritone baritone) {
        super(baritone);
    }

    @Override
    public void farm(Set<EntityType<?>> entityTypes) {
        this.entityTypes = new HashSet<>(entityTypes);
        this.active = !this.entityTypes.isEmpty();
        this.emptyScanTicks = 0;
        this.searchOrigin = this.active ? ctx.playerFeet() : null;
        this.targetId = null;
        this.targetPosition = null;
        this.collectingDrops = false;
        this.dropWaitTicks = 0;
        this.preexistingDrops.clear();
        this.failedTargets.clear();
        ctx.entitiesStream().filter(ItemEntity.class::isInstance).map(Entity::getUUID).forEach(this.preexistingDrops::add);
    }

    @Override
    public boolean isTarget(Entity entity) {
        return this.active && this.targetId != null && this.targetId.equals(entity.getUUID())
                && entity instanceof Mob && entity.isAlive();
    }

    @Override
    public boolean isActive() {
        return this.active;
    }

    @Override
    public double priority() {
        return 1.0;
    }

    @Override
    public PathingCommand onTick(boolean calcFailed, boolean isSafeToCancel) {
        if (!this.active) return null;
        if (calcFailed && this.targetId != null) {
            this.failedTargets.add(this.targetId);
            this.targetId = null;
            this.collectingDrops = false;
        }

        List<Mob> loadedTargets = ctx.entitiesStream()
                .filter(entity -> entity instanceof Mob && entity.isAlive() && this.entityTypes.contains(entity.getType()))
                .map(entity -> (Mob) entity)
                .filter(mob -> !this.failedTargets.contains(mob.getUUID()))
                .toList();

        if (this.targetId != null) {
            Mob current = loadedTargets.stream().filter(mob -> mob.getUUID().equals(this.targetId)).findFirst().orElse(null);
            if (current != null) {
                this.targetPosition = current.blockPosition();
                return new PathingCommand(new GoalNear(this.targetPosition, 2), PathingCommandType.REVALIDATE_GOAL_AND_PATH);
            }
            this.targetId = null;
            this.collectingDrops = true;
            this.dropWaitTicks = 0;
        }

        if (this.collectingDrops) {
            List<ItemEntity> freshDrops = this.nearbyFreshDrops();
            if (!freshDrops.isEmpty()) {
                Goal[] dropGoals = freshDrops.stream().map(item -> new GoalNear(item.blockPosition(), 1)).toArray(Goal[]::new);
                return new PathingCommand(new GoalComposite(dropGoals), PathingCommandType.REVALIDATE_GOAL_AND_PATH);
            }
            if (++this.dropWaitTicks < 30) {
                return new PathingCommand(new GoalBlock(ctx.playerFeet()), PathingCommandType.REVALIDATE_GOAL_AND_PATH);
            }
            this.collectingDrops = false;
        }

        Mob next = loadedTargets.stream()
                .min((first, second) -> Double.compare(ctx.player().distanceToSqr(first), ctx.player().distanceToSqr(second)))
                .orElse(null);
        if (next != null) {
            this.targetId = next.getUUID();
            this.targetPosition = next.blockPosition();
            this.preexistingDrops.clear();
            ctx.entitiesStream().filter(ItemEntity.class::isInstance).map(Entity::getUUID).forEach(this.preexistingDrops::add);
            this.emptyScanTicks = 0;
            return new PathingCommand(new GoalNear(this.targetPosition, 2), PathingCommandType.REVALIDATE_GOAL_AND_PATH);
        }

        if (++this.emptyScanTicks >= 40) {
            if (Baritone.settings().exploreForBlocks.value) {
                GoalRunAway searchGoal = new GoalRunAway(1, this.searchOrigin) {
                    @Override public boolean isInGoal(int x, int y, int z) { return false; }
                    @Override public double heuristic() { return Double.NEGATIVE_INFINITY; }
                };
                return new PathingCommand(searchGoal, PathingCommandType.REVALIDATE_GOAL_AND_PATH);
            }
            logDirect("No matching mobs or item drops are loaded nearby; stopping mob farm");
            this.cancel();
            return new PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL);
        }
        return new PathingCommand(new GoalBlock(ctx.playerFeet()), PathingCommandType.REVALIDATE_GOAL_AND_PATH);
    }

    private List<ItemEntity> nearbyFreshDrops() {
        if (this.targetPosition == null) return List.of();
        return ctx.entitiesStream()
                .filter(ItemEntity.class::isInstance)
                .map(entity -> (ItemEntity) entity)
                .filter(item -> item.isAlive() && !item.getItem().isEmpty())
                .filter(item -> !this.preexistingDrops.contains(item.getUUID()))
                .filter(item -> item.blockPosition().distToCenterSqr(this.targetPosition.getX() + 0.5D,
                        this.targetPosition.getY() + 0.5D, this.targetPosition.getZ() + 0.5D) <= 12.0D * 12.0D)
                .toList();
    }

    @Override
    public void cancel() {
        this.active = false;
        this.entityTypes = Set.of();
        this.searchOrigin = null;
        this.targetId = null;
        this.targetPosition = null;
        this.collectingDrops = false;
        this.preexistingDrops.clear();
        this.failedTargets.clear();
    }

    @Override
    public void onLostControl() {
        this.cancel();
    }

    @Override
    public String displayName0() {
        return "Mob farm " + this.entityTypes.stream().map(EntityType::toString).collect(Collectors.joining(", "));
    }
}
