package baritone.process;

import baritone.Baritone;
import baritone.api.process.PathingCommand;
import baritone.api.process.PathingCommandType;
import baritone.api.pathing.goals.GoalNear;
import baritone.utils.BaritoneProcessHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Survival bootstrapper; advances only after the tool required for its next mining stage exists. */
public final class LongTaskProcess extends BaritoneProcessHelper {
    private boolean active;
    private int stage;
    private int unableTicks;
    private int craftWait;
    private int craftCooldown;
    private int craftOperationTicks;
    private int craftClickPhase;
    private int craftRetryCount;
    private String pendingRecipe;
    private Item pendingItem;
    private int pendingBeforeCount;
    private BlockPos tablePos;
    private int tableWait;
    private boolean woodReserveGathered;
    private String lastFailedCraft;
    private int inventorySortCooldown;
    private boolean recoverToolLocally;

    public LongTaskProcess(Baritone baritone) { super(baritone); }

    public void startBeatGame() {
        cancel();
        active = true;
        stage = 0;
        unableTicks = 0;
        woodReserveGathered = false;
        lastFailedCraft = null;
        inventorySortCooldown = 0;
        recoverToolLocally = false;
        logDirect("Long task started: beat game. Checking existing items, then preparing a crafting table and tools.");
    }

    public void cancel() {
        active = false;
        if (baritone.getMineProcess().isActive()) baritone.getMineProcess().cancel();
        pendingRecipe = null;
    }

    @Override public boolean isActive() { return active; }
    @Override public double priority() { return 20.0; }
    @Override public boolean isTemporary() { return true; }

    @Override
    public PathingCommand onTick(boolean calcFailed, boolean isSafeToCancel) {
        if (!active || ctx.player() == null || ctx.world() == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null) return halt();

        if (inventorySortCooldown > 0) inventorySortCooldown--;
        if (inventorySortCooldown == 0 && ctx.player().containerMenu == ctx.player().inventoryMenu
                && mc.screen == null && !baritone.getPathingBehavior().isPathing()) {
            if (sortHotbarForTask()) return halt();
            inventorySortCooldown = 20;
        }

        // InvMove and similar mods allow movement with a menu open. Never let a
        // delegated mining/pathing action run until the server-side menu is closed.
        if (ctx.player().containerMenu instanceof CraftingMenu && stage >= 2) {
            ctx.player().closeContainer();
            mc.setScreen(null);
            return halt();
        }

        // Match the requested reserve: at least 32 logs or 64 planks.
        if (stage == 0) {
            if (!woodReserveGathered) {
                boolean woodReserve = countTagged(ItemTags.LOGS) >= 32 || countTagged(ItemTags.PLANKS) >= 64;
                if (!woodReserve) return mineTo(BuiltInRegistries.BLOCK.stream()
                        .filter(block -> block.defaultBlockState().is(BlockTags.LOGS)).toArray(Block[]::new), calcFailed, isSafeToCancel);
                woodReserveGathered = true;
                if (baritone.getMineProcess().isActive()) baritone.getMineProcess().cancel();
            }
            if (count(Items.CRAFTING_TABLE) == 0) {
                if (countTagged(ItemTags.PLANKS) < 4) {
                    String plankRecipe = plankRecipe();
                    if (plankRecipe == null) return fail("No usable log-to-planks recipe was found in the inventory");
                    requestCraft(plankRecipe);
                    return halt();
                }
                requestCraft("crafting_table");
                return halt();
            }
            stage = 1;
            logDirect("Long task: crafting table created; placing it before making a wooden pickaxe.");
        }

        if (stage == 1) {
            if (recoverToolLocally && !(ctx.player().containerMenu instanceof CraftingMenu)) {
                if (count(Items.CRAFTING_TABLE) == 0) {
                    if (countTagged(ItemTags.PLANKS) < 4) {
                        String plankRecipe = plankRecipe();
                        if (plankRecipe == null) return fail("No logs or planks remain to make a nearby emergency crafting table");
                        requestCraft(plankRecipe);
                    } else requestCraft("crafting_table");
                    return halt();
                }
                tablePos = null;
                tableWait = 0;
            }
            if (!(ctx.player().containerMenu instanceof CraftingMenu)) {
                PathingCommand tableAction = placeAndOpenTable(mc);
                return tableAction == null ? halt() : tableAction;
            }
            if (!hasPickaxe()) {
                if (!prepareBestPickaxe()) {
                    if (countTagged(ItemTags.PLANKS) < 2) {
                        String plankRecipe = plankRecipe();
                        if (plankRecipe == null) return fail("Need planks to make sticks for a replacement pickaxe");
                        requestCraft(plankRecipe);
                    } else if (count(Items.STICK) < 2) requestCraft("stick");
                    else if (countTagged(ItemTags.PLANKS) >= 3) requestCraft("wooden_pickaxe");
                    else {
                        String plankRecipe = plankRecipe();
                        if (plankRecipe == null) return halt();
                        requestCraft(plankRecipe);
                    }
                    if (++craftWait > 1200) return fail("Could not make a replacement pickaxe from the available materials; task remains stopped safely");
                }
                return halt();
            }
            if (mc.screen != null) { mc.setScreen(null); return halt(); }
            ctx.player().closeContainer();
            stage = 2;
            craftWait = 0;
            recoverToolLocally = false;
            logDirect("Long task: a pickaxe is equipped in inventory; now gathering stone for stone tools and a furnace.");
        }

        if (stage == 2) {
            int stone = count(Items.COBBLESTONE) + count(Items.COBBLED_DEEPSLATE) + count(Items.BLACKSTONE);
            if (stone < 64) {
                if (!hasPickaxe()) {
                    if (baritone.getMineProcess().isActive()) baritone.getMineProcess().cancel();
                    stage = 1;
                    craftWait = 0;
                    recoverToolLocally = true;
                    return halt();
                }
                if (ctx.player().containerMenu instanceof CraftingMenu || mc.screen != null) { ctx.player().closeContainer(); mc.setScreen(null); return halt(); }
                return mineTo(new Block[]{Blocks.STONE, Blocks.DEEPSLATE}, calcFailed, isSafeToCancel);
            }
            if (baritone.getMineProcess().isActive()) baritone.getMineProcess().cancel();
            if (!(ctx.player().containerMenu instanceof CraftingMenu)) {
                PathingCommand tableAction = placeAndOpenTable(mc);
                return tableAction == null ? halt() : tableAction;
            }
            if (!hasStonePickaxe()) {
                if (!prepareBestPickaxe()) {
                    if (count(Items.STICK) < 2) requestCraft("stick");
                    else if (count(Items.COBBLESTONE) >= 3) requestCraft("stone_pickaxe");
                    else return mineTo(new Block[]{Blocks.STONE, Blocks.DEEPSLATE}, calcFailed, isSafeToCancel);
                    if (++craftWait > 1200) return fail("Could not craft a stone-or-better pickaxe from the available materials");
                }
                return halt();
            }
            if (mc.screen != null) { mc.setScreen(null); return halt(); }
            ctx.player().closeContainer();
            stage = 3;
            craftWait = 0;
            recoverToolLocally = false;
            logDirect("Long task: stone pickaxe ready; it may now mine iron ore.");
        }

        if (stage == 3) {
            // Enough raw iron is reserved for iron tools, full armor, a shield, and ten spare ingots.
            int iron = count(Items.RAW_IRON) + count(Items.IRON_INGOT);
            if (iron < 43) {
                if (!hasStonePickaxe()) {
                    if (baritone.getMineProcess().isActive()) baritone.getMineProcess().cancel();
                    stage = 2;
                    craftWait = 0;
                    recoverToolLocally = true;
                    return halt();
                }
                if (ctx.player().containerMenu instanceof CraftingMenu || mc.screen != null) { ctx.player().closeContainer(); mc.setScreen(null); return halt(); }
                return mineTo(BuiltInRegistries.BLOCK.stream()
                        .filter(block -> block.defaultBlockState().is(BlockTags.IRON_ORES)).toArray(Block[]::new), calcFailed, isSafeToCancel);
            }
            active = false;
            if (baritone.getMineProcess().isActive()) baritone.getMineProcess().cancel();
            logDirect("Long task has gathered and gated basic tools and ore. Furnace smelting, armor/shield crafting, food provisioning, Nether travel, stronghold search, and End combat are still not implemented in this build.");
            return halt();
        }
        return halt();
    }

    /** Try the strongest normally craftable pickaxe, but only when its inputs exist. */
    private boolean prepareBestPickaxe() {
        if (!(ctx.player().containerMenu instanceof CraftingMenu)) return false;
        if (count(Items.STICK) < 2) return false;
        if (count(Items.DIAMOND) >= 3 && !"diamond_pickaxe".equals(lastFailedCraft)) { requestCraft("diamond_pickaxe"); return true; }
        if (count(Items.IRON_INGOT) >= 3 && !"iron_pickaxe".equals(lastFailedCraft)) { requestCraft("iron_pickaxe"); return true; }
        if (count(Items.COBBLESTONE) >= 3 && !"stone_pickaxe".equals(lastFailedCraft)) { requestCraft("stone_pickaxe"); return true; }
        if (countTagged(ItemTags.PLANKS) >= 3 && !"wooden_pickaxe".equals(lastFailedCraft)) { requestCraft("wooden_pickaxe"); return true; }
        return false;
    }

    /** Keep tools, food, and one safe building stack accessible; move other hotbar items to storage. */
    private boolean sortHotbarForTask() {
        int building = -1;
        // Prefer dirt, then any solid block that does not fall when placed.
        for (int i = 0; i < 36; i++) {
            ItemStack s = ctx.player().getInventory().getItem(i);
            if (s.is(Items.DIRT) || s.is(Items.COARSE_DIRT) || s.is(Items.ROOTED_DIRT)) { building = i; break; }
        }
        if (building < 0) {
            for (int i = 0; i < 36; i++) if (isSafeBuildingStack(ctx.player().getInventory().getItem(i))) { building = i; break; }
        }
        // Ensure the single reserved stack is on the hotbar before clearing other blocks.
        if (building >= 9) { swapInventorySlots(building, 8); return true; }
        boolean keptBuilding = false;
        if (building >= 0 && building < 9) keptBuilding = true;
        for (int hotbar = 0; hotbar < 9; hotbar++) {
            ItemStack stack = ctx.player().getInventory().getItem(hotbar);
            if (stack.isEmpty() || isTaskItem(stack)) continue;
            if (isSafeBuildingStack(stack) && !keptBuilding) { keptBuilding = true; continue; }
            int storage = firstEmptyInventorySlot();
            if (storage < 0) continue;
            swapInventorySlots(storage, hotbar);
            return true;
        }
        return false;
    }

    private int firstEmptyInventorySlot() {
        for (int i = 9; i < 36; i++) if (ctx.player().getInventory().getItem(i).isEmpty()) return i;
        return -1;
    }

    private void swapInventorySlots(int inventoryIndex, int hotbarIndex) {
        Minecraft.getInstance().gameMode.handleInventoryMouseClick(ctx.player().inventoryMenu.containerId,
                inventoryMenuSlot(inventoryIndex), hotbarIndex, ClickType.SWAP, ctx.player());
    }

    private boolean isTaskItem(ItemStack stack) {
        return stack.getItem().isEdible() || stack.getItem() instanceof DiggerItem || stack.getItem() instanceof SwordItem
                || stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem
                || stack.getItem() instanceof ShieldItem || stack.getItem() instanceof TridentItem
                || stack.is(Items.SHIELD) || stack.is(Items.TOTEM_OF_UNDYING);
    }

    private boolean isSafeBuildingStack(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem)) return false;
        return !stack.is(Items.SAND) && !stack.is(Items.RED_SAND) && !stack.is(Items.GRAVEL);
    }

    private PathingCommand mineTo(Block[] targets, boolean calcFailed, boolean safe) {
        if (baritone.getMineProcess().isActive()) {
            PathingCommand result = baritone.getMineProcess().onTick(calcFailed, safe);
            if (!baritone.getMineProcess().isActive()) {
                unableTicks += 20;
                if (unableTicks >= 1200) return fail("The current resource target is not reachable nearby; move to a suitable area and restart with #longTask beat game");
                return halt();
            }
            return result == null ? halt() : result;
        }
        if (targets.length == 0) return fail("No valid resource blocks exist for this Minecraft version");
        baritone.getMineProcess().mine(targets);
        unableTicks++;
        PathingCommand result = baritone.getMineProcess().onTick(calcFailed, safe);
        return result == null ? halt() : result;
    }

    private void requestCraft(String recipeId) {
        if (craftCooldown > 0) { craftCooldown--; return; }
        if (pendingRecipe != null) {
            craftOperationTicks++;
            if (craftClickPhase == 0 && craftOperationTicks >= 2 && ctx.player().containerMenu.getSlot(0).hasItem()) {
                ItemStack output = ctx.player().containerMenu.getSlot(0).getItem().copy();
                if (!craftOutputMatches(recipeId, output)) {
                    retryCraft(recipeId, "result slot contained a different item");
                    return;
                }
                pendingItem = output.getItem();
                pendingBeforeCount = count(pendingItem);
                mcClick(0, 0, ClickType.QUICK_MOVE);
                craftClickPhase = 1;
                craftOperationTicks = 0;
                return;
            }
            if (craftClickPhase == 1 && pendingItem != null && count(pendingItem) > pendingBeforeCount) {
                pendingRecipe = null;
                pendingItem = null;
                craftCooldown = 3;
                craftOperationTicks = 0;
                craftClickPhase = 0;
                craftRetryCount = 0;
                return;
            }
            if (craftClickPhase == 1 && craftOperationTicks >= 5) {
                if (ctx.player().containerMenu.getSlot(0).hasItem() && craftRetryCount < 3) {
                    mcClick(0, 0, ClickType.QUICK_MOVE);
                    craftRetryCount++;
                    craftOperationTicks = 0;
                    return;
                }
                if (ctx.player().containerMenu.getSlot(0).hasItem()) {
                    mcClick(0, 0, ClickType.PICKUP);
                    craftClickPhase = 2;
                    craftOperationTicks = 0;
                    return;
                }
                retryCraft(recipeId, "result could not be moved into inventory");
                return;
            }
            if (craftClickPhase == 2 && !ctx.player().containerMenu.getCarried().isEmpty()) {
                int destination = findCraftOutputDestination(pendingItem);
                if (destination >= 0) {
                    mcClick(destination, 0, ClickType.PICKUP);
                    craftOperationTicks = 0;
                    craftClickPhase = 3;
                } else if (++craftOperationTicks > 120) {
                    logDirect("Crafted " + recipeId + " is on the cursor; free an inventory slot to let the task continue.");
                    craftOperationTicks = 0;
                }
                return;
            }
            if (craftClickPhase == 3 && pendingItem != null && count(pendingItem) > pendingBeforeCount) {
                pendingRecipe = null;
                pendingItem = null;
                craftCooldown = 3;
                craftOperationTicks = 0;
                craftClickPhase = 0;
                craftRetryCount = 0;
                return;
            }
            if (craftOperationTicks > 80 && craftClickPhase == 0) {
                retryCraft(recipeId, "no output appeared; inputs may be missing or the recipe is not unlocked");
            }
            return;
        }
        if (!ctx.player().containerMenu.getCarried().isEmpty()) {
            if (craftOperationTicks % 80 == 0) logDirect("Long task is waiting for the carried inventory stack to be placed before crafting.");
            return;
        }
        var recipe = ctx.world().getRecipeManager().byKey(new ResourceLocation("minecraft:" + recipeId));
        if (recipe.isEmpty()) {
            logDirect("Crafting recipe is unavailable: " + recipeId);
            lastFailedCraft = recipeId;
            craftCooldown = 40;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.gameMode.handlePlaceRecipe(ctx.player().containerMenu.containerId, recipe.get(), false);
        pendingRecipe = recipeId;
        pendingItem = null;
        craftOperationTicks = 0;
        craftClickPhase = 0;
        craftRetryCount = 0;
    }

    private int findCraftOutputDestination(Item item) {
        if (item == null) return -1;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = ctx.player().getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(item) && stack.getCount() < stack.getMaxStackSize()) return inventoryMenuSlot(i);
        }
        for (int i = 0; i < 36; i++) if (ctx.player().getInventory().getItem(i).isEmpty()) return inventoryMenuSlot(i);
        return -1;
    }

    private int inventoryMenuSlot(int inventoryIndex) {
        return inventoryIndex < 9 ? inventoryIndex + 37 : inventoryIndex + 1;
    }

    private boolean craftOutputMatches(String recipeId, ItemStack output) {
        var recipe = ctx.world().getRecipeManager().byKey(new ResourceLocation("minecraft:" + recipeId));
        return recipe.isPresent() && !output.isEmpty()
                && output.is(recipe.get().getResultItem(ctx.world().registryAccess()).getItem());
    }

    private void retryCraft(String recipeId, String reason) {
        pendingRecipe = null;
        pendingItem = null;
        craftOperationTicks = 0;
        craftClickPhase = 0;
        lastFailedCraft = recipeId;
        craftCooldown = 15;
        logDirect("Crafting " + recipeId + " did not complete (" + reason + "); trying another available recipe or material path.");
    }

    private void mcClick(int slot, int button, ClickType type) {
        Minecraft mc = Minecraft.getInstance();
        mc.gameMode.handleInventoryMouseClick(ctx.player().containerMenu.containerId, slot, button, type, ctx.player());
    }


    private PathingCommand placeAndOpenTable(Minecraft mc) {
        BlockHitResult hit = tablePos == null ? findTableSurface() : null;
        if (tablePos == null && hit != null) {
            BlockPos candidate = hit.getBlockPos().relative(hit.getDirection());
            if (ctx.world().getBlockState(candidate).canBeReplaced()) {
                int tableSlot = findItem(Items.CRAFTING_TABLE);
                if (tableSlot < 0) return fail("Crafting table is missing from inventory");
                int hotbar = tableSlot < 9 ? tableSlot : 8;
                if (tableSlot >= 9) {
                    int menuSlot = inventoryMenuSlot(tableSlot);
                    mc.gameMode.handleInventoryMouseClick(ctx.player().containerMenu.containerId, menuSlot, hotbar, ClickType.SWAP, ctx.player());
                    return halt();
                }
                ctx.player().getInventory().selected = hotbar;
                mc.gameMode.useItemOn(ctx.player(), InteractionHand.MAIN_HAND, hit);
                tablePos = candidate;
                tableWait = 0;
                return halt();
            }
        }
        if (tablePos == null) return halt();
        if (ctx.world().getBlockState(tablePos).isAir()) {
            if (++tableWait > 100) return fail("Could not place the crafting table; look at a solid surface and restart");
            return halt();
        }
        if (ctx.player().blockPosition().distSqr(tablePos) > 20) {
            return new PathingCommand(new GoalNear(tablePos, 2), PathingCommandType.REVALIDATE_GOAL_AND_PATH);
        }
        BlockHitResult tableHit = new BlockHitResult(Vec3.atCenterOf(tablePos), Direction.UP, tablePos, false);
        mc.gameMode.useItemOn(ctx.player(), InteractionHand.MAIN_HAND, tableHit);
        if (++tableWait > 100 && !(ctx.player().containerMenu instanceof CraftingMenu)) {
            return fail("Could not open the crafting table; move within reach and restart the task");
        }
        return halt();
    }

    private BlockHitResult findTableSurface() {
        BlockPos feet = ctx.playerFeet();
        for (int dy = -1; dy >= -3; dy--) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos support = feet.offset(dx, dy, dz);
                    BlockPos target = support.above();
                    if (ctx.player().distanceToSqr(Vec3.atCenterOf(support)) > 16.0) continue;
                    if (ctx.world().getBlockState(support).getCollisionShape(ctx.world(), support).isEmpty()) continue;
                    if (!ctx.world().getBlockState(target).canBeReplaced()) continue;
                    if (ctx.player().getBoundingBox().intersects(new net.minecraft.world.phys.AABB(target))) continue;
                    return new BlockHitResult(Vec3.atCenterOf(support).add(0, 0.5, 0), Direction.UP, support, false);
                }
            }
        }
        return null;
    }

    private String plankRecipe() {
        for (ItemStack stack : ctx.player().getInventory().items) {
            if (!stack.is(ItemTags.LOGS) || stack.isEmpty()) continue;
            String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            if (name.startsWith("stripped_")) name = name.substring("stripped_".length());
            if (name.endsWith("_log")) name = name.substring(0, name.length() - 4);
            else if (name.endsWith("_wood")) name = name.substring(0, name.length() - 5);
            else if (name.endsWith("_stem")) name = name.substring(0, name.length() - 5);
            else if (name.endsWith("_hyphae")) name = name.substring(0, name.length() - 7);
            String recipe = name + "_planks";
            if (ctx.world().getRecipeManager().byKey(new ResourceLocation("minecraft:" + recipe)).isPresent()) return recipe;
        }
        return null;
    }

    private int countTagged(net.minecraft.tags.TagKey<Item> tag) {
        return ctx.player().getInventory().items.stream().filter(stack -> stack.is(tag)).mapToInt(ItemStack::getCount).sum();
    }
    private int count(Item item) { return ctx.player().getInventory().items.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum(); }
    private int findItem(Item item) { for (int i = 0; i < 36; i++) if (ctx.player().getInventory().getItem(i).is(item)) return i; return -1; }
    private boolean hasPickaxe() { return ctx.player().getInventory().items.stream().anyMatch(stack -> stack.getItem() instanceof PickaxeItem); }
    private int countPickaxes() { return (int) ctx.player().getInventory().items.stream().filter(stack -> stack.getItem() instanceof PickaxeItem).count(); }
    private boolean hasStonePickaxe() { return ctx.player().getInventory().items.stream().anyMatch(stack -> stack.getItem() instanceof PickaxeItem && !stack.is(Items.WOODEN_PICKAXE) && !stack.is(Items.GOLDEN_PICKAXE)); }

    private PathingCommand fail(String reason) {
        cancel();
        logDirect("Long task paused: " + reason);
        return halt();
    }
    private static PathingCommand halt() { return new PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL); }
    @Override public void onLostControl() { cancel(); }
    @Override public String displayName0() { return "Long task: beat game"; }
}

