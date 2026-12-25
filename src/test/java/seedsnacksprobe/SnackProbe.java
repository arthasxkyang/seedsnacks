package seedsnacksprobe;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** 仅在隔离专服中加载，按玩家实际可用的首个配方检查结果。 */
@Mod("seedsnacksprobe")
public final class SnackProbe {
    public SnackProbe() {
        NeoForge.EVENT_BUS.addListener(SnackProbe::started);
    }

    private static void started(ServerStartedEvent event) {
        try {
            verify(event.getServer().overworld());
        } catch (RuntimeException | AssertionError failure) {
            System.out.println("SEEDSNACKS_PROBE_FAILED " + failure);
            failure.printStackTrace(System.out);
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id))
                .orElseThrow(() -> new AssertionError("缺少物品 " + id));
    }

    private static Item eat(FakePlayer player, String name, int nutrition, int ticks) {
        Item snack = item("seedsnacks:" + name);
        ItemStack stack = new ItemStack(snack, 2);
        var hunger = player.getFoodData();
        hunger.setFoodLevel(8);
        hunger.setSaturation(0);
        var food = stack.getFoodProperties(player);
        check(food != null && food.nutrition() == nutrition, name + " 食物属性异常 " + food);
        check(stack.getUseDuration(player) == ticks, name + " 进食时间异常 " + stack.getUseDuration(player));
        ItemStack left = stack.finishUsingItem(player.level(), player);
        check(left.is(snack) && left.getCount() == 1, name + " 进食后剩余 " + left);
        check(hunger.getFoodLevel() == 8 + nutrition, name + " 进食后饥饿值 " + hunger.getFoodLevel());
        return snack;
    }

    private static <I extends RecipeInput, T extends Recipe<I>> void result(
            ServerLevel level, RecipeType<T> type, I input, Item expected, int count) {
        var match = level.getRecipeManager().getRecipeFor(type, input, level)
                .orElseThrow(() -> new AssertionError("缺少配方 " + type + " -> " + expected));
        ItemStack stack = match.value().assemble(input, level.registryAccess());
        check(match.id().getNamespace().equals("seedsnacks") && stack.is(expected) && stack.getCount() == count,
                match.id() + " 产出 " + stack + "，预期 " + count + " × " + expected);
    }

    private static void cook(ServerLevel level, Item raw, Item snack) {
        var input = new SingleRecipeInput(new ItemStack(raw));
        result(level, RecipeType.SMELTING, input, snack, 1);
        result(level, RecipeType.SMOKING, input, snack, 1);
        result(level, RecipeType.CAMPFIRE_COOKING, input, snack, 1);
    }

    private static CraftingInput grid(Item first, Item second, Item third) {
        return CraftingInput.of(2, 2, List.of(
                new ItemStack(first), ItemStack.EMPTY, new ItemStack(second), new ItemStack(third)));
    }

    private static void reject(ServerLevel level, CraftingInput input) {
        var matches = level.getRecipeManager().getRecipesFor(RecipeType.CRAFTING, input, level);
        check(matches.stream().noneMatch(r -> r.id().getNamespace().equals("seedsnacks")),
                "不应匹配小吃配方 " + input.items() + " -> " + matches);
    }

    private static void verify(ServerLevel level) {
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SnackProbe"));
        Item pumpkin = eat(player, "roasted_pumpkin_seeds", 1, 16);
        Item melon = eat(player, "roasted_melon_seeds", 1, 16);
        Item wheat = eat(player, "toasted_wheat", 1, 16);
        Item popcorn = eat(player, "popcorn", 2, 16);
        Item caramel = eat(player, "caramel_popcorn", 3, 16);
        Item brittle = eat(player, "honey_seed_brittle", 3, 32);
        Item mix = eat(player, "trail_mix", 4, 32);

        cook(level, Items.PUMPKIN_SEEDS, pumpkin);
        cook(level, Items.MELON_SEEDS, melon);
        cook(level, Items.WHEAT_SEEDS, wheat);
        var cornTag = TagKey.create(Registries.ITEM, ResourceLocation.parse("seedsnacks:corn_kernels"));
        var kernels = BuiltInRegistries.ITEM.getTag(cornTag)
                .map(tag -> tag.stream().map(holder -> holder.value()).toList()).orElse(List.of());
        if (ModList.get().isLoaded("farm_and_charm")) {
            check(kernels.contains(item("farm_and_charm:kernels")), "玉米粒标签缺少沉浸农艺的玉米粒");
            var ear = CraftingInput.of(1, 1, List.of(new ItemStack(item("farm_and_charm:corn"))));
            var shell = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, ear, level).orElseThrow();
            var corn = shell.value().assemble(ear, level.registryAccess());
            check(corn.is(item("farm_and_charm:kernels")) && corn.getCount() == 3, "玉米拆粒异常 " + corn);
        }
        for (Item kernel : kernels) {
            cook(level, kernel, popcorn);
        }
        if (kernels.isEmpty()) {
            check(level.getRecipeManager().getRecipes().stream().noneMatch(r ->
                    r.id().getNamespace().equals("seedsnacks")
                    && r.value().getResultItem(level.registryAccess()).is(popcorn)),
                    "没有玉米粒时仍加载了爆米花配方");
        }

        result(level, RecipeType.CRAFTING, grid(Items.SUGAR, popcorn, Items.AIR), caramel, 1);
        result(level, RecipeType.CRAFTING, grid(wheat, melon, pumpkin), mix, 1);
        var seeds = new ArrayList<>(List.of(pumpkin, melon));
        if (ModList.get().isLoaded("spawn")) {
            var sunflower = item("spawn:roasted_sunflower_seeds");
            seeds.add(sunflower);
            var raw = new SingleRecipeInput(new ItemStack(item("spawn:sunflower_seeds")));
            var original = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, raw, level).orElseThrow();
            check(original.value().assemble(raw, level.registryAccess()).is(sunflower), "原有烤葵花子配方已改变");
        }
        for (Item first : seeds) {
            for (Item second : seeds) {
                var input = grid(first, Items.HONEY_BOTTLE, second);
                result(level, RecipeType.CRAFTING, input, brittle, 2);
                var left = level.getRecipeManager().getRemainingItemsFor(RecipeType.CRAFTING, input, level);
                check(left.get(2).is(Items.GLASS_BOTTLE) && left.get(2).getCount() == 1
                        && left.stream().filter(stack -> !stack.isEmpty()).count() == 1,
                        "蜂蜜瓶返还异常 " + input.items() + " -> " + left);
            }
        }
        reject(level, grid(Items.PUMPKIN_SEEDS, Items.MELON_SEEDS, Items.WHEAT_SEEDS));
        reject(level, grid(Items.PUMPKIN_SEEDS, Items.HONEY_BOTTLE, Items.MELON_SEEDS));
        reject(level, grid(pumpkin, pumpkin, wheat));
        reject(level, grid(melon, melon, wheat));
        reject(level, grid(melon, Items.HONEY_BOTTLE, wheat));
        reject(level, grid(pumpkin, Items.HONEY_BOTTLE, Items.AIR));
        var recipes = level.getRecipeManager().getRecipes().stream().map(r -> r.id())
                .filter(id -> id.getNamespace().equals("seedsnacks")).collect(Collectors.toSet());
        var unlocked = level.getServer().getAdvancements().getAllAdvancements().stream()
                .filter(a -> a.id().getNamespace().equals("seedsnacks"))
                .flatMap(a -> a.value().rewards().recipes().stream()).collect(Collectors.toSet());
        check(recipes.size() == (kernels.isEmpty() ? 12 : 15) && recipes.equals(unlocked),
                "配方与配方书解锁不一致 " + recipes + " / " + unlocked);
        System.out.println("SEEDSNACKS_PROBE_OK foods=7 unlocks=" + unlocked.size() + " cooking=" + (3 + kernels.size()) * 3
                + " corn=" + kernels.size() + " brittle=" + seeds.size() * seeds.size() + " rejected=6");
    }
}
