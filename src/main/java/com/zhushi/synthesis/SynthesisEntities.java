package com.zhushi.synthesis;

import com.zhushi.synthesis.content.viscose.ArtificialSlimeBallEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 实体类型注册中心。
 * <p>
 * 目前仅注册投掷物类实体（非生物，无需属性注册）。
 */
public class SynthesisEntities {

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, SynthesisMod.MOD_ID);

    /** 人造粘液球投掷物 */
    public static final DeferredHolder<EntityType<?>, EntityType<ArtificialSlimeBallEntity>> ARTIFICIAL_SLIME_BALL =
            ENTITY_TYPES.register("artificial_slime_ball",
                    () -> EntityType.Builder.<ArtificialSlimeBallEntity>of(ArtificialSlimeBallEntity::new, MobCategory.MISC)
                            .sized(0.31f, 0.31f)
                            .clientTrackingRange(4)
                            .updateInterval(10)
                            .build("artificial_slime_ball"));

    private SynthesisEntities() {}
}
