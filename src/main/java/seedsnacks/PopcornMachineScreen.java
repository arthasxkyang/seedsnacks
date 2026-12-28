package seedsnacks;

import static seedsnacks.PopcornMachineBlockEntity.COOK_TICKS;
import static seedsnacks.PopcornMachineBlockEntity.CORN;
import static seedsnacks.PopcornMachineBlockEntity.FIRST_INGREDIENT;
import static seedsnacks.PopcornMachineBlockEntity.FUEL;
import static seedsnacks.PopcornMachineBlockEntity.KERNELS_PER_BATCH;
import static seedsnacks.PopcornMachineBlockEntity.LAST_INGREDIENT;
import static seedsnacks.PopcornMachineBlockEntity.OUTPUT;
import static seedsnacks.PopcornMachineBlockEntity.SIZE;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class PopcornMachineScreen extends AbstractContainerScreen<PopcornMachineMenu> {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            SeedSnacks.ID, "textures/gui/popcorn_machine.png");
    private static final int INK = 0xFF502E27;
    private static final int CREAM = 0xFFFFF1BB;
    private static final int GOLD = 0xFFFFDE99;

    PopcornMachineScreen(PopcornMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 248;
        imageHeight = 228;
    }

    private static MutableComponent label(String key, Object... args) {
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
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            int used = menu.usedIngredient(i);
            if (!slot.hasItem()) {
                // 空的配料槽显示通用加号，已投料的格子保留本锅配料的缩影。
                int icon = used > 0 ? 64 + used * 16 : i == FUEL ? 48 : Math.min(i, FIRST_INGREDIENT) * 16;
                graphics.blit(BACKGROUND, x, y, icon, 228, 16, 16);
            }
            if (used > 0) {
                graphics.blit(BACKGROUND, x, y + 18, 80 + (used - 1) * 16, 245, 16, 5);
            }
        }
        Slot target = menu.getSlot(OUTPUT + menu.previewMask());
        graphics.blit(BACKGROUND, leftPos + target.x - 2, topPos + target.y - 2, 128, 228, 20, 20);
        int fire = (16 * menu.fuelPercent() + 99) / 100;
        if (fire > 0) {
            graphics.blit(BACKGROUND, leftPos + 48, topPos + 96 - fire, 64, 244 - fire, 12, fire);
        }
        int progress = menu.progress() * 100 / COOK_TICKS;
        if (progress > 0) {
            graphics.blit(BACKGROUND, leftPos + 14, topPos + 105, 0, 251, progress, 5);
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
        centered(graphics, title, 64, 7, 92, CREAM);
        centered(graphics, status(), 186, 7, 104, GOLD);
        centered(graphics, label("corn"), 26, 27, 31, INK);
        centered(graphics, label("flavour"), 70, 27, 44, INK);
        centered(graphics, label("paper"), 26, 68, 31, INK);
        centered(graphics, label("fuel"), 84, 68, 60, INK);
        centered(graphics, Component.literal(menu.fuelPercent() + "%"), 101, 85, 28, INK);
        centered(graphics, label("output"), 189, 26, 68, INK);

        int preview = menu.previewMask();
        graphics.renderFakeItem(SeedSnacks.popcorn(preview).getDefaultInstance(), 11, 122);
        centered(graphics, SeedSnacks.popcorn(preview).getDescription(), 85, 126, 110, CREAM);
        var bonuses = PopcornFlavor.at(preview).bonuses();
        int x = 193 - bonuses.size() * 12;
        for (var bonus : bonuses) {
            var icon = minecraft.getMobEffectTextures().get(bonus.effect());
            graphics.blit(BACKGROUND, x - 1, 122, 149, 228, 16, 16);
            graphics.blit(x, 123, 0, 14, 14, icon);
            graphics.drawString(font, "I".repeat(bonus.level()), x + 15, 126, GOLD, false);
            x += 24;
        }
    }

    private List<Component> inputHints(int index) {
        if (index < FIRST_INGREDIENT || index > LAST_INGREDIENT) {
            return List.of(label("slot_" + index, menu.fuelPercent()).withStyle(ChatFormatting.GOLD));
        }
        if (menu.isUsed(index)) {
            Component ingredient = switch (menu.usedIngredient(index)) {
                case 1 -> Component.translatable("tooltip.seedsnacks.popcorn.butter");
                case 2 -> Items.HONEY_BOTTLE.getDescription();
                default -> Items.SUGAR.getDescription();
            };
            return List.of(label("used", ingredient).withStyle(ChatFormatting.GREEN),
                    label("next").withStyle(ChatFormatting.GRAY));
        }
        return List.of(label("mix").withStyle(ChatFormatting.GOLD),
                label("repeat").withStyle(ChatFormatting.GRAY));
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = super.getTooltipFromContainerItem(stack);
        if (hoveredSlot != null && hoveredSlot.index < OUTPUT) {
            lines = new ArrayList<>(lines);
            lines.addAll(inputHints(hoveredSlot.index));
        }
        return lines;
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partial) {
        super.render(graphics, x, y, partial);
        renderTooltip(graphics, x, y);
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        if (hoveredSlot != null) {
            int index = hoveredSlot.index;
            if (!hoveredSlot.hasItem() && index < SIZE) {
                if (index < OUTPUT) {
                    graphics.renderComponentTooltip(font, inputHints(index), x, y);
                } else {
                    graphics.renderTooltip(font, SeedSnacks.popcorn(index - OUTPUT).getDefaultInstance(), x, y);
                }
            }
        } else if (isHovering(8, 121, 232, 18, x, y)) {
            graphics.renderTooltip(font, SeedSnacks.popcorn(menu.previewMask()).getDefaultInstance(), x, y);
        } else if (isHovering(47, 78, 70, 20, x, y)) {
            graphics.renderComponentTooltip(font, inputHints(FUEL), x, y);
        } else if (isHovering(47, 25, 70, 11, x, y)) {
            graphics.renderComponentTooltip(font, List.of(label("mix"), label("repeat")), x, y);
        } else {
            for (int i = FIRST_INGREDIENT; i <= LAST_INGREDIENT; i++) {
                Slot slot = menu.getSlot(i);
                if (menu.isUsed(i) && isHovering(slot.x, slot.y + 18, 16, 5, x, y)) {
                    graphics.renderComponentTooltip(font, inputHints(i), x, y);
                    break;
                }
            }
        }
    }
}
