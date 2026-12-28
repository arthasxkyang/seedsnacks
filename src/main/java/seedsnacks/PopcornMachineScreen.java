package seedsnacks;

import static seedsnacks.PopcornMachineBlockEntity.BUTTER;
import static seedsnacks.PopcornMachineBlockEntity.COOK_TICKS;
import static seedsnacks.PopcornMachineBlockEntity.CORN;
import static seedsnacks.PopcornMachineBlockEntity.FUEL;
import static seedsnacks.PopcornMachineBlockEntity.KERNELS_PER_BATCH;
import static seedsnacks.PopcornMachineBlockEntity.OUTPUT;
import static seedsnacks.PopcornMachineBlockEntity.SIZE;
import static seedsnacks.PopcornMachineBlockEntity.SUGAR;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

final class PopcornMachineScreen extends AbstractContainerScreen<PopcornMachineMenu> {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            SeedSnacks.ID, "textures/gui/popcorn_machine.png");
    private static final int INK = 0xFF502E27;

    PopcornMachineScreen(PopcornMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 212;
        imageHeight = 212;
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("gui.seedsnacks.popcorn_machine." + key, args);
    }

    private Component status() {
        int missing = KERNELS_PER_BATCH - menu.getSlot(CORN).getItem().getCount();
        if (menu.batchMask() < 0 && missing > 0) {
            return label("waiting", missing);
        }
        if (menu.outputFull()) {
            return label("full");
        }
        if (menu.progress() == COOK_TICKS) {
            return label("no_paper");
        }
        if (menu.isRunning()) {
            return label("running", menu.progress() * 100 / COOK_TICKS);
        }
        return label(menu.fuelPercent() == 0 && !menu.getSlot(FUEL).hasItem() ? "no_fuel" : "ready");
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
        graphics.blit(BACKGROUND, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        for (int i = 0; i < OUTPUT; i++) {
            Slot slot = menu.getSlot(i);
            if (!slot.hasItem()) {
                graphics.blit(BACKGROUND, leftPos + slot.x, topPos + slot.y, i * 16, 212, 16, 16);
            }
            if (i >= BUTTER && i <= SUGAR && menu.batchMask() >= 0
                    && (menu.batchMask() & (1 << (i - BUTTER))) != 0) {
                graphics.fill(leftPos + slot.x + 3, topPos + 56, leftPos + slot.x + 13, topPos + 58, 0xFF43845C);
            }
        }
        int fill = (16 * menu.fuelPercent() + 99) / 100;
        if (fill > 0) {
            graphics.blit(BACKGROUND, leftPos + 85, topPos + 98 - fill, 96, 228 - fill, 10, fill);
        }
        int progress = menu.progress() * 76 / COOK_TICKS;
        if (progress > 0) {
            graphics.blit(BACKGROUND, leftPos + 122, topPos + 95, 0, 228, progress, 5);
        }
    }

    private void centered(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        int length = font.width(text);
        float scale = length <= width ? 1 : (float) width / length;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y + (1 - scale) * 4, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, -length / 2, 0, color, false);
        graphics.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        centered(graphics, title, 57, 7, 88, 0xFFFFF1BB);
        centered(graphics, status(), 159, 7, 90, 0xFFFFDE99);
        centered(graphics, label("corn"), 22, 26, 29, INK);
        centered(graphics, label("flavour"), 72, 26, 60, INK);
        centered(graphics, label("paper"), 22, 70, 29, INK);
        centered(graphics, label("fuel"), 72, 70, 48, INK);
        centered(graphics, label("output"), 160, 26, 80, INK);
        centered(graphics, SeedSnacks.popcorn(menu.previewMask()).getDescription(), 160, 82, 86, INK);
        graphics.drawString(font, playerInventoryTitle, 25, 115, INK, false);
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partial) {
        super.render(graphics, x, y, partial);
        renderTooltip(graphics, x, y);
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        if (hoveredSlot != null && !hoveredSlot.hasItem() && hoveredSlot.index < SIZE) {
            int index = hoveredSlot.index;
            Component hint = index >= OUTPUT ? SeedSnacks.popcorn(index - OUTPUT).getDescription()
                    : label("slot_" + index, menu.fuelPercent());
            graphics.renderTooltip(font, hint, x, y);
        } else if (isHovering(84, 80, 12, 20, x, y)) {
            graphics.renderTooltip(font, label("slot_5", menu.fuelPercent()), x, y);
        } else if (isHovering(116, 80, 88, 22, x, y)) {
            graphics.renderTooltip(font, label("batch", SeedSnacks.popcorn(menu.previewMask()).getDescription()), x, y);
        } else if (isHovering(42, 24, 60, 11, x, y)) {
            graphics.renderTooltip(font, label("mix"), x, y);
        }
    }
}
