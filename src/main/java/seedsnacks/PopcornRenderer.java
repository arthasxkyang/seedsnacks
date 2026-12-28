package seedsnacks;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.EnumSet;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** 玻璃仓内的十六粒玉米共用模型，抛物线和落点由同一锅的进度决定。 */
final class PopcornRenderer implements BlockEntityRenderer<PopcornMachineBlockEntity> {
    private static final RenderType LAYER = RenderType.entitySolid(
            ResourceLocation.fromNamespaceAndPath(SeedSnacks.ID, "textures/entity/kernels.png"));
    private static final ModelPart.Cube GRAIN = cube(0, -2, -1.5F, -1.5F, 4, 3, 3);
    // 花瓣有交叠，外侧面错开少许以避免翻转时深度冲突。
    private static final ModelPart.Cube[] PUFF = {
            cube(8, -2, -2, -2, 4, 4, 4),
            cube(18, -3, 0, -3, 4, 4, 4),
            cube(28, 0, -1, -2.16F, 4, 4, 4),
            cube(38, -1.2F, -2.18F, -3.22F, 3, 3, 3),
            cube(18, -2.1F, -3, 0, 5, 4, 4),
            cube(28, -4, -1.86F, -1.84F, 3, 3, 4)
    };
    // 与成品格同序。增加黄油偏亮黄，增加蜂蜜偏琥珀色，增加焦糖则偏红棕。
    private static final int[] GLAZE = {
            0xFFFFFFFF, 0xFFFFED99, 0xFFFFC668, 0xFFFFD47A, 0xFFE99B59,
            0xFFFFB579, 0xFFE9934A, 0xFFFFAD4D, 0xFFFFE167, 0xFFFFAC39,
            0xFFC56B39, 0xFFFFD13D, 0xFFED881E, 0xFFA44928, 0xFFFFD655,
            0xFFFFC05A, 0xFFFFBB45, 0xFFEB8628, 0xFFE6844A, 0xFFD97830
    };

    private static ModelPart.Cube cube(int v, float x, float y, float z, int w, int h, int d) {
        return new ModelPart.Cube(0, v, x, y, z, w, h, d, 0, 0, 0, false, 64, 64, EnumSet.allOf(Direction.class));
    }

    @Override
    public int getViewDistance() {
        return 32;
    }

    @Override
    public void render(PopcornMachineBlockEntity machine, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        int flavor = machine.batchMask();
        if (flavor < 0 || flavor >= GLAZE.length) {
            return;
        }
        float ticks = machine.renderProgress(partial);
        VertexConsumer out = buffers.getBuffer(LAYER);
        for (int i = 0; i < PopcornMachineBlockEntity.KERNELS_PER_BATCH; i++) {
            // 步长与 16 互质，避免按行整齐地爆开。最后四粒落在第一层的间隙上方。
            int seed = (i * 7 + 5) % 16;
            float x = 4.55F + 2.30F * (seed % 4);
            float z = 4.55F + 2.30F * (seed / 4);
            float age = ticks - PopcornMachineBlockEntity.popTick(i);
            float flight = Mth.clamp(age / (13 + i % 4), 0, 1);
            float arc = 4 * flight * (1 - flight);
            float popped = Mth.clamp(age / 2, 0, 1);
            float endX = i < 12 ? 4.65F + 2.24F * (seed % 4) : 6.65F + 2.70F * (i % 2);
            float endZ = i < 12 ? 5.55F + 2.45F * (i / 4) : 6.75F + 2.50F * ((i - 12) / 2);
            float y = Mth.lerp(flight, 4.53F, i < 12 ? 5.07F : 6.85F) + arc * (3.05F + i % 5 * 0.37F);
            if (age < 0) {
                y += Mth.abs(Mth.sin(ticks * 0.91F + seed)) * 0.24F;
            }
            pose.pushPose();
            pose.translate(Mth.lerp(flight, x, endX) / 16, y / 16, Mth.lerp(flight, z, endZ) / 16);
            pose.mulPose(Axis.YP.rotationDegrees(seed * 49 + 120 * flight));
            pose.mulPose(Axis.XP.rotationDegrees((360 + (seed % 4) * 90) * flight + (seed % 5 - 2) * 6));
            float scale = age < 0 ? 0.33F : 0.18F + 0.134F * popped;
            pose.scale(scale, scale, scale);
            if (age < 0) {
                GRAIN.compile(pose.last(), out, light, overlay, 0xFFFFFFFF);
            } else {
                for (int part = 0; part < PUFF.length; part++) {
                    int tint = part == 0 || part == 3 || part == 1 + seed % 5 ? GLAZE[flavor] : 0xFFFFFFFF;
                    PUFF[part].compile(pose.last(), out, light, overlay, tint);
                }
            }
            pose.popPose();
        }
    }
}
