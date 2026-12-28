package seedsnacks;

import java.util.stream.IntStream;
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
    static final int CORN = 0, PAPER = 1, FIRST_INGREDIENT = 2, LAST_INGREDIENT = 4, FUEL = 5;
    static final int OUTPUT = 6, SIZE = OUTPUT + PopcornFlavor.COUNT;
    private static final int[] INPUTS = IntStream.range(0, OUTPUT).toArray();
    private static final int[] OUTPUTS = IntStream.range(OUTPUT, SIZE).toArray();
    private static final TagKey<Item> KERNELS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(SeedSnacks.ID, "corn_kernels"));
    private static final TagKey<Item> BUTTERS = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:butter"));

    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    // 锅内保留原物品及组件。装袋前拆机可原样取回，漏斗和菜单均无法抽走。
    private final NonNullList<ItemStack> pot = NonNullList.withSize(4, ItemStack.EMPTY);
    private int flavor = -1;
    private int ingredients;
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
        return flavor;
    }

    int usedIngredients() {
        return ingredients;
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
            case FIRST_INGREDIENT, FIRST_INGREDIENT + 1, LAST_INGREDIENT -> ingredientType(stack) != 0;
            case FUEL -> stack.getBurnTime(RecipeType.SMELTING) > 0;
            default -> false;
        };
    }

    // 每槽用两位保存已投配料，0 为空，1、2、3 依次为黄油、蜂蜜和糖。
    private static int ingredientType(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        if (stack.is(Items.HONEY_BOTTLE)) {
            return 2;
        }
        if (stack.is(Items.SUGAR)) {
            return 3;
        }
        return stack.is(BUTTERS) ? 1 : 0;
    }

    static int ingredientAt(int encoded, int slot) {
        return (encoded >> ((slot - FIRST_INGREDIENT) * 2)) & 3;
    }

    static int withAvailableIngredients(Container inventory, int used) {
        int result = used;
        for (int slot = FIRST_INGREDIENT; slot <= LAST_INGREDIENT; slot++) {
            if (ingredientAt(used, slot) == 0) {
                result |= ingredientType(inventory.getItem(slot)) << ((slot - FIRST_INGREDIENT) * 2);
            }
        }
        return result;
    }

    static int flavorIndex(int encoded) {
        int butter = 0, honey = 0, sugar = 0;
        for (int slot = FIRST_INGREDIENT; slot <= LAST_INGREDIENT; slot++) {
            switch (ingredientAt(encoded, slot)) {
                case 1 -> butter++;
                case 2 -> honey++;
                case 3 -> sugar++;
            }
        }
        return PopcornFlavor.of(butter, honey, sugar).ordinal();
    }

    static boolean hasRoom(Container inventory, int flavor) {
        ItemStack stack = inventory.getItem(OUTPUT + flavor);
        return stack.isEmpty() || (stack.getCount() < inventory.getMaxStackSize(stack)
                && ItemStack.isSameItemSameComponents(stack, new ItemStack(SeedSnacks.popcorn(flavor))));
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, PopcornMachineBlockEntity machine) {
        int oldFlavor = machine.flavor;
        int oldFuel = machine.fuelLeft;
        boolean changed = machine.advance(level);
        boolean running = changed && machine.progress > 0 && machine.progress < COOK_TICKS;
        if (changed) {
            if (oldFlavor != machine.flavor || oldFuel == 0) {
                machine.setChanged();
            } else {
                level.blockEntityChanged(pos);
            }
        }
        if (running != state.getValue(PopcornMachineBlock.LIT)) {
            level.setBlock(pos, state.setValue(PopcornMachineBlock.LIT, running), Block.UPDATE_ALL);
        } else if (oldFlavor != machine.flavor || (running && machine.progress % 20 == 0)) {
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        }
    }

    private boolean advance(Level level) {
        if (progress == COOK_TICKS) {
            return pack(level);
        }
        ItemStack corn = getItem(CORN);
        if (flavor < 0 && (corn.getCount() < KERNELS_PER_BATCH || !accepts(CORN, corn))) {
            return false;
        }
        int next = withAvailableIngredients(this, ingredients);
        int target = flavorIndex(next);
        if (!hasRoom(this, target) || !heat(level)) {
            return false;
        }
        if (flavor < 0) {
            pot.set(0, corn.split(KERNELS_PER_BATCH));
        }
        // 每锅每格只取一次；已用格的余料或替换物留给下一锅。
        for (int slot = FIRST_INGREDIENT; slot <= LAST_INGREDIENT; slot++) {
            if (ingredientAt(next, slot) != ingredientAt(ingredients, slot)) {
                pot.set(1 + slot - FIRST_INGREDIENT, getItem(slot).split(1));
            }
        }
        ingredients = next;
        flavor = target;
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
        if (!accepts(PAPER, getItem(PAPER)) || !hasRoom(this, flavor)) {
            return false;
        }
        getItem(PAPER).shrink(1);
        ItemStack output = getItem(OUTPUT + flavor);
        if (output.isEmpty()) {
            items.set(OUTPUT + flavor, new ItemStack(SeedSnacks.popcorn(flavor)));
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
        flavor = -1;
        ingredients = 0;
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
            // 旧版锅内 1、2、3 格对应原有三个输入位置，新版沿用此顺序。
            // 即使数据包重载时黄油标签尚未就绪，已入锅的黄油也不应丢失。
            for (int i = 1; i < pot.size(); i++) {
                if (!pot.get(i).isEmpty()) {
                    int type = Math.max(1, ingredientType(pot.get(i)));
                    ingredients |= type << ((i - 1) * 2);
                }
            }
            flavor = flavorIndex(ingredients);
        }
        fuelDuration = Math.max(0, tag.getInt("FuelDuration"));
        fuelLeft = Math.clamp(tag.getInt("FuelLeft"), 0, fuelDuration);
    }

    // 区块加载和运行中只向旁观者同步渲染所需的字段，槽位由菜单单独同步。
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Progress", progress);
        tag.putInt("Mask", flavor);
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
        flavor = tag.getInt("Mask");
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
