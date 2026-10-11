package com.zhushi.synthesis.content.oil_sand;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * 油砂矿 — 自然生成于地下的原油来源。
 * 挖掘后获得自身，可用于注水置换控制器产出原油。
 */
public class OilSandBlock extends Block {

    public OilSandBlock() {
        super(BlockBehaviour.Properties.of()
                .mapColor(MapColor.SAND)
                .strength(3.0f, 3.0f)
                .requiresCorrectToolForDrops()
                .sound(SoundType.SAND));
    }
}
