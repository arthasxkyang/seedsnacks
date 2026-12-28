package seedsnacks;

import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

final class PopcornItem extends Item {
    private static final FoodProperties FOOD = new FoodProperties(1, 0.0F, true, 8.0F, Optional.empty(), List.of());
    private final PopcornFlavor flavor;

    PopcornItem(Properties properties, PopcornFlavor flavor) {
        super(properties.food(FOOD));
        this.flavor = flavor;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        ItemStack remaining = super.finishUsingItem(stack, level, entity);
        if (!level.isClientSide && entity instanceof Player player) {
            PopcornBuffs.apply(player, flavor);
        }
        return remaining;
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("tooltip.seedsnacks.popcorn." + key, args);
    }

    private static void ingredient(MutableComponent line, Component name, int count) {
        if (count > 0) {
            if (!line.getSiblings().isEmpty()) line.append(" · ");
            line.append(name).append(" ×" + count);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(text("eat").withStyle(ChatFormatting.GOLD));
        lines.add(text("food", (int) FOOD.eatSeconds(), FOOD.nutrition()).withStyle(ChatFormatting.GRAY));
        var ingredients = Component.empty();
        ingredient(ingredients, text("butter"), flavor.butter());
        ingredient(ingredients, Items.HONEY_BOTTLE.getDescription(), flavor.honey());
        ingredient(ingredients, Items.SUGAR.getDescription(), flavor.sugar());
        lines.add((flavor == PopcornFlavor.PLAIN ? text("plain") : text("recipe", ingredients))
                .withStyle(ChatFormatting.YELLOW));
        for (var bonus : flavor.bonuses()) {
            var effect = new MobEffectInstance(bonus.effect(), PopcornBuffs.DURATION, bonus.level() - 1);
            var duration = MobEffectUtil.formatDuration(effect, 1.0F, context.tickRate());
            lines.add(Component.translatable("potion.withDuration", bonus.label(), duration)
                    .withStyle(ChatFormatting.AQUA));
        }
        lines.add(text("replace").withStyle(ChatFormatting.GRAY));
    }
}
