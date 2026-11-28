package com.zhushi.synthesis.content.detection.spectrometer;

import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 质谱仪方块实体 —— 单方块动能检测机。
 *
 * <p>放入样品瓶（{@code synthesis:sample_vial}）→ 转速 &gt; 0 时检测 200 tick / 转速档位
 * → 消耗 1 瓶样品并回收空瓶，产出带 {@code substanceId} 的 {@code synthesis:mass_spec_note}。
 * 样品流体在物质表里查不到时不出货、不消耗，护目镜提示「未知样品」。
 */
public class MassSpectrometerBlockEntity extends AbstractSpectrometerBlockEntity {

    /** 基础分析时间（tick，256 RPM 时按档位缩短）。 */
    public static final int BASE_PROCESSING_TIME = 200;

    /** 应力影响（小机器，取低值）。 */
    private static final float STRESS_APPLIED = 2f;

    public MassSpectrometerBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.MASS_SPECTROMETER.get(), pos, state);
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                SynthesisBlockEntities.MASS_SPECTROMETER.get(),
                (MassSpectrometerBlockEntity be, @Nullable Direction side) -> be.itemInventory
        );
    }

    @Override
    protected int baseProcessingTime() {
        return BASE_PROCESSING_TIME;
    }

    @Override
    protected boolean requiresHeat() {
        return false;
    }

    @Override
    protected Item resultItem() {
        return SynthesisItems.MASS_SPEC_NOTE.get();
    }

    @Override
    public float calculateStressApplied() {
        return STRESS_APPLIED;
    }
}
