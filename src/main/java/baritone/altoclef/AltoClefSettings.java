package baritone.altoclef;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Shared control settings used by AltoClef and Baritone's pathing hooks. */
public final class AltoClefSettings {
    private static final AltoClefSettings INSTANCE = new AltoClefSettings();

    private final Object breakMutex = new Object();
    private final Object placeMutex = new Object();
    private final Object propertiesMutex = new Object();
    private final Object globalHeuristicMutex = new Object();
    private final Set<BlockPos> blocksToAvoidBreaking = new HashSet<>();
    private final Set<Item> protectedItems = new HashSet<>();
    private final List<Predicate<BlockPos>> breakAvoiders = new CopyOnWriteArrayList<>();
    private final List<Predicate<BlockPos>> placeAvoiders = new CopyOnWriteArrayList<>();
    private final List<Predicate<BlockPos>> forceWalkOn = new CopyOnWriteArrayList<>();
    private final List<Predicate<BlockPos>> forceAvoidWalkThrough = new CopyOnWriteArrayList<>();
    private final List<BiPredicate<BlockState, ItemStack>> forceSaveTool = new CopyOnWriteArrayList<>();
    private final List<BiPredicate<BlockState, ItemStack>> forceUseTool = new CopyOnWriteArrayList<>();
    private final List<BiFunction<Double, BlockPos, Double>> globalHeuristics = new CopyOnWriteArrayList<>();
    private volatile boolean allowFlowingWaterPass;
    private volatile boolean interactionPaused;
    private volatile boolean placeBucketButDontFall;
    private volatile boolean allowSwimThroughLava;
    private volatile boolean treatSoulSandAsOrdinaryBlock;
    private volatile boolean canWalkOnEndPortal;

    public AltoClefSettings() { }
    public static AltoClefSettings getInstance() { return INSTANCE; }

    public void canWalkOnEndPortal(boolean value) { canWalkOnEndPortal = value; }
    public boolean isCanWalkOnEndPortal() { return canWalkOnEndPortal; }
    public void avoidBlockBreak(BlockPos pos) { synchronized (breakMutex) { blocksToAvoidBreaking.add(pos.immutable()); } }
    public void avoidBlockBreak(Predicate<BlockPos> predicate) { breakAvoiders.add(predicate); }
    public void configurePlaceBucketButDontFall(boolean value) { placeBucketButDontFall = value; }
    public void treatSoulSandAsOrdinaryBlock(boolean value) { treatSoulSandAsOrdinaryBlock = value; }
    public void avoidBlockPlace(Predicate<BlockPos> predicate) { placeAvoiders.add(predicate); }
    public boolean shouldForceSaveTool(BlockState state, ItemStack item) { return forceSaveTool.stream().anyMatch(p -> p.test(state, item)); }
    public boolean shouldAvoidBreaking(int x, int y, int z) { return shouldAvoidBreaking(new BlockPos(x, y, z)); }
    public boolean shouldAvoidBreaking(BlockPos pos) { return blocksToAvoidBreaking.contains(pos) || breakAvoiders.stream().anyMatch(p -> p.test(pos)); }
    public boolean shouldAvoidPlacingAt(BlockPos pos) { return placeAvoiders.stream().anyMatch(p -> p.test(pos)); }
    public boolean shouldAvoidPlacingAt(int x, int y, int z) { return shouldAvoidPlacingAt(new BlockPos(x, y, z)); }
    public boolean canWalkOnForce(int x, int y, int z) { BlockPos pos = new BlockPos(x, y, z); return forceWalkOn.stream().anyMatch(p -> p.test(pos)); }
    public boolean shouldAvoidWalkThroughForce(BlockPos pos) { return forceAvoidWalkThrough.stream().anyMatch(p -> p.test(pos)); }
    public boolean shouldAvoidWalkThroughForce(int x, int y, int z) { return shouldAvoidWalkThroughForce(new BlockPos(x, y, z)); }
    public boolean shouldForceUseTool(BlockState state, ItemStack item) { return forceUseTool.stream().anyMatch(p -> p.test(state, item)); }
    public boolean shouldNotPlaceBucketButStillFall() { return placeBucketButDontFall; }
    public boolean shouldTreatSoulSandAsOrdinaryBlock() { return treatSoulSandAsOrdinaryBlock; }
    public boolean isInteractionPaused() { return interactionPaused; }
    public void setInteractionPaused(boolean value) { interactionPaused = value; }
    public boolean isFlowingWaterPassAllowed() { return allowFlowingWaterPass; }
    public boolean canSwimThroughLava() { return allowSwimThroughLava; }
    public void setFlowingWaterPass(boolean value) { allowFlowingWaterPass = value; }
    public void allowSwimThroughLava(boolean value) { allowSwimThroughLava = value; }
    public double applyGlobalHeuristic(double cost, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        for (BiFunction<Double, BlockPos, Double> heuristic : globalHeuristics) cost = heuristic.apply(cost, pos);
        return cost;
    }
    public HashSet<BlockPos> getBlocksToAvoidBreaking() { return (HashSet<BlockPos>) blocksToAvoidBreaking; }
    public List<Predicate<BlockPos>> getBreakAvoiders() { return breakAvoiders; }
    public List<Predicate<BlockPos>> getPlaceAvoiders() { return placeAvoiders; }
    public List<Predicate<BlockPos>> getForceWalkOnPredicates() { return forceWalkOn; }
    public List<Predicate<BlockPos>> getForceAvoidWalkThroughPredicates() { return forceAvoidWalkThrough; }
    public List<BiPredicate<BlockState, ItemStack>> getForceSaveToolPredicates() { return forceSaveTool; }
    public List<BiPredicate<BlockState, ItemStack>> getForceUseToolPredicates() { return forceUseTool; }
    public List<BiFunction<Double, BlockPos, Double>> getGlobalHeuristics() { return globalHeuristics; }
    public boolean isItemProtected(Item item) { synchronized (propertiesMutex) { return protectedItems.contains(item); } }
    public HashSet<Item> getProtectedItems() { return (HashSet<Item>) protectedItems; }
    public void protectItem(Item item) { synchronized (propertiesMutex) { protectedItems.add(item); } }
    public void stopProtectingItem(Item item) { synchronized (propertiesMutex) { protectedItems.remove(item); } }
    public Object getBreakMutex() { return breakMutex; }
    public Object getPlaceMutex() { return placeMutex; }
    public Object getPropertiesMutex() { return propertiesMutex; }
    public Object getGlobalHeuristicMutex() { return globalHeuristicMutex; }
}
