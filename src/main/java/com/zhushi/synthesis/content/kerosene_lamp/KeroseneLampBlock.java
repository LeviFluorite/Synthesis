package com.zhushi.synthesis.content.kerosene_lamp;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisFluids;
import com.zhushi.synthesis.SynthesisItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

public class KeroseneLampBlock extends DirectionalBlock implements IBE<KeroseneLampBlockEntity>, IWrenchable {

    public static final MapCodec<KeroseneLampBlock> CODEC = simpleCodec(KeroseneLampBlock::new);
    public static final BooleanProperty LIT = BooleanProperty.create("lit");

    // VoxelShape: 桌上煤油灯轮廓（朝上放置）
    private static final VoxelShape SHAPE_UP = Shapes.or(
            box(4,  0,  4,  12, 1,  12),   // 底座
            box(6,  1,  6,  10, 3,  10),   // 柱身
            box(3,  3,  3,  13, 11, 13),   // 灯体（玻璃）
            box(5,  11, 5,  11, 12, 11),   // 颈
            box(4,  12, 4,  12, 13, 12),   // 帽
            box(6,  13, 6,  10, 16, 10)    // 烟囱
    );

    // 各放置方向的碰撞箱（与 blockstate 的 x/y 旋转一致）
    private static final EnumMap<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction dir : Direction.values()) {
            SHAPES.put(dir, rotateShape(SHAPE_UP, dir));
        }
    }

    public KeroseneLampBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.UP)
                .setValue(LIT, false));
    }

    @Override
    protected @NotNull MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    // ========== 放置 ==========

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // 灯朝向 = 玩家点击的面（点击顶面→朝上放桌上；点击底面→倒挂；点击侧面→壁挂）
        return defaultBlockState()
                .setValue(FACING, context.getClickedFace())
                .setValue(LIT, false);
    }

    // ========== VoxelShape ==========

    @Override
    public @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }

    /**
     * 把"朝上"的碰撞箱旋转到指定朝向。
     */
    private static VoxelShape rotateShape(VoxelShape shape, Direction facing) {
        List<AABB> boxes = shape.toAabbs();
        List<VoxelShape> rotated = new ArrayList<>();
        for (AABB box : boxes) {
            double[] min = rotatePoint(box.minX, box.minY, box.minZ, facing);
            double[] max = rotatePoint(box.maxX, box.maxY, box.maxZ, facing);
            rotated.add(Shapes.create(
                    Math.min(min[0], max[0]), Math.min(min[1], max[1]), Math.min(min[2], max[2]),
                    Math.max(min[0], max[0]), Math.max(min[1], max[1]), Math.max(min[2], max[2])));
        }
        VoxelShape result = Shapes.empty();
        for (VoxelShape s : rotated) {
            result = Shapes.or(result, s);
        }
        return result;
    }

    /**
     * 单位坐标变换：从 UP 朝向旋转到 facing（模型空间 0..1），
     * 与 blockstate 的 x/y 模型旋转规则一一对应。
     */
    private static double[] rotatePoint(double x, double y, double z, Direction facing) {
        return switch (facing) {
            case DOWN -> new double[]{x, 1 - y, 1 - z};           // x=180
            case NORTH -> new double[]{x, z, 1 - y};              // x=90
            case SOUTH -> new double[]{1 - x, z, y};              // x=90, y=180
            case EAST -> new double[]{y, z, x};                   // x=90, y=90
            case WEST -> new double[]{1 - y, z, 1 - x};           // x=90, y=270
            default -> new double[]{x, y, z};                     // UP
        };
    }

    // ========== 交互 ==========

    @Override
    protected @NotNull ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        // — 1. 煤油桶 → 加燃料（不自动点亮） —
        if (!stack.isEmpty() && stack.getItem() == SynthesisItems.KEROSENE_BUCKET.get()) {
            if (!level.isClientSide) {
                KeroseneLampBlockEntity be = getBlockEntity(level, pos);
                if (be != null) {
                    FluidStack kerosene = new FluidStack(SynthesisFluids.KEROSENE.get(), 1000);
                    int filled = be.tankInventory.fill(kerosene, IFluidHandler.FluidAction.EXECUTE);
                    if (filled > 0) {
                        // 消耗煤油桶，返还空桶
                        if (!player.isCreative()) {
                            stack.shrink(1);
                            player.getInventory().placeItemBackInInventory(new ItemStack(Items.BUCKET));
                        }
                        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0f, 1.0f);
                    }
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // — 2. 打火石 → 点亮（需灯内有燃料且未点亮） —
        if (!stack.isEmpty() && stack.getItem() == Items.FLINT_AND_STEEL) {
            KeroseneLampBlockEntity be = getBlockEntity(level, pos);
            if (be != null && !be.tankInventory.isEmpty() && !state.getValue(LIT)) {
                if (!level.isClientSide) {
                    level.setBlock(pos, state.setValue(LIT, true), 3);
                    if (!player.isCreative()) {
                        stack.hurtAndBreak(1, player, player.getSlotForHand(hand));
                    }
                    level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0f, 1.0f);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            // 没有燃料或已点亮 → 让打火石正常点火
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    // ========== 掉落保留流体 ==========
    // 由战利品表通过 copy_block_entity_data 处理（覆盖所有破坏场景，含爆炸/活塞）
    // BE.write() 已保存 IsLit + TankContent，战利品表自动复制到掉落物

    // ========== 扳手交互 ==========

    /**
     * 非潜行+扳手右键：切换点亮/熄灭状态（如果有燃料的话）。
     * 如果灯未点亮且有燃料，则点亮；如果已点亮，则熄灭（不耗燃料）。
     */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();

        KeroseneLampBlockEntity be = getBlockEntity(level, pos);
        if (be == null) return InteractionResult.PASS;

        if (state.getValue(LIT)) {
            // 已点亮 → 熄灭
            level.setBlock(pos, state.setValue(LIT, false), 3);
            level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3f, 0.5f);
        } else if (!be.tankInventory.isEmpty()) {
            // 未点亮且有燃料 → 点亮
            level.setBlock(pos, state.setValue(LIT, true), 3);
            level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3f, 0.6f);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * 潜行+扳手右键：拆除煤油灯，保留内部流体。
     */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();

        if (!level.isClientSide) {
            BlockEntity be = level.getBlockEntity(pos);
            ItemStack stack = new ItemStack(this);
            boolean hasData = false;

            if (be instanceof KeroseneLampBlockEntity lampBE) {
                CompoundTag tag = new CompoundTag();
                // 保存流体（使用 CUSTOM_DATA 避免 DataFixer 误识别崩溃）
                if (!lampBE.tankInventory.isEmpty()) {
                    tag.put("TankContent", lampBE.tankInventory.writeToNBT(level.registryAccess(), new CompoundTag()));
                }
                // 保存点亮状态
                if (state.getValue(LIT)) {
                    tag.putBoolean("IsLit", true);
                }
                if (!tag.isEmpty()) {
                    stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
                    hasData = true;
                }
            }

            // 移除方块
            level.removeBlock(pos, false);

            // 掉落物品（非创造模式）
            if (player == null || !player.isCreative()) {
                popResource(level, pos, stack);
            }

            // 扳手拆除音效
            AllSoundEvents.WRENCH_REMOVE.playAt(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1.0f, 1.0f, false);
        }

        return InteractionResult.SUCCESS;
    }

    // ========== 粒子效果 ==========

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT)) {
            // 烟囱口位置：沿放置方向从方块中心偏移约 0.375 格
            Direction facing = state.getValue(FACING);
            double x = pos.getX() + 0.5 + facing.getStepX() * 0.375;
            double y = pos.getY() + 0.5 + facing.getStepY() * 0.375;
            double z = pos.getZ() + 0.5 + facing.getStepZ() * 0.375;

            // 小火苗
            if (random.nextFloat() < 0.5f) {
                level.addParticle(ParticleTypes.SMALL_FLAME,
                        x + (random.nextDouble() - 0.5) * 0.1,
                        y + random.nextDouble() * 0.1,
                        z + (random.nextDouble() - 0.5) * 0.1,
                        0, 0.02, 0);
            }
            // 烟雾
            if (random.nextFloat() < 0.15f) {
                level.addParticle(ParticleTypes.SMOKE,
                        x + (random.nextDouble() - 0.5) * 0.1,
                        y + random.nextDouble() * 0.1,
                        z + (random.nextDouble() - 0.5) * 0.1,
                        0, 0.05, 0);
            }
        }
    }

    // ========== IBE ==========

    @Override
    public Class<KeroseneLampBlockEntity> getBlockEntityClass() {
        return KeroseneLampBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends KeroseneLampBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.KEROSENE_LAMP.get();
    }
}
