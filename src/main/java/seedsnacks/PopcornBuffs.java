package seedsnacks;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * 原版同类效果会合并，较短的效果甚至可能被直接丢弃。单独保存没有吃这一袋时
 * 应有的同类效果，换口味时还原。其他类型的药水、信标和模组效果不参与处理。
 */
final class PopcornBuffs {
    static final int DURATION = 15 * 60 * 20;
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, SeedSnacks.ID);

    private static final class Layer {
        static final Codec<Layer> CODEC = RecordCodecBuilder.create(b -> b.group(
                MobEffect.CODEC.fieldOf("effect").forGetter(layer -> layer.type),
                MobEffectInstance.CODEC.optionalFieldOf("external").forGetter(layer -> Optional.ofNullable(layer.other))
        ).apply(b, (type, other) -> new Layer(type, other.orElse(null))));

        final Holder<MobEffect> type;
        MobEffectInstance other;
        // 原版 update 就地合并。第三方若直接换掉实例，应放弃对此效果的管理。
        private MobEffectInstance current;

        Layer(Holder<MobEffect> type, MobEffectInstance other) {
            this.type = type;
            this.other = other;
        }

        void addExternal(MobEffectInstance instance) {
            if (other == null) other = copy(instance);
            else other.update(instance);
        }

        boolean attached(Player player) {
            var live = player.getEffect(type);
            if (current == null) current = live;
            return live != null && live == current;
        }
    }

    private static final Codec<PopcornBuffs> CODEC = RecordCodecBuilder.create(b -> b.group(
            Codec.intRange(1, DURATION).fieldOf("remaining").forGetter(state -> state.remaining),
            Layer.CODEC.listOf().fieldOf("layers").forGetter(state -> state.layers)
    ).apply(b, PopcornBuffs::new));
    private static final Supplier<AttachmentType<PopcornBuffs>> ACTIVE =
            TYPES.register("popcorn_buffs", () -> AttachmentType.builder(PopcornBuffs::new).serialize(CODEC).build());

    private final List<Layer> layers;
    private int remaining;

    private PopcornBuffs() {
        this(DURATION, List.of());
    }

    private PopcornBuffs(int remaining, List<Layer> layers) {
        this.remaining = remaining;
        this.layers = new ArrayList<>(layers);
    }

    static void register(IEventBus bus) {
        TYPES.register(bus);
        NeoForge.EVENT_BUS.addListener(PopcornBuffs::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PopcornBuffs::added);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PopcornBuffs::removed);
    }

    // 拷贝构造器会丢失短时强效药水背后的长时弱效果。用原版序列化保留整条效果链。
    private static MobEffectInstance copy(MobEffectInstance effect) {
        return effect == null ? null : MobEffectInstance.load((CompoundTag) effect.save());
    }

    static void apply(Player player, PopcornFlavor flavor) {
        var previous = player.removeData(ACTIVE);
        var next = new PopcornBuffs();
        for (var bonus : flavor.bonuses()) {
            var type = bonus.effect();
            var layer = previous == null ? null : previous.find(type);
            if (layer != null) previous.layers.remove(layer);
            boolean replacing = layer != null && layer.attached(player);
            if (!replacing) layer = new Layer(type, copy(player.getEffect(type)));
            var external = layer.other;
            int strength = bonus.level() - 1;
            // MobEffectInstance.update 即使不改变强度也会覆盖粒子和图标。
            if (external != null && external.getAmplifier() >= strength
                    && (external.isInfiniteDuration() || external.getDuration() >= DURATION)) {
                if (replacing) player.forceAddEffect(external, player);
                continue;
            }
            boolean stronger = external != null && external.getAmplifier() > strength;
            var fresh = new MobEffectInstance(type, DURATION, strength, stronger && external.isAmbient(),
                    stronger && external.isVisible(), !stronger || external.showIcon());
            if (!replacing) {
                player.addEffect(fresh);
            } else {
                // 同类效果一次更新到新强度，避免刷新生命提升时先移除导致额外生命丢失。
                var merged = copy(external);
                if (merged != null) merged.update(fresh);
                player.forceAddEffect(merged == null ? fresh : merged, player);
            }
            layer.current = player.getEffect(type);
            if (layer.current != null) next.layers.add(layer);
        }
        if (previous != null) {
            for (var layer : previous.layers) {
                if (!layer.attached(player)) continue;
                if (layer.other == null) player.removeEffect(layer.type);
                else player.forceAddEffect(layer.other, player);
            }
        }
        if (!next.layers.isEmpty()) player.setData(ACTIVE, next);
    }

    private Layer find(Holder<MobEffect> type) {
        for (var layer : layers) {
            if (layer.type.equals(type)) return layer;
        }
        return null;
    }

    private static void added(MobEffectEvent.Added event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) return;
        var state = player.getExistingDataOrNull(ACTIVE);
        if (state == null) return;
        var instance = event.getEffectInstance();
        var layer = state.find(instance.getEffect());
        if (layer != null && layer.attached(player)) layer.addExternal(instance);
    }

    private static void removed(MobEffectEvent.Remove event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) return;
        var state = player.getExistingDataOrNull(ACTIVE);
        if (state != null) {
            state.layers.removeIf(layer -> layer.type.equals(event.getEffect()));
            if (state.layers.isEmpty()) player.removeData(ACTIVE);
        }
    }

    private static void tick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;
        var state = player.getExistingDataOrNull(ACTIVE);
        if (state == null) return;
        if (--state.remaining <= 0) {
            player.removeData(ACTIVE);
            // 在原版效果扣除最后一刻之前恢复尚在生效的药水及其显示设置。
            for (var layer : state.layers) {
                if (layer.other != null && layer.attached(player)) player.forceAddEffect(layer.other, player);
            }
            return;
        }
        // 只计在线游戏刻。五种被动增益均无周期动作，备份与其隐藏层同步倒计时。
        for (var layer : state.layers) {
            if (!layer.attached(player)) continue;
            if (layer.other != null && !layer.other.tick(player, () -> {})) layer.other = null;
        }
    }
}
