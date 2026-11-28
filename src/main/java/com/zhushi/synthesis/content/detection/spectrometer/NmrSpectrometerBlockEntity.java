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
 * 核磁共振氢谱仪方块实体 —— 单方块动能检测机。
 *
 * <p>与质谱仪同流程，但额外要求<b>正下方有热源</b>（{@code BoilerHeater.findHeat > 0}，
 * 模拟超导磁体需要冷却）；基础处理时间更长（300 tick）。处理后消耗 1 瓶样品并回收空瓶，
 * 产出带 {@code substanceId} 的 {@code synthesis:nmr_note}。
 */
public class NmrSpectrometerBlockEntity extends AbstractSpectrometerBlockEntity {

    /** 基础分析时间（tick，256 RPM 时按档位缩短）。 */
    public static final int BASE_PROCESSING_TIME = 300;

    /** 应力影响（比质谱仪略高）。 */
    private static final float STRESS_APPLIED = 4f;

    public NmrSpectrometerBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.NMR_SPECTROMETER.get(), pos, state);
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                SynthesisBlockEntities.NMR_SPECTROMETER.get(),
                (NmrSpectrometerBlockEntity be, @Nullable Direction side) -> be.itemInventory
        );
    }

    @Override
    protected int baseProcessingTime() {
        return BASE_PROCESSING_TIME;
    }

    @Override
    protected boolean requiresHeat() {
        return true;
    }

    @Override
    protected Item resultItem() {
        return SynthesisItems.NMR_NOTE.get();
    }

    @Override
    public float calculateStressApplied() {
        return STRESS_APPLIED;
    }
}
