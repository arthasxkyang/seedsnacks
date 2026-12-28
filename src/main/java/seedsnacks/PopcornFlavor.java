package seedsnacks;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;

/** 声明顺序也是机器存档里的成品槽顺序。前八项沿用 0.3.x 的编号，新口味只能追加。 */
enum PopcornFlavor {
    PLAIN("popcorn", 0, 0, 0),
    BUTTER("butter_popcorn", 1, 0, 0),
    HONEY("honey_popcorn", 0, 1, 0),
    HONEY_BUTTER("honey_butter_popcorn", 1, 1, 0),
    CARAMEL("caramel_popcorn", 0, 0, 1),
    CARAMEL_BUTTER("caramel_butter_popcorn", 1, 0, 1),
    HONEY_CARAMEL("honey_caramel_popcorn", 0, 1, 1),
    DELUXE("deluxe_popcorn", 1, 1, 1),
    DOUBLE_BUTTER("double_butter_popcorn", 2, 0, 0),
    DOUBLE_HONEY("double_honey_popcorn", 0, 2, 0),
    DOUBLE_CARAMEL("double_caramel_popcorn", 0, 0, 2),
    TRIPLE_BUTTER("triple_butter_popcorn", 3, 0, 0),
    TRIPLE_HONEY("triple_honey_popcorn", 0, 3, 0),
    TRIPLE_CARAMEL("triple_caramel_popcorn", 0, 0, 3),
    HONEY_DOUBLE_BUTTER("honey_double_butter_popcorn", 2, 1, 0),
    CARAMEL_DOUBLE_BUTTER("caramel_double_butter_popcorn", 2, 0, 1),
    DOUBLE_HONEY_BUTTER("double_honey_butter_popcorn", 1, 2, 0),
    DOUBLE_HONEY_CARAMEL("double_honey_caramel_popcorn", 0, 2, 1),
    DOUBLE_CARAMEL_BUTTER("double_caramel_butter_popcorn", 1, 0, 2),
    HONEY_DOUBLE_CARAMEL("honey_double_caramel_popcorn", 0, 1, 2);

    private static final PopcornFlavor[] ALL = values();
    static final int COUNT = ALL.length;
    private final String id;
    private final int butter;
    private final int honey;
    private final int sugar;
    private final List<Bonus> bonuses;

    PopcornFlavor(String id, int butter, int honey, int sugar) {
        this.id = id;
        this.butter = butter;
        this.honey = honey;
        this.sugar = sugar;
        var list = new ArrayList<Bonus>();
        if (butter > 0) list.add(new Bonus(MobEffects.MOVEMENT_SPEED, butter));
        if (honey > 0) list.add(new Bonus(MobEffects.HEALTH_BOOST, honey));
        if (sugar > 0) list.add(new Bonus(MobEffects.DIG_SPEED, sugar));
        if (list.isEmpty()) list.add(new Bonus(MobEffects.LUCK, 1));
        if (list.size() == 3) list.add(new Bonus(MobEffects.DAMAGE_RESISTANCE, 1));
        this.bonuses = List.copyOf(list);
    }

    static PopcornFlavor of(int butter, int honey, int sugar) {
        for (var flavor : ALL) {
            if (flavor.butter == butter && flavor.honey == honey && flavor.sugar == sugar) {
                return flavor;
            }
        }
        throw new IllegalArgumentException("配料份数异常 " + butter + "/" + honey + "/" + sugar);
    }

    static PopcornFlavor at(int index) {
        return ALL[index];
    }

    String id() { return id; }
    int butter() { return butter; }
    int honey() { return honey; }
    int sugar() { return sugar; }
    List<Bonus> bonuses() { return bonuses; }

    record Bonus(Holder<MobEffect> effect, int level) {
        Component label() {
            return Component.translatable(effect.value().getDescriptionId()).append(" " + "I".repeat(level));
        }
    }
}
