package com.zhushi.synthesis.content.viscose;

import com.zhushi.synthesis.SynthesisEntities;
import com.zhushi.synthesis.SynthesisItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.NotNull;

/**
 * 人造粘液球投掷物 — 命中生物施加缓慢 II（5 秒）。
 *
 * <p>音效按策划要求：命中时播放"喷溅型药水破碎" + "粘液"音效；
 * 投掷时的音效由 {@link ArtificialSlimeBallItem#use} 播放。
 */
public class ArtificialSlimeBallEntity extends ThrowableItemProjectile {

    /** 缓慢 II 持续时长（tick） */
    private static final int SLOWDOWN_DURATION = 100;

    public ArtificialSlimeBallEntity(EntityType<? extends ArtificialSlimeBallEntity> type, Level level) {
        super(type, level);
    }

    public ArtificialSlimeBallEntity(Level level, LivingEntity shooter) {
        super(SynthesisEntities.ARTIFICIAL_SLIME_BALL.get(), shooter, level);
    }

    @Override
    protected @NotNull Item getDefaultItem() {
        return SynthesisItems.ARTIFICIAL_SLIME_BALL.get();
    }

    @Override
    protected void onHitEntity(@NotNull EntityHitResult result) {
        super.onHitEntity(result);
        Entity target = result.getEntity();
        if (target instanceof LivingEntity living) {
            MobEffectInstance effect = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOWDOWN_DURATION, 1);
            living.addEffect(effect, getOwner() instanceof LivingEntity owner ? owner : null);
        }
    }

    @Override
    protected void onHit(@NotNull HitResult result) {
        super.onHit(result);
        if (level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.ITEM_SLIME,
                    getX(), getY(), getZ(), 10, 0.2, 0.25, 0.2, 0.02);
            serverLevel.sendParticles(ParticleTypes.SPLASH,
                    getX(), getY(), getZ(), 6, 0.15, 0.15, 0.15, 0.0);
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.SPLASH_POTION_BREAK, SoundSource.NEUTRAL, 0.8f, 1.0f);
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.SLIME_SQUISH, SoundSource.NEUTRAL, 0.6f, 1.1f);
            discard();
        }
    }
}
