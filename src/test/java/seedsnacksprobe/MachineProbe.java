package seedsnacksprobe;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;

/** 通过注册表、放置的方块、菜单和实际的服务端 ticker 检查制作全程。 */
final class MachineProbe {
    private static final ResourceLocation ID = ResourceLocation.parse("seedsnacks:popcorn_machine");
    private static final int COOK_TICKS = 160;
    private static final String[] FLAVORS = {"popcorn", "butter_popcorn", "honey_popcorn", "honey_butter_popcorn",
            "caramel_popcorn", "caramel_butter_popcorn", "honey_caramel_popcorn", "deluxe_popcorn"};
    private final ServerLevel level;
    private final FakePlayer player;
    private final BlockPos pos;
    private WorldlyContainer slots;
    private AbstractContainerMenu menu;

    private MachineProbe(ServerLevel level, FakePlayer player) {
        this.level = level;
        this.player = player;
        pos = level.getSharedSpawnPos().atY(96);
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() - 1);
    }

    static void verify(ServerLevel level, FakePlayer player, Set<Item> kernels, Set<Item> butter) {
        MachineProbe probe = new MachineProbe(level, player);
        probe.place();
        probe.inputs(kernels, butter);
        probe.remove();
        if (!kernels.isEmpty()) {
            Item corn = kernels.iterator().next();
            probe.flavors(corn, butter);
            probe.waitAndReload(corn);
            probe.legacyBatch(corn);
            probe.fuelAndDrops(corn);
        }
        System.out.println("SEEDSNACKS_MACHINE_OK flavors=" + (kernels.isEmpty() ? 0 : butter.isEmpty() ? 4 : 8)
                + " menu=true hopper=true");
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError("爆米花机 " + message);
        }
    }

    private static Item flavor(int mask) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("seedsnacks:" + FLAVORS[mask])).orElseThrow();
    }

    private void place() {
        player.getInventory().clearContent();
        check(level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos,
                BuiltInRegistries.BLOCK.getOptional(ID).orElseThrow().defaultBlockState()), "无法放置");
        open();
    }

    private void open() {
        slots = (WorldlyContainer) level.getBlockEntity(pos);
        menu = level.getBlockState(pos).getMenuProvider(level, pos).createMenu(1, player.getInventory(), player);
        check(menu != null && menu.stillValid(player) && menu.slots.size() == 50
                && ID.equals(BuiltInRegistries.MENU.getKey(menu.getType())), "独立菜单未正确打开");
    }

    private void remove() {
        check(level.removeBlock(pos, false) && !menu.stillValid(player), "拆除后菜单仍有效");
    }

    private void tick(int count) {
        for (int i = 0; i < count; i++) {
            tick(level.getBlockEntity(pos).getType());
        }
    }

    private <T extends BlockEntity> void tick(BlockEntityType<T> type) {
        var state = level.getBlockState(pos);
        var ticker = state.getTicker(level, type);
        check(ticker != null, "缺少专服 ticker");
        ticker.tick(level, pos, state, type.getBlockEntity(level, pos));
    }

    private CompoundTag save() {
        return level.getBlockEntity(pos).saveWithFullMetadata(level.registryAccess());
    }

    private void reload() {
        var saved = save();
        restore(saved);
        check(saved.equals(save()), "重新加载后 NBT 变化");
    }

    private void restore(CompoundTag saved) {
        var restored = BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
        check(restored != null, "NBT 反序列化失败");
        level.removeBlockEntity(pos);
        level.setBlockEntity(restored);
        open();
    }

    private void state(int progress, int mask, boolean lit) {
        var display = level.getBlockEntity(pos).getUpdateTag(level.registryAccess());
        check(display.getInt("Progress") == progress && display.getInt("Mask") == mask
                && !display.contains("Items") && !display.contains("Pot")
                && level.getBlockState(pos).getValue(BlockStateProperties.LIT) == lit,
                "预期进度 " + progress + " 口味 " + mask + " 点亮 " + lit + "，实际 " + display);
    }

    private void shiftIn(int slot, Item item, int count) {
        player.getInventory().setItem(0, new ItemStack(item, count));
        menu.clicked(41, 0, ClickType.QUICK_MOVE, player);
        check(player.getInventory().getItem(0).isEmpty() && slots.getItem(slot).is(item)
                && slots.getItem(slot).getCount() == count, "无法快捷放入 " + item);
    }

    private int drops(Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).stream()
                .map(ItemEntity::getItem).filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private void inputs(Set<Item> kernels, Set<Item> butter) {
        check(slots.getContainerSize() == 14 && slots.getSlotsForFace(Direction.DOWN).length == 8,
                "容器或底部输出数量不符");
        for (int i = 0; i < 14; i++) {
            check(!menu.getSlot(i).mayPlace(new ItemStack(Items.STONE)), "槽位接受石头 " + i);
        }
        for (Item corn : kernels) {
            check(menu.getSlot(0).mayPlace(new ItemStack(corn)), "玉米粒不兼容 " + corn);
        }
        for (Item variant : butter) {
            check(menu.getSlot(2).mayPlace(new ItemStack(variant)), "黄油不兼容 " + variant);
        }
        shiftIn(1, Items.PAPER, 2);
        shiftIn(3, Items.HONEY_BOTTLE, 2);
        shiftIn(4, Items.SUGAR, 2);
        shiftIn(5, Items.CHARCOAL, 2);
        tick(120);
        state(0, -1, false);
        check(slots.getItem(5).getCount() == 2 && !slots.canTakeItemThroughFace(5, slots.getItem(5), Direction.DOWN),
                "空转消耗燃料或漏斗能抽走燃料");
        check(!HopperBlockEntity.addItem(null, slots, new ItemStack(Items.PAPER), Direction.DOWN).isEmpty()
                && HopperBlockEntity.addItem(null, slots, new ItemStack(Items.SUGAR), Direction.EAST).isEmpty()
                && slots.getItem(4).getCount() == 3, "漏斗进料方向异常");
        slots.clearContent();
    }

    private void flavors(Item corn, Set<Item> butter) {
        place();
        int bottles = drops(Items.GLASS_BOTTLE);
        shiftIn(0, corn, 15);
        shiftIn(1, Items.PAPER, 8);
        shiftIn(5, Items.COAL, 1);
        tick(COOK_TICKS);
        state(0, -1, false);
        check(slots.getItem(0).getCount() == 15 && slots.getItem(5).is(Items.COAL), "不足 16 粒仍开锅");
        int batches = 0;
        for (int mask = 0; mask < 8; mask++) {
            if ((mask & 1) != 0 && butter.isEmpty()) {
                continue;
            }
            check(HopperBlockEntity.addItem(null, slots, new ItemStack(corn, mask == 0 ? 1 : 16),
                    Direction.UP).isEmpty(), "顶部漏斗无法补玉米粒");
            if ((mask & 1) != 0) {
                shiftIn(2, butter.iterator().next(), 1);
            }
            if ((mask & 2) != 0) {
                shiftIn(3, Items.HONEY_BOTTLE, 1);
            }
            if ((mask & 4) != 0) {
                shiftIn(4, Items.SUGAR, 1);
            }
            tick(COOK_TICKS - 1);
            state(COOK_TICKS - 1, mask, true);
            check(slots.getItem(0).isEmpty() && slots.getItem(6 + mask).isEmpty()
                    && slots.getItem(1).getCount() == 8 - batches, "玉米消耗异常或提前装袋，口味 " + mask);
            tick(1);
            state(0, -1, false);
            batches++;
            ItemStack result = slots.getItem(6 + mask);
            check(result.is(flavor(mask)) && result.getCount() == 1 && !menu.getSlot(6 + mask).mayPlace(result)
                    && slots.canTakeItemThroughFace(6 + mask, result, Direction.DOWN)
                    && slots.getItem(1).getCount() == 8 - batches, "装袋异常 " + mask + " → " + result);
        }
        check(drops(Items.GLASS_BOTTLE) == bottles + batches / 2, "蜂蜜瓶返还数量异常");
        check(save().getInt("FuelLeft") == new ItemStack(Items.COAL).getBurnTime(RecipeType.SMELTING)
                - batches * COOK_TICKS, "煤炭燃烧时长异常");
        menu.clicked(10, 0, ClickType.QUICK_MOVE, player);
        check(player.getInventory().countItem(flavor(4)) == 1 && slots.getItem(10).isEmpty()
                && slots.getItem(6).is(flavor(0)) && slots.getItem(12).is(flavor(6)), "指定口味无法独立取出");
        var hopper = new HopperBlockEntity(pos.below(), Blocks.HOPPER.defaultBlockState());
        hopper.setLevel(level);
        check(HopperBlockEntity.suckInItems(level, hopper) && hopper.countItem(flavor(0)) == 1,
                "底部漏斗未取到成品");
        remove();
    }

    private void waitAndReload(Item corn) {
        place();
        shiftIn(0, corn, 32);
        shiftIn(4, Items.SUGAR, 2);
        tick(2);
        state(0, -1, false);
        shiftIn(5, Items.CHARCOAL, 1);
        slots.setItem(10, new ItemStack(flavor(4), 64));
        tick(12);
        check(slots.getItem(0).getCount() == 32 && slots.getItem(4).getCount() == 2
                && slots.getItem(5).is(Items.CHARCOAL), "成品满时仍扣料");
        slots.removeItem(10, 1);
        tick(40);
        state(40, 4, true);
        slots.setItem(12, new ItemStack(flavor(6), 64));
        shiftIn(3, Items.HONEY_BOTTLE, 2);
        int heat = save().getInt("FuelLeft");
        tick(5);
        state(40, 4, false);
        check(save().getInt("FuelLeft") == heat && slots.getItem(3).getCount() == 2, "新口味满时仍扣料或燃料");
        slots.removeItem(12, 1);
        tick(5);
        state(45, 6, true);
        reload();
        tick(COOK_TICKS - 45);
        state(COOK_TICKS, 6, false);
        reload();
        heat = save().getInt("FuelLeft");
        tick(120);
        check(save().getInt("FuelLeft") == heat && slots.getItem(0).getCount() == 16
                && slots.getItem(3).getCount() == 1 && slots.getItem(4).getCount() == 1
                && slots.getItem(12).getCount() == 63, "等纸时消耗额外材料或重复产出");
        shiftIn(1, Items.PAPER, 1);
        tick(1);
        state(0, -1, false);
        check(slots.getItem(12).getCount() == 64 && slots.getItem(1).isEmpty()
                && save().getInt("FuelLeft") == heat, "补纸后未正确装袋");
        remove();
    }

    private void legacyBatch(Item corn) {
        place();
        shiftIn(0, corn, 16);
        shiftIn(4, Items.SUGAR, 1);
        shiftIn(5, Items.STICK, 1);
        // 0.3.0 用尽一根木棍后恰好完成一锅，旧存档没有总时长字段。
        tick(101);
        state(100, 4, false);
        var legacy = save();
        check(legacy.getInt("CookTicks") == COOK_TICKS && legacy.getInt("Progress") == 100
                && legacy.getInt("FuelLeft") == 0 && slots.getItem(5).isEmpty(), "旧版待装袋存档准备失败");
        legacy.remove("CookTicks");
        var halfway = legacy.copy();
        halfway.putInt("Progress", 50);
        restore(halfway);
        state(COOK_TICKS / 2, 4, false);
        reload();
        restore(legacy);
        state(COOK_TICKS, 4, false);
        check(save().getInt("CookTicks") == COOK_TICKS && save().getInt("Progress") == COOK_TICKS,
                "旧版已完成的锅未迁移到 160/160");
        reload();
        shiftIn(1, Items.PAPER, 1);
        tick(1);
        state(0, -1, false);
        check(slots.getItem(10).is(flavor(4)) && slots.getItem(10).getCount() == 1
                && slots.getItem(1).isEmpty() && save().getInt("FuelLeft") == 0, "旧版待装袋的锅补纸后未立即出货");
        remove();
    }

    private void fuelAndDrops(Item corn) {
        place();
        int buckets = drops(Items.BUCKET);
        int bottles = drops(Items.HONEY_BOTTLE);
        int kernels = drops(corn);
        int plain = drops(flavor(0));
        shiftIn(0, corn, 48);
        shiftIn(1, Items.PAPER, 3);
        shiftIn(5, Items.OAK_SLAB, 1);
        int burn = new ItemStack(Items.OAK_SLAB).getBurnTime(RecipeType.SMELTING);
        check(burn > 0 && burn < COOK_TICKS, "橡木台阶燃烧时间不在预期范围 " + burn);
        tick(burn + 1);
        state(burn, 0, false);
        check(slots.getItem(0).getCount() == 32 && slots.getItem(1).getCount() == 3
                && slots.getItem(6).isEmpty() && save().getInt("FuelLeft") == 0, "台阶耗尽时提前装袋或原料扣减异常");
        shiftIn(5, Items.LAVA_BUCKET, 1);
        tick(COOK_TICKS - burn);
        check(slots.getItem(6).is(flavor(0)) && slots.getItem(6).getCount() == 1
                && slots.getItem(1).getCount() == 2, "续火后未按剩余时间完成第一锅");
        tick(COOK_TICKS);
        check(slots.getItem(6).getCount() == 2 && drops(Items.BUCKET) == buckets + 1,
                "中途断火后未恢复或未返还桶");
        shiftIn(3, Items.HONEY_BOTTLE, 1);
        tick(30);
        remove();
        check(drops(Items.HONEY_BOTTLE) == bottles + 1 && drops(corn) == kernels + 16
                && drops(flavor(0)) == plain + 2, "拆机未正确掉落锅内原料与成品");
    }
}
