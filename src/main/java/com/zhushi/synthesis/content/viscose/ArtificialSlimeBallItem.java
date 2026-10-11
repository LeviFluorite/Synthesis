package com.zhushi.synthesis.content.viscose;

import com.zhushi.synthesis.SynthesisEntities;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

/**
 * 人造粘液球 — 可投掷（命中生物：缓慢 II 5 秒），并加入 {@code c:slimeballs} 标签
 * 作为原版粘液球的化工替代品。
 *
 * <p>投掷音效（策划指定）：粘液音效 + 喷溅型药水投掷音效。
 */
public class ArtificialSlimeBallItem extends Item {

    private static final float THROW_VELOCITY = 1.5f;

    public ArtificialSlimeBallItem(Properties properties) {
        super(properties);
    }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // 投掷音效：粘液 + 喷溅型药水
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SLIME_ATTACK, SoundSource.NEUTRAL, 0.6f, 1.0f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SPLASH_POTION_THROW, SoundSource.NEUTRAL, 0.5f, 1.2f);

        if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            ArtificialSlimeBallEntity ball = new ArtificialSlimeBallEntity(level, player);
            ball.setItem(stack.copy());
            ball.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0f, THROW_VELOCITY, 1.0f);
            serverLevel.addFreshEntity(ball);
        }

        player.awardStat(Stats.ITEM_USED.get(this));
        stack.consume(1, player);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
