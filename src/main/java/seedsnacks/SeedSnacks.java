package seedsnacks;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(SeedSnacks.ID)
public final class SeedSnacks {
    static final String ID = "seedsnacks";
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);

    public SeedSnacks(IEventBus bus) {
        snack("popcorn",               2, 0.20F, true);
        snack("caramel_popcorn",       3, 0.25F, true);
        snack("roasted_pumpkin_seeds", 1, 0.30F, true);
        snack("roasted_melon_seeds",   1, 0.30F, true);
        snack("toasted_wheat",         1, 0.20F, true);
        snack("honey_seed_brittle",    3, 0.35F, false);
        snack("trail_mix",             4, 0.45F, false);
        ITEMS.register(bus);
        bus.addListener(SeedSnacks::addFoods);
    }

    private static void snack(String name, int hunger, float saturation, boolean quick) {
        var food = new FoodProperties.Builder().nutrition(hunger).saturationModifier(saturation);
        if (quick) {
            food.fast();
        }
        ITEMS.registerSimpleItem(name, new Item.Properties().food(food.build()));
    }

    private static void addFoods(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().location().equals(ResourceLocation.withDefaultNamespace("food_and_drinks"))) {
            ITEMS.getEntries().forEach(item -> event.accept(item.get()));
        }
    }
}
