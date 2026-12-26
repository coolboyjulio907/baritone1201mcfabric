package baritone.utils;

import baritone.api.BaritoneAPI;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import java.util.LinkedHashMap;
import java.util.Map;

/** Records blocks placed by Baritone while a mine process is active and removes those still intact on completion. */
public final class MiningBlockTracker {
    private static final Map<BlockPos, BlockState> PLACED = new LinkedHashMap<>();
    private static boolean wasMining;
    private MiningBlockTracker() { }

    public static BlockPos beforeUse(Minecraft mc, InteractionHand hand, BlockHitResult hit) {
        if (mc.player == null || mc.gameMode == null || !BaritoneAPI.getSettings().removePlacedBlocksOnFinish.value
                || !BaritoneAPI.getProvider().getPrimaryBaritone().getMineProcess().isActive()
                || !(mc.player.getItemInHand(hand).getItem() instanceof BlockItem)) return null;
        return hit.getBlockPos().relative(hit.getDirection()).immutable();
    }

    public static void afterUse(Minecraft mc, BlockPos candidate) {
        if (candidate == null || mc.level == null) return;
        BlockState state = mc.level.getBlockState(candidate);
        if (!state.isAir()) PLACED.put(candidate.immutable(), state);
    }

    public static void tick(Minecraft mc) {
        if (!BaritoneAPI.getSettings().removePlacedBlocksOnFinish.value) { PLACED.clear(); wasMining = false; return; }
        boolean mining = BaritoneAPI.getProvider().getPrimaryBaritone().getMineProcess().isActive();
        if (mining) { wasMining = true; return; }
        if (!wasMining || mc.player == null || mc.level == null || mc.gameMode == null) return;
        wasMining = false;
        for (Map.Entry<BlockPos, BlockState> entry : PLACED.entrySet()) {
            if (mc.level.getBlockState(entry.getKey()).equals(entry.getValue())) mc.gameMode.destroyBlock(entry.getKey());
        }
        PLACED.clear();
    }
}
