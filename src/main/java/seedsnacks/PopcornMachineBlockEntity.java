package seedsnacks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class PopcornMachineBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int KERNELS_PER_BATCH = 16;
    public static final int COOK_TICKS = 8 * 20;
    private static final int LEGACY_COOK_TICKS = 100;
    static final int CORN = 0, PAPER = 1, BUTTER = 2, HONEY = 3, SUGAR = 4, FUEL = 5;
    static final int OUTPUT = 6, SIZE = OUTPUT + 8;
    private static final int[] INPUTS = {CORN, PAPER, BUTTER, HONEY, SUGAR, FUEL};
    private static final int[] OUTPUTS = {6, 7, 8, 9, 10, 11, 12, 13};
    private static final TagKey<Item> KERNELS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(SeedSnacks.ID, "corn_kernels"));
    private static final TagKey<Item> BUTTERS = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:butter"));

    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    // 锅内保留原物品及组件。装袋前拆机可原样取回，漏斗和菜单均无法抽走。
    private final NonNullList<ItemStack> pot = NonNullList.withSize(4, ItemStack.EMPTY);
    private int mask = -1;
    private int progress;
    private int fuelLeft;
    private int fuelDuration;
    private long displayTime;

    public PopcornMachineBlockEntity(BlockPos pos, BlockState state) {
        super(SeedSnacks.MACHINE_ENTITY.get(), pos, state);
    }

    public int progress() {
        return progress;
    }

    // 头尾各留出八分之一锅的时间预热和落回托盘，画面和声音共用爆开时刻。
    static int popTick(int kernel) {
        int margin = COOK_TICKS / 8;
        return margin + (COOK_TICKS - 2 * margin) * kernel / (KERNELS_PER_BATCH - 1);
    }

    public int batchMask() {
        return mask;
    }

    public boolean isRunning() {
        return getBlockState().getValue(PopcornMachineBlock.LIT);
    }

    public int fuelPercent() {
        return fuelDuration == 0 ? 0 : (int) Math.ceil(100.0 * fuelLeft / fuelDuration);
    }

    public float renderProgress(float partialTick) {
        if (!isRunning() || level == null || !level.isClientSide) {
            return progress;
        }
        long elapsed = Math.max(0, level.getGameTime() - displayTime);
        return Math.min(COOK_TICKS, progress + elapsed + partialTick);
    }

    static boolean accepts(int slot, ItemStack stack) {
        return !stack.isEmpty() && switch (slot) {
            case CORN -> stack.is(KERNELS);
            case PAPER -> stack.is(Items.PAPER);
            case BUTTER -> stack.is(BUTTERS);
            case HONEY -> stack.is(Items.HONEY_BOTTLE);
            case SUGAR -> stack.is(Items.SUGAR);
            case FUEL -> stack.getBurnTime(RecipeType.SMELTING) > 0;
            default -> false;
        };
    }

    // 低三位从低到高代表黄油、蜂蜜、糖，同时也是成品区内的槽号。
    static int withAvailableFlavors(Container inventory, int current) {
        int result = Math.max(0, current);
        for (int slot = BUTTER; slot <= SUGAR; slot++) {
            if (accepts(slot, inventory.getItem(slot))) {
                result |= 1 << (slot - BUTTER);
            }
        }
        return result;
    }

    static boolean hasRoom(Container inventory, int flavor) {
        ItemStack stack = inventory.getItem(OUTPUT + flavor);
        return stack.isEmpty() || (stack.getCount() < inventory.getMaxStackSize(stack)
                && ItemStack.isSameItemSameComponents(stack, new ItemStack(SeedSnacks.popcorn(flavor))));
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, PopcornMachineBlockEntity machine) {
        int oldMask = machine.mask;
        int oldFuel = machine.fuelLeft;
        boolean changed = machine.advance(level);
        boolean running = changed && machine.progress > 0 && machine.progress < COOK_TICKS;
        if (changed) {
            if (oldMask != machine.mask || oldFuel == 0) {
                machine.setChanged();
            } else {
                level.blockEntityChanged(pos);
            }
        }
        if (running != state.getValue(PopcornMachineBlock.LIT)) {
            level.setBlock(pos, state.setValue(PopcornMachineBlock.LIT, running), Block.UPDATE_ALL);
        } else if (oldMask != machine.mask || (running && machine.progress % 20 == 0)) {
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        }
    }

    private boolean advance(Level level) {
        if (progress == COOK_TICKS) {
            return pack(level);
        }
        ItemStack corn = getItem(CORN);
        if (mask < 0 && (corn.getCount() < KERNELS_PER_BATCH || !accepts(CORN, corn))) {
            return false;
        }
        int next = withAvailableFlavors(this, mask);
        if (!hasRoom(this, next) || !heat(level)) {
            return false;
        }
        if (mask < 0) {
            pot.set(0, corn.split(KERNELS_PER_BATCH));
        }
        // 工作期间还可补入本锅未用过的配料，每种至多一份。
        int added = next & ~Math.max(0, mask);
        for (int i = 0; i < 3; i++) {
            if ((added & (1 << i)) != 0) {
                pot.set(i + 1, getItem(BUTTER + i).split(1));
            }
        }
        mask = next;
        progress++;
        if (progress == popTick(0) || progress == popTick(4) || progress == popTick(8)
                || progress == popTick(12) || progress == popTick(KERNELS_PER_BATCH - 1)) {
            level.playSound(null, worldPosition, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS,
                    0.35F, 1.1F + level.random.nextFloat() * 0.6F);
        }
        if (progress == COOK_TICKS) {
            pack(level);
        }
        return true;
    }

    private boolean heat(Level level) {
        if (fuelLeft == 0) {
            ItemStack fuel = getItem(FUEL);
            int duration = fuel.isEmpty() ? 0 : fuel.getBurnTime(RecipeType.SMELTING);
            if (duration <= 0) {
                return false;
            }
            fuelDuration = fuelLeft = duration;
            ejectRemainder(level, fuel.split(1));
        }
        fuelLeft--;
        return true;
    }

    private boolean pack(Level level) {
        if (!accepts(PAPER, getItem(PAPER)) || !hasRoom(this, mask)) {
            return false;
        }
        getItem(PAPER).shrink(1);
        ItemStack output = getItem(OUTPUT + mask);
        if (output.isEmpty()) {
            items.set(OUTPUT + mask, new ItemStack(SeedSnacks.popcorn(mask)));
        } else {
            output.grow(1);
        }
        for (int i = 1; i < pot.size(); i++) {
            ejectRemainder(level, pot.get(i));
        }
        clearBatch();
        return true;
    }

    private void ejectRemainder(Level level, ItemStack used) {
        if (!used.isEmpty() && used.hasCraftingRemainingItem()) {
            Block.popResourceFromFace(level, worldPosition, getBlockState().getValue(PopcornMachineBlock.FACING),
                    used.getCraftingRemainingItem());
        }
    }

    void dropBatch(Level level) {
        Containers.dropContents(level, worldPosition, pot);
        clearBatch();
    }

    private void clearBatch() {
        pot.clear();
        progress = 0;
        mask = -1;
    }

    @Override
    public void clearContent() {
        super.clearContent();
        clearBatch();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.put("Pot", ContainerHelper.saveAllItems(new CompoundTag(), pot, registries));
        tag.putInt("Progress", progress);
        tag.putInt("CookTicks", COOK_TICKS);
        tag.putInt("FuelLeft", fuelLeft);
        tag.putInt("FuelDuration", fuelDuration);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        clearContent();
        ContainerHelper.loadAllItems(tag, items, registries);
        ContainerHelper.loadAllItems(tag.getCompound("Pot"), pot, registries);
        if (pot.getFirst().getCount() == KERNELS_PER_BATCH) {
            // 0.3.0 未保存总时长，按原比例恢复，已爆好的玉米只需补纸。
            int total = tag.contains("CookTicks") ? Math.max(1, tag.getInt("CookTicks")) : LEGACY_COOK_TICKS;
            int elapsed = Math.clamp(tag.getInt("Progress"), 0, total);
            progress = (int) ((long) elapsed * COOK_TICKS / total);
            mask = 0;
            for (int i = 1; i < pot.size(); i++) {
                if (!pot.get(i).isEmpty()) {
                    mask |= 1 << (i - 1);
                }
            }
        }
        fuelDuration = Math.max(0, tag.getInt("FuelDuration"));
        fuelLeft = Math.clamp(tag.getInt("FuelLeft"), 0, fuelDuration);
    }

    // 区块加载和运行中只向旁观者同步渲染所需的字段，槽位由菜单单独同步。
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Progress", progress);
        tag.putInt("Mask", mask);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        handleUpdateTag(packet.getTag(), registries);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        mask = tag.getInt("Mask");
        progress = tag.getInt("Progress");
        displayTime = level == null ? 0 : level.getGameTime();
    }

    @Override
    protected Component getDefaultName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return new PopcornMachineMenu(id, inventory, this);
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> stacks) {
        items = stacks;
    }

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return accepts(slot, stack);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUTS : INPUTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return side != Direction.DOWN && accepts(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return side == Direction.DOWN && slot >= OUTPUT && slot < SIZE;
    }
}
