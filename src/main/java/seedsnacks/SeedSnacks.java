package seedsnacks;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(SeedSnacks.ID)
public final class SeedSnacks {
    static final String ID = "seedsnacks";
    private static final String MACHINE_ID = "popcorn_machine";
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);

    static final DeferredBlock<PopcornMachineBlock> MACHINE = BLOCKS.registerBlock(
            MACHINE_ID, PopcornMachineBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED)
                    .strength(3.5F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
                    .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 10 : 0));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PopcornMachineBlockEntity>> MACHINE_ENTITY =
            ENTITIES.register(MACHINE_ID, () -> BlockEntityType.Builder.of(
                    PopcornMachineBlockEntity::new, MACHINE.get()).build(null));
    static final DeferredHolder<MenuType<?>, MenuType<PopcornMachineMenu>> MACHINE_MENU =
            MENUS.register(MACHINE_ID, () -> new MenuType<>(PopcornMachineMenu::new, FeatureFlags.DEFAULT_FLAGS));

    // 配料位从低到高依次为黄油、蜂蜜和糖，也是成品槽的排列顺序。
    private static final List<DeferredItem<Item>> POPCORN = List.of(
            snack("popcorn",                 2, 0.20F, true),
            snack("butter_popcorn",          3, 0.40F, true),
            snack("honey_popcorn",           3, 0.35F, true),
            snack("honey_butter_popcorn",    4, 0.45F, true),
            snack("caramel_popcorn",         3, 0.25F, true),
            snack("caramel_butter_popcorn",  4, 0.40F, true),
            snack("honey_caramel_popcorn",   4, 0.35F, true),
            snack("deluxe_popcorn",          5, 0.50F, true));

    static Item popcorn(int mask) {
        return POPCORN.get(mask).get();
    }

    public SeedSnacks(IEventBus bus) {
        snack("chocolate_popcorn",           4, 0.30F, true);
        snack("roasted_pumpkin_seeds",       1, 0.30F, true);
        snack("roasted_melon_seeds",         1, 0.30F, true);
        snack("pepper_salt_sunflower_seeds", 2, 0.30F, true);
        snack("five_spice_seeds",            2, 0.35F, true);
        snack("toasted_wheat",               1, 0.20F, true);
        snack("puffed_rice_candy",           3, 0.25F, true);
        snack("honey_seed_brittle",          3, 0.35F, false);
        snack("trail_mix",                   4, 0.45F, false);
        snack("travel_snack_pack",           8, 0.55F, false);
        ITEMS.registerSimpleBlockItem(MACHINE);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener(SeedSnacks::addCreativeItems);
    }

    private static DeferredItem<Item> snack(String name, int hunger, float saturation, boolean quick) {
        var food = new FoodProperties.Builder().nutrition(hunger).saturationModifier(saturation);
        if (quick) {
            food.fast();
        }
        return ITEMS.registerSimpleItem(name, new Item.Properties().food(food.build()));
    }

    private static void addCreativeItems(BuildCreativeModeTabContentsEvent event) {
        var tab = event.getTabKey().location();
        if (tab.equals(ResourceLocation.withDefaultNamespace("food_and_drinks"))) {
            ITEMS.getEntries().stream().filter(item -> item.get() != MACHINE.get().asItem())
                    .forEach(item -> event.accept(item.get()));
        } else if (tab.equals(ResourceLocation.withDefaultNamespace("functional_blocks"))) {
            event.accept(MACHINE.get());
        }
    }
}
