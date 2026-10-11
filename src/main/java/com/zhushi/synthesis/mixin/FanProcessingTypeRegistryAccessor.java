package com.zhushi.synthesis.mixin;

import com.simibubi.create.content.kinetics.fan.processing.FanProcessingType;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessingTypeRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/**
 * 暴露 {@code FanProcessingTypeRegistry.SORTED_TYPES}（可变底层列表）。
 *
 * <p>背景：Create 的 FAN_PROCESSING_TYPE 注册表在 mod 构造阶段就已冻结
 * （Forgified Fabric API 的注册表同步会提前冻结），addon 无法在正常时机注册
 * 自定义风扇处理类型。{@code getAt()} 实际遍历的是 {@code SORTED_TYPES}
 * （VIEW 只是它的只读包装），所以往这个底层列表插入即可生效。</p>
 */
@Mixin(value = FanProcessingTypeRegistry.class, remap = false)
public interface FanProcessingTypeRegistryAccessor {

    @Accessor(value = "SORTED_TYPES", remap = false)
    static List<FanProcessingType> getSortedTypes() {
        throw new AssertionError("未注入：FanProcessingTypeRegistryAccessor");
    }
}
