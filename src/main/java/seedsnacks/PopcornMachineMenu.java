package seedsnacks;

import static seedsnacks.PopcornMachineBlockEntity.COOK_TICKS;
import static seedsnacks.PopcornMachineBlockEntity.FIRST_INGREDIENT;
import static seedsnacks.PopcornMachineBlockEntity.LAST_INGREDIENT;
import static seedsnacks.PopcornMachineBlockEntity.OUTPUT;
import static seedsnacks.PopcornMachineBlockEntity.SIZE;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class PopcornMachineMenu extends AbstractContainerMenu {
    private static final int[][] INPUT_POSITIONS = {
            {18, 40}, {18, 80}, {54, 40}, {76, 40}, {98, 40}, {65, 80}
    };
    private static final int HOTBAR = SIZE + 27;
    private static final int DATA_COUNT = 4;
    private final Container inventory;
    private final ContainerData data;

    public PopcornMachineMenu(int id, Inventory player) {
        this(id, player, new SimpleContainer(SIZE), new SimpleContainerData(DATA_COUNT));
    }

    PopcornMachineMenu(int id, Inventory player, PopcornMachineBlockEntity machine) {
        this(id, player, machine, new SimpleContainerData(DATA_COUNT) {
            @Override
            public int get(int index) {
                return switch (index) {
                    case 0 -> machine.progress();
                    case 1 -> machine.fuelPercent();
                    // 同步一份逐格记录，0 表示空锅，1 表示原味。
                    case 2 -> machine.batchMask() < 0 ? 0 : machine.usedIngredients() + 1;
                    case 3 -> machine.isRunning() ? 1 : 0;
                    default -> throw new IndexOutOfBoundsException(index);
                };
            }
        });
    }

    private PopcornMachineMenu(int id, Inventory player, Container inventory, ContainerData data) {
        super(SeedSnacks.MACHINE_MENU.get(), id);
        this.inventory = inventory;
        this.data = data;
        addDataSlots(data);
        for (int i = 0; i < SIZE; i++) {
            int x = i < OUTPUT ? INPUT_POSITIONS[i][0] : 141 + (i - OUTPUT) % 5 * 20;
            int y = i < OUTPUT ? INPUT_POSITIONS[i][1] : 38 + (i - OUTPUT) / 5 * 20;
            addSlot(new Slot(inventory, i, x, y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return PopcornMachineBlockEntity.accepts(getContainerSlot(), stack);
                }
            });
        }
        for (int i = 0; i < 27; i++) {
            addSlot(new Slot(player, i + 9, 44 + i % 9 * 18, 146 + i / 9 * 18));
        }
        for (int i = 0; i < 9; i++) {
            addSlot(new Slot(player, i, 44 + i * 18, 204));
        }
    }

    public int progress() {
        return data.get(0);
    }

    public int fuelPercent() {
        return data.get(1);
    }

    public int batchMask() {
        return data.get(2) == 0 ? -1 : PopcornMachineBlockEntity.flavorIndex(data.get(2) - 1);
    }

    public int usedIngredient(int slot) {
        if (slot < FIRST_INGREDIENT || slot > LAST_INGREDIENT || data.get(2) == 0) {
            return 0;
        }
        return PopcornMachineBlockEntity.ingredientAt(data.get(2) - 1, slot);
    }

    public boolean isUsed(int slot) {
        return usedIngredient(slot) != 0;
    }

    public boolean isRunning() {
        return data.get(3) != 0;
    }

    public int previewMask() {
        int used = Math.max(0, data.get(2) - 1);
        int next = progress() == COOK_TICKS ? used
                : PopcornMachineBlockEntity.withAvailableIngredients(inventory, used);
        return PopcornMachineBlockEntity.flavorIndex(next);
    }

    public boolean outputFull() {
        return !PopcornMachineBlockEntity.hasRoom(inventory, previewMask());
    }

    @Override
    public boolean stillValid(Player player) {
        return inventory.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        boolean moved;
        if (index < SIZE) {
            moved = moveItemStackTo(stack, SIZE, slots.size(), true);
        } else {
            int input = 0;
            while (input < OUTPUT && !getSlot(input).mayPlace(stack)) {
                input++;
            }
            if (input == FIRST_INGREDIENT) {
                moved = moveItemStackTo(stack, FIRST_INGREDIENT, LAST_INGREDIENT + 1, false);
            } else if (input < OUTPUT) {
                moved = moveItemStackTo(stack, input, input + 1, false);
            } else if (index < HOTBAR) {
                moved = moveItemStackTo(stack, HOTBAR, slots.size(), false);
            } else {
                moved = moveItemStackTo(stack, SIZE, HOTBAR, false);
            }
        }
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        slot.onTake(player, stack);
        return original;
    }
}
