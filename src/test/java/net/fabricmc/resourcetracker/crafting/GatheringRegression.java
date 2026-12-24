package net.fabricmc.resourcetracker.crafting;

import net.fabricmc.resourcetracker.model.WoodType;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** The same live gathering entry point used by CraftingRuntime, with real vanilla data. */
final class GatheringRegression {
    private static final String HOPPER = "minecraft:hopper", CHEST = "minecraft:chest";
    private static final String IRON = "minecraft:iron_ingot", RAW = "minecraft:raw_iron";
    private static final String OAK = "minecraft:oak_planks", BIRCH = "minecraft:birch_planks";
    private static final String STONE = "minecraft:stone", STAIRS = "minecraft:stone_stairs";

    static void check(RecipeIndex index) {
        var goals = Map.of(HOPPER, 4L);
        var stock = new HashMap<>(Map.of(CHEST, 2L, OAK, 4L, BIRCH, 4L, IRON, 13L));
        var example = plan(index, goals, stock);
        var boards = input(example, OAK);
        require(boards.alternatives().contains(BIRCH) && boards.required() == 16 && boards.available() == 8,
                "one mixed plank row for the two missing chests");
        require(example.leaves().size() == 2 && input(example, IRON).remaining() == 7, "hopper shopping list");
        require(example.uses().get(boards.itemId()).getFirst().recipe().output().equals(CHEST),
                "group points to actual chest recipe");
        stock.put(OAK, 8L);
        require(input(plan(index, goals, stock), BIRCH).remaining() == 4, "partially mixed stacks");
        stock.put(BIRCH, 8L);
        require(input(plan(index, goals, stock), OAK).remaining() == 0, "mixed plank supply");
        stock.put(OAK, 4L);
        stock.put(BIRCH, 4L);
        stock.put(CHEST, 3L);
        require(input(plan(index, goals, stock), OAK).remaining() == 0, "ready chest replaces eight boards");
        stock.put(CHEST, 2L);
        stock.put("minecraft:birch_log", 1L);
        stock.put("minecraft:spruce_log", 1L);
        stock.put(RAW, 4L);
        stock.put("minecraft:iron_ore", 3L);
        var ready = plan(index, goals, stock);
        require(ready.leaves().values().stream().allMatch(leaf -> leaf.remaining() == 0)
                && ready.methods().contains("smelting"), "mix raw metal and ores, two log types, no fuel");
        var expanded = CraftingPlan.gather(index, goals, stock, Map.of(), Map.of(), Set.of(), true, WoodType.AUTO);
        require(expanded.valid() && expanded.leaves().values().stream().allMatch(leaf -> leaf.remaining() == 0),
                "mix furnace inputs when showing raw metals as well");
        stock.put(HOPPER, 4L);
        require(plan(index, goals, stock).leaves().isEmpty(), "holding finished goods cancels the entire job");

        var fixed = Map.of(CHEST, 1L, "minecraft:spruce_door", 3L);
        var door = plan(index, fixed, Map.of("minecraft:spruce_planks", 6L, BIRCH, 5L));
        require(input(door, OAK).remaining() == 3, "a flexible slot cannot steal planks from a specific door");
        var surplus = plan(index, fixed, Map.of("minecraft:spruce_planks", 4L, OAK, 6L, "minecraft:spruce_log", 1L));
        require(surplus.leaves().values().stream().allMatch(leaf -> leaf.remaining() == 0),
                "the last two planks from the door batch go into the chest");
        var exact = plan(index, Map.of("minecraft:oak_stairs", 4L), Map.of(BIRCH, 64L));
        require(input(exact, "minecraft:oak_log").remaining() == 2, "fixed wood stays fixed");
        var oakOnly = Map.of(index.recipesFor(CHEST).getFirst().ingredients().getFirst().key(), OAK);
        var pinned = CraftingPlan.gather(index, Map.of(CHEST, 2L), Map.of(BIRCH, 8L, OAK, 4L), Map.of(),
                oakOnly, Set.of(), false, WoodType.AUTO);
        require(input(pinned, OAK).remaining() == 12 && input(pinned, OAK).alternatives().size() == 1,
                "picking oak keeps the unit and excludes other planks");
        var oakLogs = CraftingPlan.gather(index, Map.of(CHEST, 2L), Map.of(OAK, 4L, "minecraft:oak_log", 2L),
                Map.of(), oakOnly, Set.of(), false, WoodType.AUTO);
        require(input(oakLogs, OAK).remaining() == 4, "logs on hand still count towards explicitly selected planks");

        var cut = plan(index, Map.of(STAIRS, 16L), Map.of(STONE, 10L));
        require(input(cut, STONE).remaining() == 6 && cut.methods().contains("stonecutting"), "efficient stonecutting");
        var table = CraftingPlan.gather(index, Map.of(STAIRS, 16L), Map.of(STONE, 10L), Map.of(STAIRS, STAIRS),
                Map.of(), Set.of(), false, WoodType.AUTO);
        require(input(table, STONE).remaining() == 14 && !table.methods().contains("stonecutting"), "manual workbench");
        var smelt = plan(index, Map.of(STAIRS, 16L), Map.of(STONE, 10L, "minecraft:cobblestone", 6L));
        require(input(smelt, STONE).remaining() == 0 && smelt.methods().containsAll(Set.of("smelting", "stonecutting")),
                "smelt cobblestone before cutting, without adding fuel or workstations");
        var stopped = CraftingPlan.gather(index, Map.of(STONE, 6L), Map.of("minecraft:cobblestone", 6L),
                Map.of(), Map.of(), Set.of(STONE), false, WoodType.AUTO);
        require(input(stopped, STONE).remaining() == 6, "a collection stop blocks implicit smelting");
        var shared = plan(index, Map.of(IRON, 5L, RAW, 5L), Map.of(RAW, 5L));
        require(input(shared, IRON).remaining() == 5, "ores reserved by a goal cannot be smelted twice");

        var glass = plan(index, Map.of("minecraft:glass", 10L), Map.of("minecraft:sand", 3L,
                "minecraft:red_sand", 2L, "minecraft:glass", 1L));
        require(glass.leaves().size() == 1 && input(glass, "minecraft:sand").remaining() == 4,
                "mixed furnace inputs and finished glass, no fuel");
        var torches = plan(index, Map.of("minecraft:torch", 8L), Map.of("minecraft:stick", 2L,
                "minecraft:coal", 1L, "minecraft:charcoal", 1L));
        require(input(torches, "minecraft:coal").available() == 2, "coal still counts as a recipe ingredient");
        var books = plan(index, Map.of("minecraft:book", 3L),
                Map.of("minecraft:paper", 9L, "minecraft:rabbit_hide", 7L, "minecraft:leather", 1L));
        require(input(books, "minecraft:leather").remaining() == 1, "count only complete leather batches on hand");
        var bed = plan(index, Map.of("minecraft:white_bed", 1L),
                Map.of("minecraft:string", 8L, "minecraft:white_wool", 1L, BIRCH, 3L));
        require(bed.leaves().values().stream().allMatch(leaf -> leaf.remaining() == 0),
                "wool from string works alongside an interchangeable input");
        var dye = plan(index, Map.of("minecraft:yellow_dye", 4L),
                Map.of("minecraft:dandelion", 1L, "minecraft:sunflower", 1L));
        require(input(dye, "minecraft:yellow_dye").remaining() == 1,
                "alternative recipes can contribute different batch sizes");
        require(input(plan(index, Map.of("minecraft:dirt", 20L), Map.of("minecraft:dirt", 3L)),
                "minecraft:dirt").remaining() == 17, "uncraftable goods are gathered as is");
        System.out.println("Automatic gathering regression checks passed");
    }

    private static CraftingPlan.Result plan(RecipeIndex index, Map<String, Long> goals, Map<String, Long> stock) {
        var result = CraftingPlan.gather(index, goals, stock, Map.of(), Map.of(), Set.of(), false, WoodType.AUTO);
        require(result.valid(), "invalid plan " + goals + " " + result.diagnostics());
        return result;
    }

    private static CraftingPlan.Leaf input(CraftingPlan.Result plan, String option) {
        return plan.leaves().values().stream().filter(leaf -> leaf.alternatives().contains(option)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing " + option + " in " + plan.leaves()));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
