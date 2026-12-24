package net.fabricmc.resourcetracker.crafting;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;

public final class RecipeEfficiencyRegression {
    private static final String P = "data/minecraft/recipe/";
    private static final String PRODUCT = "minecraft:test_stairs";
    private static final String STONE = "minecraft:stone";
    private static final String SANDSTONE = "minecraft:sandstone";

    public static void main(String[] args) {
        checkBatchCosts();
        checkStockAndChoices();
        ClassLoader loader = RecipeEfficiencyRegression.class.getClassLoader();
        if (loader.getResource(P + "oak_planks.json") != null
                || loader.getResource("data/minecraft/recipes/oak_planks.json") != null) {
            RecipeIndex vanilla = RecipeIndex.loadVanilla();
            require(vanilla.available(), "vanilla recipe resources load");
            checkLeaves(plan(vanilla, "minecraft:stone_stairs", 5, Map.of(STONE, 2L, "minecraft:cobblestone", 2L),
                    Map.of(), Set.of()), "minecraft:cobblestone", 3, 2);
            checkLeaves(plan(vanilla, "minecraft:smooth_stone_slab", 5, Map.of(), Map.of(), Set.of()),
                    "minecraft:cobblestone", 3, 0);
            checkLeaves(plan(vanilla, "minecraft:cooked_beef", 5, Map.of("minecraft:cooked_beef", 1L, "minecraft:beef", 2L),
                    Map.of(), Set.of()), "minecraft:beef", 4, 2);
        }
        System.out.println("Recipe efficiency regression checks passed");
    }

    private static void checkBatchCosts() {
        var cutter = recipe("cutter", "stonecutting", 1, ingredient("cutter#0", STONE, 1));
        var table = recipe("table", "crafting_shapeless", 4,
                ingredient("table#0", STONE, 1), ingredient("table#1", STONE, 1));
        require(choose(List.of(cutter, table), 1, recipe -> 0) == cutter, "a full craft wastes inputs for a single item");
        require(choose(List.of(table, cutter), 2, recipe -> 1) == cutter, "equal input use favors the stonecutter");
        require(choose(List.of(cutter, table), 3, recipe -> 1) == table, "the cheaper full table batch wins when supplied");
        require(choose(List.of(cutter, table), 5, recipe -> 0) == table, "two table batches require four inputs");

        var largeOutput = recipe("large_cutter", "stonecutting", 2, ingredient("large_cutter#0", STONE, 1));
        var exact = recipe("exact_table", "crafting_shaped", 1, ingredient("exact_table#0", STONE, 1));
        require(choose(List.of(largeOutput, exact), Long.MAX_VALUE, recipe -> 0) == exact,
                "a representable alternative wins when rounded production overflows");
        require(choose(List.of(cutter, table), Long.MAX_VALUE, recipe -> 0) == cutter,
                "a representable alternative wins when a table batch overproduces");
        var largeInput = recipe("large_table", "crafting_shaped", 1, ingredient("large_table#0", STONE, Long.MAX_VALUE));
        require(choose(List.of(largeInput, cutter), 2, recipe -> 0) == cutter,
                "overflowing input quantities cannot outrank a usable recipe");

        var flexible = recipe("flexible", "stonecutting", 1,
                new RecipeIndex.Ingredient("flexible#0", List.of(STONE, SANDSTONE), 1));
        require(RecipeEfficiency.choose(List.of(flexible, table), 3,
                        ingredient -> ingredient.key().equals("flexible#0") ? List.of(STONE) : ingredient.options(),
                        recipe -> 0) == table,
                "batch cost uses the ingredient options allowed by the preference");
        require(RecipeEfficiency.choose(List.of(flexible, table), 3,
                        ingredient -> ingredient.key().equals("flexible#0") ? List.of(SANDSTONE) : ingredient.options(),
                        recipe -> recipe == flexible ? 1 : 0) == flexible,
                "different effective inputs keep the supplied route eligible");
    }

    private static void checkStockAndChoices() {
        String cutter = "minecraft:test_stairs_stonecutting";
        RecipeIndex index = RecipeIndex.fromJson(Map.of(
                P + "test_stairs.json", """
                        {"type":"crafting_shapeless","ingredients":["stone","stone"],
                         "result":{"id":"test_stairs","count":4}}
                        """,
                P + "test_stairs_stonecutting.json", """
                        {"type":"stonecutting","ingredient":"stone","result":{"id":"test_stairs"}}
                        """,
                P + "test_stairs_z_sandstone.json", """
                        {"type":"stonecutting","ingredient":"sandstone","result":{"id":"test_stairs"}}
                        """,
                P + "stone.json", """
                        {"type":"smelting","ingredient":"cobblestone","result":{"id":"stone"}}
                        """));
        require(index.diagnostics().isEmpty(), "synthetic index parses");
        checkLeaves(plan(index, PRODUCT, 3, Map.of(), Map.of(), Set.of()), "minecraft:cobblestone", 2, 0);
        checkLeaves(plan(index, PRODUCT, 3, Map.of(SANDSTONE, 3L), Map.of(), Set.of()), SANDSTONE, 3, 3);
        checkLeaves(plan(index, PRODUCT, 3, Map.of(), Map.of(PRODUCT, cutter), Set.of()), "minecraft:cobblestone", 3, 0);
        checkLeaves(plan(index, PRODUCT, 3, Map.of(), Map.of(), Set.of(STONE)), STONE, 2, 0);
    }

    private static RecipeIndex.Recipe recipe(String id, String kind, long output, RecipeIndex.Ingredient... inputs) {
        return new RecipeIndex.Recipe("minecraft:" + id, PRODUCT, output, kind, List.of(inputs));
    }

    private static RecipeIndex.Ingredient ingredient(String key, String item, long count) {
        return new RecipeIndex.Ingredient(key, List.of(item), count);
    }

    private static RecipeIndex.Recipe choose(List<RecipeIndex.Recipe> choices, long demand,
                                             ToDoubleFunction<RecipeIndex.Recipe> stockCoverage) {
        return RecipeEfficiency.choose(choices, demand, RecipeIndex.Ingredient::options, stockCoverage);
    }

    private static CraftingPlan.Result plan(RecipeIndex index, String item, long count, Map<String, Long> stock,
                                            Map<String, String> choices, Set<String> stops) {
        return CraftingPlan.calculate(index, Map.of(item, count), Set.of(), stock, choices, Map.of(), stops, true);
    }

    private static void checkLeaves(CraftingPlan.Result result, String item, long required, long available) {
        require(result.valid() && result.leaves().equals(Map.of(item, new CraftingPlan.Leaf(item, required, available))),
                "expected " + item + "=" + required + "/" + available + ", got " + result);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
