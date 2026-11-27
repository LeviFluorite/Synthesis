package com.zhushi.synthesis.content.reactor;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

/**
 * 反应器 — 一个 Create 动能方块，同时是 <b>Create 式同质多方块</b>的构成方块。
 *
 * <p>外观：安山机壳。
 * <p><b>v3 起去轴</b>：不再直接接受传动杆（{@link #hasShaftTowards} 恒 {@code false}），
 * 转速改由外挂的「加压阀」方块接入（见实施计划 A2）；{@link #getRotationAxis} 仍返回 Y
 * 只是为兼容 Create 的动能渲染/传播代码，不表示存在可插轴的面。
 * <p>搭法（v3）：用普通 Create 流体储罐搭成方柱，手持反应器控制器右键转换。
 *
 * <p>多方块（m1 节点接入）：同一 {@code synthesis:reactor} 方块堆成正方截面方柱
 * （宽 1..3 × 高 1..4），控制器由 {@code ConnectivityHandler} 自动推导（最小 X/Z 列的最底层），
 * 没有独立的控制器方块。1×1×1 = 旧版单方块反应器，旧存档天然兼容。
 * 放置 / 邻块变化只给 BE 打「结构脏」标记（{@code ReactorBlockEntity#updateConnectivity}），
 * 破坏时立刻 {@code ConnectivityHandler.splitMulti}。
 *
 * 方块状态属性：
 * - {@code FACING}（继承自 DirectionalKineticBlock）：朝向，默认 UP（转换/放置都取 UP）
 * - {@code RUNNING}：运行状态（由 BE 根据速度自动切换）
 */
public class ReactorBlock extends DirectionalKineticBlock implements IBE<ReactorBlockEntity> {

    public static final MapCodec<ReactorBlock> CODEC = simpleCodec(ReactorBlock::new);
    public static final BooleanProperty RUNNING = BooleanProperty.create("running");

    // 完整方块碰撞箱
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 16, 16);

    public ReactorBlock(Properties properties) {
        super(properties);
        // 默认状态显式取 FACING=UP：
        // 1) 传动杆时代「接口恒朝上」，放置时 getStateForPlacement 也返回 UP；
        // 2) 反应器 v3 由控制器物品把普通储罐整体 setBlock(defaultBlockState()) 转换而来
        //    （AbstractTankControllerItem 走的是 defaultBlockState，不经过 getStateForPlacement），
        //    DirectionProperty 的第一个合法值默认是 DOWN，会把机壳模型上下颠倒 ——
        //    这里把默认 FACING 钉成 UP，转换出来的结构与放置出来的完全一致。
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.UP)
                .setValue(RUNNING, false));
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    // ========== 方块状态 ==========

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(RUNNING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // 放置与转换（defaultBlockState）一致：恒为 FACING=UP，机壳凹槽朝上
        return defaultBlockState().setValue(FACING, Direction.UP);
    }

    // ========== 传动杆接口（v3 起：去轴） ==========
    //
    // 反应器 v3（企划 §3 / 实施计划 A1）不再直接接受传动轴：轴上不了反应器，
    // 转速改由外挂在结构外壁的「加压阀」接入（A2 节点），反应器自身不带轴面。

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        // 去轴：任何一面都不接传动杆
        return false;
    }

    @Override
    public @NotNull Direction.Axis getRotationAxis(BlockState state) {
        // 保留 Y 轴而不是返回 null：Create 6.0.10 的 KineticBlockEntityRenderer.
        // standardKineticRotationTransform 会拿这个轴去 Direction.get(axisDirection, axis)
        // （javap 取证），轴为 null 会在客户端渲染反应器时抛异常。
        // 「不再对外提供轴面」由 hasShaftTowards 恒 false 保证 —— 它才是决定轴能否插进来的方法。
        return Direction.Axis.Y;
    }

    // ========== 扳手 ==========

    @Override
    public BlockState getRotatedBlockState(BlockState state, Direction targetedFace) {
        // v3 起没有传动接口，FACING 只影响机壳模型朝向；扳手保持不改变方块状态
        // （IRotate 默认实现会旋转 FACING，转完模型就侧倒，与「凹槽朝上」的机关外观不符）
        return state;
    }

    // ========== 碰撞箱 ==========

    @Override
    public @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    // ========== 渲染 ==========

    @Override
    public @NotNull RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ========== 交互：空桶手动排出输入罐 ==========

    @Override
    protected @NotNull ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                       net.minecraft.world.entity.player.Player player,
                                                       net.minecraft.world.InteractionHand hand,
                                                       net.minecraft.world.phys.BlockHitResult hit) {
        ReactorBlockEntity be = getBlockEntity(level, pos);
        if (be == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

        // 1) 流体容器交互：手持装液桶 → 倒入输入罐；手持空桶 → 从罐中取出
        // 只在服务端执行（与 ElectrolysisCellBlock 同款修复）：FluidUtil.interactWithFluidHandler
        // 内部没有任何 isClientSide 检查、doFill/doDrain 恒为 true，客户端也会真跑一遍并
        // player.setItemInHand(...)，会对客户端 BE 做一次"预演"改动（桶先变、罐数据被本地写脏）。
        if (!level.isClientSide) {
            if (net.neoforged.neoforge.fluids.FluidUtil.interactWithFluidHandler(player, hand, be.getFluidHandler())) {
                return ItemInteractionResult.sidedSuccess(false);
            }
        }

        // 2) 手持物品 → 放入输入槽（0）或催化剂槽（1）
        if (!stack.isEmpty()) {
            if (level.isClientSide) return ItemInteractionResult.SUCCESS;
            ItemStackHandler inv = be.getItemInventory();
            for (int slot : new int[]{ReactorBlockEntity.ITEM_INPUT_SLOT, ReactorBlockEntity.CATALYST_SLOT}) {
                if (!inv.isItemValid(slot, stack)) continue;
                ItemStack remainder = inv.insertItem(slot, stack.copy(), false);
                int moved = stack.getCount() - remainder.getCount();
                if (moved <= 0) continue;
                if (!player.isCreative()) stack.shrink(moved);
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.2f);
                return ItemInteractionResult.SUCCESS;
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // 3) 空手 → 取出产物槽物品
        ItemStack out = be.getItemInventory().getStackInSlot(ReactorBlockEntity.ITEM_OUTPUT_SLOT);
        if (out.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        ItemStack taken = be.getItemInventory().extractItem(ReactorBlockEntity.ITEM_OUTPUT_SLOT, out.getCount(), false);
        player.getInventory().placeItemBackInInventory(taken);
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.0f);
        return ItemInteractionResult.SUCCESS;
    }

    // ========== 多方块容器：成形 / 拆分（照抄 Create 储罐的生命周期） ==========
    //
    // 放置 / 邻块变化：只调用 be.updateConnectivity() 打「结构脏」标记，真正的成形
    // （ConnectivityHandler.formMulti）由 BE 在下一 tick 统一执行（企划 v2 §6）。
    // 破坏：立刻 ConnectivityHandler.splitMulti(be)，把结构拆回单块并让剩余部件重新成形。

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        // 先走 KineticBlock 的放置流程（动能网络相关）
        super.onPlace(state, level, pos, oldState, isMoving);
        // 同种方块之间的状态替换（例如被自己替换）不需要重新连接
        if (oldState.getBlock() == state.getBlock()) return;
        // 活塞推动等「移动」不算真正放置（与储罐一致）
        if (isMoving) return;
        withBlockEntityDo(level, pos, ReactorBlockEntity::updateConnectivity);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        boolean broken = state.hasBlockEntity()
                && (state.getBlock() != newState.getBlock() || !newState.hasBlockEntity());
        if (broken) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof ReactorBlockEntity reactor) {
                // 1) 先走 KineticBlock / IBE 的标准移除流程：解绑动能网络并移除 BE
                //    （BE 的 level 引用不会被清空，随后仍可参与 splitMulti 的查找）
                super.onRemove(state, level, pos, newState, isMoving);
                // 2) 再拆多方块：ConnectivityHandler 会逐个拆回 1×1×1 并让剩余部件重新成形
                ConnectivityHandler.splitMulti(reactor);
                return;
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (level.isClientSide) return;
        // 结构是否有效只取决于相邻的同型反应器方块；管道/红石等变化不影响连通性。
        if (!(neighborBlock instanceof ReactorBlock)) return;
        withBlockEntityDo(level, pos, ReactorBlockEntity::updateConnectivity);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        // 主生长轴为 Y：下方方块不再是自己时结构边界失效（储罐用的是同样的 DOWN 判断）
        if (direction == Direction.DOWN && neighborState.getBlock() != this) {
            withBlockEntityDo(level, pos, ReactorBlockEntity::updateConnectivity);
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    // ========== IBE ==========

    @Override
    public Class<ReactorBlockEntity> getBlockEntityClass() {
        return ReactorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ReactorBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.REACTOR.get();
    }
}
