package seedsnacksprobe;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

    private static Set<Item> tag(String name, String... knownVariants) {
        var key = TagKey.create(Registries.ITEM, ResourceLocation.parse(name));
        var members = BuiltInRegistries.ITEM.getTag(key).stream()
                .flatMap(t -> t.stream()).map(holder -> holder.value()).collect(Collectors.toSet());
        for (String id : knownVariants) {
            if (ModList.get().isLoaded(ResourceLocation.parse(id).getNamespace())) {
                check(members.contains(item(id)), "标签 #" + name + " 缺少 " + id);
            }
        }
        return members;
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
                .orElseThrow(() -> new AssertionError("缺少配方 " + type + " "
                        + (input instanceof CraftingInput grid ? grid.items() : input) + " -> " + expected));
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

    private static void honey(ServerLevel level, Item first, Item second, Item expected) {
        var input = grid(first, Items.HONEY_BOTTLE, second);
        result(level, RecipeType.CRAFTING, input, expected, 2);
        var left = level.getRecipeManager().getRemainingItemsFor(RecipeType.CRAFTING, input, level);
        check(left.get(2).is(Items.GLASS_BOTTLE) && left.get(2).getCount() == 1
                && left.stream().filter(stack -> !stack.isEmpty()).count() == 1,
                "蜂蜜瓶返还异常 " + input.items() + " -> " + left);
    }

    private static void reject(ServerLevel level, CraftingInput input) {
        var matches = level.getRecipeManager().getRecipesFor(RecipeType.CRAFTING, input, level);
        check(matches.stream().noneMatch(r -> r.id().getNamespace().equals("seedsnacks")),
                "不应匹配小吃配方 " + input.items() + " -> " + matches);
    }

    private static void checkBook(ServerLevel level, int expected) {
        var recipes = level.getRecipeManager().getRecipes().stream().map(r -> r.id())
                .filter(id -> id.getNamespace().equals("seedsnacks")).collect(Collectors.toSet());
        var advancements = level.getServer().getAdvancements().getAllAdvancements().stream()
                .filter(a -> a.id().getNamespace().equals("seedsnacks")).toList();
        var unlocked = advancements.stream().flatMap(a -> a.value().rewards().recipes().stream())
                .collect(Collectors.toSet());
        check(recipes.size() == expected && advancements.size() == expected && recipes.equals(unlocked)
                && advancements.stream().allMatch(a -> a.value().rewards().recipes().size() == 1),
                "应有 " + expected + " 组配方与配方书解锁，实际为 " + recipes + " / " + unlocked);
    }

    private static void verify(ServerLevel level) {
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SnackProbe"));
        Item pumpkin = eat(player, "roasted_pumpkin_seeds", 1, 16);
        Item melon = eat(player, "roasted_melon_seeds", 1, 16);
        Item wheat = eat(player, "toasted_wheat", 1, 16);
        Item popcorn = eat(player, "popcorn", 2, 16);
        eat(player, "honey_popcorn", 3, 16);
        eat(player, "honey_butter_popcorn", 4, 16);
        eat(player, "caramel_butter_popcorn", 4, 16);
        eat(player, "honey_caramel_popcorn", 4, 16);
        eat(player, "deluxe_popcorn", 5, 16);
        Item caramel = eat(player, "caramel_popcorn", 3, 16);
        Item brittle = eat(player, "honey_seed_brittle", 3, 32);
        Item mix = eat(player, "trail_mix", 4, 32);
        Item butterPopcorn = eat(player, "butter_popcorn", 3, 16);
        Item salted = eat(player, "pepper_salt_sunflower_seeds", 2, 16);
        Item chocolate = eat(player, "chocolate_popcorn", 4, 16);
        Item candy = eat(player, "puffed_rice_candy", 3, 16);
        Item spiced = eat(player, "five_spice_seeds", 2, 16);
        Item pack = eat(player, "travel_snack_pack", 8, 32);

        cook(level, Items.PUMPKIN_SEEDS, pumpkin);
        cook(level, Items.MELON_SEEDS, melon);
        cook(level, Items.WHEAT_SEEDS, wheat);
        var kernels = tag("seedsnacks:corn_kernels", "farm_and_charm:kernels");
        if (ModList.get().isLoaded("farm_and_charm")) {
            var ear = CraftingInput.of(1, 1, List.of(new ItemStack(item("farm_and_charm:corn"))));
            var shell = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, ear, level).orElseThrow();
            var corn = shell.value().assemble(ear, level.registryAccess());
            check(corn.is(item("farm_and_charm:kernels")) && corn.getCount() == 3, "玉米拆粒异常 " + corn);
        }
        check(level.getRecipeManager().getRecipes().stream().noneMatch(r ->
                r.id().getNamespace().equals("seedsnacks")
                && r.value().getResultItem(level.registryAccess()).is(popcorn)),
                "仍有配方能绕过爆米花机直接生产原味爆米花");
        var machine = CraftingInput.of(3, 3, List.of(
                Items.IRON_INGOT, Items.REDSTONE, Items.IRON_INGOT,
                Items.GLASS, Items.AIR, Items.GLASS,
                Items.IRON_INGOT, Items.FURNACE, Items.IRON_INGOT).stream().map(ItemStack::new).toList());
        result(level, RecipeType.CRAFTING, machine, item("seedsnacks:popcorn_machine"), 1);

        result(level, RecipeType.CRAFTING, grid(Items.SUGAR, popcorn, Items.AIR), caramel, 1);
        result(level, RecipeType.CRAFTING, grid(wheat, melon, pumpkin), mix, 1);
        result(level, RecipeType.CRAFTING, grid(Items.COCOA_BEANS, popcorn, Items.SUGAR), chocolate, 1);
        var sunflowerSeeds = tag("seedsnacks:roasted_sunflower_seeds", "spawn:roasted_sunflower_seeds");
        if (ModList.get().isLoaded("spawn")) {
            var sunflower = item("spawn:roasted_sunflower_seeds");
            var raw = new SingleRecipeInput(new ItemStack(item("spawn:sunflower_seeds")));
            var original = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, raw, level).orElseThrow();
            check(original.value().assemble(raw, level.registryAccess()).is(sunflower), "原有烤葵花子配方已改变");
        }
        var seeds = tag("seedsnacks:roasted_seeds");
        var expectedSeeds = new HashSet<>(sunflowerSeeds);
        expectedSeeds.addAll(List.of(pumpkin, melon));
        check(seeds.equals(expectedSeeds), "熟瓜子标签异常 " + seeds);
        for (Item first : seeds) {
            for (Item second : seeds) {
                honey(level, first, second, brittle);
            }
        }

        var invalid = new ArrayList<>(List.of(
                grid(Items.PUMPKIN_SEEDS, Items.MELON_SEEDS, Items.WHEAT_SEEDS),
                grid(Items.PUMPKIN_SEEDS, Items.HONEY_BOTTLE, Items.MELON_SEEDS),
                grid(pumpkin, pumpkin, wheat), grid(melon, melon, wheat),
                grid(melon, Items.HONEY_BOTTLE, wheat), grid(pumpkin, Items.HONEY_BOTTLE, Items.AIR),
                grid(popcorn, Items.COCOA_BEANS, Items.AIR), grid(Items.COCOA_BEANS, Items.SUGAR, wheat),
                grid(wheat, Items.SUGAR, Items.HONEY_BOTTLE), grid(mix, brittle, Items.PUMPKIN_SEEDS),
                grid(mix, brittle, wheat), grid(mix, brittle, Items.AIR)));
        var butter = tag("c:butter", "bakeries:butter_cube", "farm_and_charm:butter");
        for (Item variant : butter) {
            result(level, RecipeType.CRAFTING, grid(variant, popcorn, Items.AIR), butterPopcorn, 1);
            invalid.add(grid(variant, wheat, Items.AIR));
        }
        var salt = tag("c:salt", "bakeries:salt", "kaleidoscope_chinesefood:salt");
        for (Item variant : salt) {
            for (Item sunflower : sunflowerSeeds) {
                result(level, RecipeType.CRAFTING, grid(variant, sunflower, Items.AIR), salted, 1);
            }
            if (ModList.get().isLoaded("spawn")) {
                invalid.add(grid(variant, item("spawn:sunflower_seeds"), Items.AIR));
            }
        }
        var rice = tag("seedsnacks:rice", "farmersdelight:rice", "kaleidoscope_cookery:rice");
        check(rice.containsAll(tag("c:crops/rice")), "米花糖缺少通用稻米标签中的原料");
        for (Item variant : rice) {
            honey(level, Items.SUGAR, variant, candy);
            invalid.add(grid(variant, Items.SUGAR, Items.AIR));
        }
        var spices = tag("seedsnacks:spices");
        var expectedSpices = new HashSet<>(tag("c:crops/chilipepper", "kaleidoscope_cookery:green_chili",
                "kaleidoscope_cookery:red_chili"));
        expectedSpices.addAll(tag("c:spices"));
        check(spices.equals(expectedSpices), "香料标签异常 " + spices + "，预期 " + expectedSpices);
        for (Item variant : spices) {
            for (Item seed : seeds) {
                result(level, RecipeType.CRAFTING, grid(variant, seed, Items.AIR), spiced, 1);
            }
            invalid.add(grid(variant, Items.MELON_SEEDS, Items.AIR));
        }
        var travel = tag("seedsnacks:travel_seeds");
        var expectedTravel = new HashSet<>(seeds);
        expectedTravel.addAll(List.of(salted, spiced));
        check(travel.equals(expectedTravel), "旅行零食包用料异常 " + travel);
        for (Item variant : travel) {
            result(level, RecipeType.CRAFTING, grid(variant, brittle, mix), pack, 1);
        }
        invalid.forEach(input -> reject(level, input));

        int expected = 15 + (butter.isEmpty() ? 0 : 1)
                + (salt.isEmpty() || sunflowerSeeds.isEmpty() ? 0 : 1)
                + (rice.isEmpty() ? 0 : 1) + (spices.isEmpty() ? 0 : 1);
        checkBook(level, expected);
        MachineProbe.verify(level, player, kernels, butter);
        System.out.println("SEEDSNACKS_PROBE_OK foods=18 unlocks=" + expected + " cooking=9"
                + " corn=" + kernels.size() + " brittle=" + seeds.size() * seeds.size() + " butter=" + butter.size()
                + " salt=" + salt.size() + " rice=" + rice.size() + " spices=" + spices.size()
                + " five_spice=" + spices.size() * seeds.size() + " travel=" + travel.size()
                + " rejected=" + invalid.size());
    }
}
