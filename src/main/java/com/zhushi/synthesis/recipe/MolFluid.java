package com.zhushi.synthesis.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.material.Fluid;

/**
 * 配方流体条目 —— <b>按物质的量（mol）声明</b>、不绑定物态。
 *
 * <p>JSON：{@code { "fluid": "synthesis:nitrogen", "mol": 0.1 }}。</p>
 *
 * <p>{@code fluid} 指向<b>规范物质</b>（气体写气体 id、液体写液体 id）；机器匹配时通过
 * {@link com.zhushi.synthesis.util.FluidEquivalence} 接受该物质的任一物态变体（气体 / 液化气），
 * 再按罐里<b>实际物态</b>用 {@link com.zhushi.synthesis.util.ChemUnits#mBForMol} 折算 mB。
 * 因此同一条配方，喂气体需要几千 mB、喂液化气只需要几 mB，但消耗的<b>物质的量相同</b>。</p>
 *
 * <p>{@code mol} 允许小数（0.1 精度起步，{@code 0.1 / 0.2 / 0.5 / 1.5 ...}）；下界 1e-4 只为
 * 拦住 0 / 负数，实际配方别写这么小（{@link com.zhushi.synthesis.util.ChemUnits#mBForMol}
 * 对任何正 mol 至少折算 1 mB）。</p>
 */
public record MolFluid(Fluid fluid, double mol) {

    /** mol 的合法区间：必须为正，且不至于大得离谱（防呆，不是玩法限制）。 */
    private static final Codec<Double> MOL_CODEC = Codec.doubleRange(1.0E-4, 1.0E9);

    /** JSON 编解码：{@code {"fluid": "...", "mol": 0.1}} */
    public static final Codec<MolFluid> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BuiltInRegistries.FLUID.holderByNameCodec().fieldOf("fluid")
                    .forGetter(mf -> mf.fluid().builtInRegistryHolder()),
            MOL_CODEC.fieldOf("mol").forGetter(MolFluid::mol)
    ).apply(instance, (holder, mol) -> new MolFluid(holder.value(), mol)));

    /** 网络编解码（配方同步） */
    public static final StreamCodec<RegistryFriendlyByteBuf, MolFluid> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.registry(Registries.FLUID), MolFluid::fluid,
            ByteBufCodecs.DOUBLE, MolFluid::mol,
            MolFluid::new);
}
