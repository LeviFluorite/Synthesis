package com.zhushi.synthesis.mixin.iris;

import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlockItem;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampLight;
import net.irisshaders.iris.api.v0.item.IrisItemLightProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;

/**
 * 让手持煤油灯喂给 Iris 的「手持光源」uniform（{@code heldBlockLightValue} / {@code heldBlockLightColor}）。
 *
 * <h2>为什么需要</h2>
 * <p>Iris 在 {@code IdMapUniforms.HeldItemSupplier} 里把手里物品强转成
 * {@code IrisItemLightProvider} 读光照值；它自己的默认实现是
 * 「BlockItem → 方块默认状态的光照等级」。我们的煤油灯是<b>运行时</b>用方块实体在附近摆
 * {@code minecraft:light} 来发光、灯方块本身的光照等级是动态的，默认状态读不到真实档位，
 * 所以光影下手持灯不会亮。这里显式实现接口，按灯内煤油档位返回 6/9/12/15（与方块形态、
 * 客户端 light 方块同一套口径，见 {@link KeroseneLampLight}）。</p>
 *
 * <p>只在装了 Iris 时由 {@link SynthesisIrisMixinPlugin} 应用；没装 Iris 时这个类不会被加载，
 * 也就不存在硬依赖。</p>
 */
@Mixin(KeroseneLampBlockItem.class)
public abstract class KeroseneLampItemIrisMixin implements IrisItemLightProvider {

    /** 暖黄色火光（煤油灯焰色；shader 会用它给手持光染色）。 */
    private static final Vector3f LAMP_LIGHT_COLOR = new Vector3f(1.0F, 0.82F, 0.52F);

    @Override
    public int getLightEmission(@Nullable Player player, ItemStack stack) {
        if (!KeroseneLampBlockItem.isLit(stack)) {
            return 0;
        }
        if (player == null || player.level() == null) {
            return 0;
        }
        FluidStack fluid = KeroseneLampBlockItem.getLampFluid(stack, player.level().registryAccess());
        return KeroseneLampLight.levelFor(fluid, true);
    }

    @Override
    public Vector3f getLightColor(@Nullable Player player, ItemStack stack) {
        return LAMP_LIGHT_COLOR;
    }
}
