package com.zhushi.synthesis.recipe;

import com.zhushi.synthesis.SynthesisMod;
import mezz.jei.api.recipe.RecipeType;

/**
 * 合成模组的 JEI 配方类型（仅作 JEI 类别 UID，与 MC 配方注册无关）。
 * MC 侧的 RecipeType/RecipeSerializer 注册见 {@link SynthesisRecipes}。
 */
public class SynthesisRecipeTypes {

    public static final RecipeType<DistillationRecipe> DISTILLATION =
            RecipeType.create(SynthesisMod.MOD_ID, "distillation", DistillationRecipe.class);

    public static final RecipeType<LiquefactionRecipe> LIQUEFACTION =
            RecipeType.create(SynthesisMod.MOD_ID, "liquefaction", LiquefactionRecipe.class);

    public static final RecipeType<LiquefactionFractionRecipe> LIQUEFACTION_FRACTION =
            RecipeType.create(SynthesisMod.MOD_ID, "liquefaction_fraction", LiquefactionFractionRecipe.class);

    public static final RecipeType<ReactorRecipe> REACTOR =
            RecipeType.create(SynthesisMod.MOD_ID, "reactor", ReactorRecipe.class);

    public static final RecipeType<ElectrolysisRecipe> ELECTROLYSIS =
            RecipeType.create(SynthesisMod.MOD_ID, "electrolysis", ElectrolysisRecipe.class);

    public static final RecipeType<BleachingRecipe> BLEACHING =
            RecipeType.create(SynthesisMod.MOD_ID, "bleaching", BleachingRecipe.class);

    private SynthesisRecipeTypes() {}
}
