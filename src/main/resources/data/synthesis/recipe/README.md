# 配方目录说明

本目录仅存放 **Create 原生配方 JSON**（mixing / compacting / filling / emptying / crushing / crafting / smelting 等）。

**蒸馏（分馏塔）与液化配方为 Java 代码硬编码**，位于：
- `com.zhushi.synthesis.recipe.DistillationRecipe`（分馏塔配方）
- `com.zhushi.synthesis.recipe.LiquefactionRecipe`（液化器配方）
- `com.zhushi.synthesis.recipe.ReactorRecipe`（反应器配方）

新增上述三类配方时请直接修改对应 Java 类，勿在本目录添加 JSON。
