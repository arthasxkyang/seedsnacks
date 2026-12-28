package seedsnacksprobe;

import com.mojang.authlib.GameProfile;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** 独立列出菜单顺序和期望强度，避免用模组的计算结果验证自身。 */
final class PopcornProbe {
    private static final int DURATION = 18_000;
    private static final String[] NAMES = {
        "popcorn", "butter_popcorn", "honey_popcorn", "honey_butter_popcorn", "caramel_popcorn",
        "caramel_butter_popcorn", "honey_caramel_popcorn", "deluxe_popcorn",
        "double_butter_popcorn", "double_honey_popcorn", "double_caramel_popcorn",
        "triple_butter_popcorn", "triple_honey_popcorn", "triple_caramel_popcorn",
        "honey_double_butter_popcorn", "caramel_double_butter_popcorn", "double_honey_butter_popcorn",
        "double_honey_caramel_popcorn", "double_caramel_butter_popcorn", "honey_double_caramel_popcorn"
    };
    private static final int[] STRENGTH = {
        0, 100, 10, 110, 1, 101, 11, 111, 200, 20, 2, 300, 30, 3, 210, 201, 120, 21, 102, 12
    };

    private static void check(boolean value, String detail) {
        if (!value) throw new AssertionError(detail);
    }

    private static Item bag(int i) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("seedsnacks:" + NAMES[i])).orElseThrow();
    }

    private static void effect(FakePlayer player, Holder<MobEffect> type, int level, int ticks) {
        var active = player.getEffect(type);
        check(level == 0 ? active == null : active != null && active.getAmplifier() == level - 1
                && active.getDuration() == ticks,
                type + " 预期等级 " + level + " 时长 " + ticks + "，实际 " + active);
    }

    private static final class Taster extends FakePlayer {
        Taster(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "PopcornProbe"));
        }

        void chew(int ticks) {
            for (int i = 0; i < ticks; i++) updateUsingItem(getUseItem());
        }

        void advanceEffects(int ticks) {
            for (int i = 0; i < ticks; i++) {
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Pre(this));
                tickEffects();
            }
        }
    }

    private static void verifyBag(Taster player, int index) {
        var item = bag(index);
        var stack = new ItemStack(item, 3);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hunger = player.getFoodData();
        hunger.setFoodLevel(20);
        hunger.setSaturation(0);
        var food = stack.getFoodProperties(player);
        check(food != null && food.nutrition() == 1 && food.saturation() == 0 && food.canAlwaysEat()
                && food.eatSeconds() == 8 && stack.getUseDuration(player) == 160
                && stack.getMaxStackSize() == 64, item + " 属性异常 " + food);

        stack.use(player.level(), player, InteractionHand.MAIN_HAND);
        check(player.isUsingItem() && player.getUseItemRemainingTicks() == 160, item + " 无法满饱食用");
        player.chew(80);
        player.releaseUsingItem();
        check(!player.isUsingItem() && stack.getCount() == 3 && player.getActiveEffects().isEmpty(),
                item + " 中断进食时已扣物或产生效果");
        stack.use(player.level(), player, InteractionHand.MAIN_HAND);
        player.chew(159);
        check(player.getUseItemRemainingTicks() == 1 && stack.getCount() == 3 && player.getActiveEffects().isEmpty(),
                item + " 第 159 刻已扣物或产生效果");
        player.chew(1);
        check(!player.isUsingItem() && stack.getCount() == 2 && hunger.getFoodLevel() == 20
                && hunger.getSaturationLevel() == 0,
                item + " 满饱食用消耗有误");
        int code = STRENGTH[index];
        effect(player, MobEffects.MOVEMENT_SPEED, code / 100, DURATION);
        effect(player, MobEffects.HEALTH_BOOST, code / 10 % 10, DURATION);
        effect(player, MobEffects.DIG_SPEED, code % 10, DURATION);
        effect(player, MobEffects.LUCK, code == 0 ? 1 : 0, DURATION);
        effect(player, MobEffects.DAMAGE_RESISTANCE, code == 111 ? 1 : 0, DURATION);
        effect(player, MobEffects.NIGHT_VISION, 0, 0);
        check(player.getMaxHealth() == 20 + code / 10 % 10 * 4, item + " 生命上限有误");

        player.setHealth(player.getMaxHealth());
        for (var current : player.getActiveEffects()) current.tick(player, () -> {});
        hunger.setFoodLevel(8);
        stack.finishUsingItem(player.level(), player);
        check(player.getHealth() == player.getMaxHealth(), item + " 刷新时丢失生命值");
        check(stack.getCount() == 1 && hunger.getFoodLevel() == 9 && hunger.getSaturationLevel() == 0,
                item + " 进食后的饥饿值或饱和度有误");
        for (var current : player.getActiveEffects()) {
            check(current.getDuration() == DURATION, item + " 刷新时长有误 " + current);
        }
        player.removeAllEffects();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private static void eat(FakePlayer player, int index) {
        new ItemStack(bag(index)).finishUsingItem(player.level(), player);
    }

    private static void verifySwitch(Taster player) {
        eat(player, 7);
        eat(player, 0);
        effect(player, MobEffects.LUCK, 1, DURATION);
        check(player.getActiveEffects().size() == 1, "豪华换原味时未清除旧增益");
        eat(player, 11);
        eat(player, 1);
        effect(player, MobEffects.MOVEMENT_SPEED, 1, DURATION);
        check(player.getActiveEffects().size() == 1, "切换口味后残留其他效果");
        player.removeAllEffects();

        // 已有短药水，期间收到另一种强效药水、一次信标刷新和无关增益。
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 500, 0));
        player.addEffect(new MobEffectInstance(MobEffects.HEALTH_BOOST, 40_000, 1));
        player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 300, 0));
        eat(player, 7);
        effect(player, MobEffects.HEALTH_BOOST, 2, 40_000);
        check(player.getEffect(MobEffects.HEALTH_BOOST).isVisible(), "不应隐藏已有高级药水的粒子");
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 280, 0, true, true));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 120, 1));
        player.advanceEffects(10);
        var saved = player.saveWithoutId(new CompoundTag());
        player = new Taster((ServerLevel) player.level());
        player.load(saved);
        eat(player, 0);
        effect(player, MobEffects.MOVEMENT_SPEED, 1, 490);
        effect(player, MobEffects.HEALTH_BOOST, 2, 39_990);
        effect(player, MobEffects.DIG_SPEED, 1, 270);
        effect(player, MobEffects.DAMAGE_RESISTANCE, 2, 110);
        effect(player, MobEffects.WATER_BREATHING, 1, 290);
        player.removeAllEffects();
        eat(player, 11);
        player.removeAllEffects();
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 640, 1));
        eat(player, 0);
        effect(player, MobEffects.MOVEMENT_SPEED, 2, 640);
        player.removeAllEffects();

        eat(player, 1);
        player.forceAddEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 2400, 3), player);
        eat(player, 0);
        effect(player, MobEffects.MOVEMENT_SPEED, 4, 2400);
        player.removeAllEffects();

        // 计满 15 分钟，弱而长的药水应恢复，普通增益应到期。
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, DURATION + 200, 0));
        eat(player, 14);
        player.advanceEffects(DURATION - 1);
        effect(player, MobEffects.MOVEMENT_SPEED, 2, 1);
        effect(player, MobEffects.HEALTH_BOOST, 1, 1);
        player.advanceEffects(1);
        effect(player, MobEffects.MOVEMENT_SPEED, 1, 200);
        effect(player, MobEffects.HEALTH_BOOST, 0, 0);
        check(player.getEffect(MobEffects.MOVEMENT_SPEED).isVisible(), "爆米花到期后药水粒子错误");
        player.removeAllEffects();
    }

    static void verify(ServerLevel level) {
        var player = new Taster(level);
        var items = new HashSet<Item>();
        for (int i = 0; i < NAMES.length; i++) {
            check(items.add(bag(i)), "口味物品重复 " + NAMES[i]);
            verifyBag(player, i);
        }
        verifySwitch(player);
        var old = new CompoundTag();
        old.putString("id", "seedsnacks:chocolate_popcorn");
        old.putInt("count", 23);
        var migrated = ItemStack.parse(level.registryAccess(), old).orElseThrow();
        check(migrated.is(bag(4)) && migrated.getCount() == 23, "旧版巧克力迁移有误 " + migrated);
        System.out.println("SEEDSNACKS_BUFFS_OK flavors=" + items.size()
                + " full=true interrupt=80 finish=160 refresh=true switch=true external=true reload=true"
                + " expires=18000 chocolate=true");
    }
}
