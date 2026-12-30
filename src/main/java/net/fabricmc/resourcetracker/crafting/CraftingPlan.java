package net.fabricmc.resourcetracker.crafting;

import net.fabricmc.resourcetracker.model.WoodType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Pure planner. Every count is an exact long; a failed plan never contains partial totals. */
public final class CraftingPlan {
    // Collection boundaries are deliberate, not inferred from the existence of a recipe.
    // Like EMI's vanilla defaults, keep leather, wool, dyes and ordinary metals as materials;
    // Their processing recipes can be enabled for a list or selected explicitly.
    private static final Set<String> BASE_MATERIALS = Set.of(
            "minecraft:leather", "minecraft:stone", "minecraft:cobblestone", "minecraft:deepslate",
            "minecraft:cobbled_deepslate", "minecraft:blackstone", "minecraft:basalt",
            "minecraft:end_stone", "minecraft:netherrack", "minecraft:coal", "minecraft:diamond",
            "minecraft:emerald", "minecraft:lapis_lazuli", "minecraft:redstone", "minecraft:quartz",
            "minecraft:raw_iron", "minecraft:raw_gold", "minecraft:raw_copper");

    private CraftingPlan() { }

    public record Leaf(String itemId, long required, long available, List<String> alternatives) {
        public Leaf { alternatives = List.copyOf(alternatives); }
        public Leaf(String itemId, long required, long available) {
            this(itemId, required, available, List.of(itemId));
        }
        public long remaining() { return required - available; }
    }

    /** Link a displayed requirement to the actual recipe slot, including intermediate items. */
    public record Use(RecipeIndex.Recipe recipe, RecipeIndex.Ingredient ingredient, long plannedOutput) { }

    public record Option(String itemId, List<RecipeIndex.Recipe> recipes,
                         String selectedRecipeId, boolean stopped, boolean defaultStopped) {
        public Option { recipes = List.copyOf(recipes); }
    }

    public record Result(Map<String, Leaf> leaves, List<Option> options, List<String> diagnostics,
                         Map<String, Long> leftovers, boolean valid, Map<String, List<Use>> uses,
                         Set<String> methods) {
        public Result(Map<String, Leaf> leaves, List<Option> options, List<String> diagnostics,
                      Map<String, Long> leftovers, boolean valid) {
            this(leaves, options, diagnostics, leftovers, valid, Map.of(), Set.of());
        }

        public Result {
            leaves = Collections.unmodifiableMap(new LinkedHashMap<>(leaves));
            options = List.copyOf(options);
            diagnostics = List.copyOf(diagnostics);
            leftovers = Collections.unmodifiableMap(new TreeMap<>(leftovers));
            Map<String, List<Use>> links = new LinkedHashMap<>();
            uses.forEach((id, linksForItem) -> links.put(id, List.copyOf(linksForItem)));
            uses = Collections.unmodifiableMap(links);
            methods = Collections.unmodifiableSet(new LinkedHashSet<>(methods));
        }
    }

    public static Result calculate(RecipeIndex index, Map<String, Long> goals, Set<String> manuallyDone,
                                   Map<String, Long> stock, Map<String, String> recipeChoices,
                                   Map<String, String> ingredientChoices, Set<String> stops) {
        return calculate(index, goals, manuallyDone, stock, recipeChoices, ingredientChoices, stops, false);
    }

    public static Result calculate(RecipeIndex index, Map<String, Long> goals, Set<String> manuallyDone,
                                   Map<String, Long> stock, Map<String, String> recipeChoices,
                                   Map<String, String> ingredientChoices, Set<String> stops, boolean includeSmelting) {
        return calculate(index, goals, manuallyDone, stock, recipeChoices, ingredientChoices, stops, includeSmelting, WoodType.AUTO);
    }

    public static Result calculate(RecipeIndex index, Map<String, Long> goals, Set<String> manuallyDone,
                                   Map<String, Long> stock, Map<String, String> recipeChoices,
                                   Map<String, String> ingredientChoices, Set<String> stops, boolean includeSmelting,
                                   WoodType woodType) {
        return run(new Planner(index, recipeChoices, ingredientChoices, stops, includeSmelting, woodType, false),
                goals, manuallyDone, stock);
    }

    /** Live shopping view. A flexible recipe slot stays flexible even with an empty inventory. */
    public static Result gather(RecipeIndex index, Map<String, Long> goals, Map<String, Long> stock,
                                Map<String, String> recipeChoices, Map<String, String> ingredientChoices,
                                Set<String> stops, boolean includeSmelting, WoodType woodType) {
        return run(new Planner(index, recipeChoices, ingredientChoices, stops, includeSmelting, woodType, true),
                goals, Set.of(), stock);
    }

    private static Result run(Planner planner, Map<String, Long> goals, Set<String> manuallyDone,
                              Map<String, Long> stock) {
        try {
            return planner.calculate(goals, manuallyDone, stock);
        } catch (ArithmeticException exception) {
            return planner.failure("Crafting quantity exceeds the supported 64-bit range");
        } catch (IllegalArgumentException exception) {
            return planner.failure(exception.getMessage());
        }
    }

    private static final class Planner {
        private final RecipeIndex index;
        private final Map<String, String> recipeChoices;
        private final Map<String, String> ingredientChoices;
        private final Set<String> stops;
        private final boolean includeSmelting;
        private final boolean gathering;
        private final Map<String, List<Use>> uses = new LinkedHashMap<>();
        private final Set<String> methods = new LinkedHashSet<>();
        private final WoodType woodType;
        private final List<String> diagnostics;
        private final Map<String, Option> options = new LinkedHashMap<>();
        private final Map<String, Long> craftedStockLeaves = new TreeMap<>();
        private final Map<String, RecipeIndex.Recipe> selected = new HashMap<>();
        private final Map<String, Map<String, Long>> ingredients = new HashMap<>();
        private final Map<String, List<ResolvedIngredient>> resolvedIngredients = new HashMap<>();
        private final Map<String, Long> seeds = new HashMap<>();
        private final Set<String> visiting = new LinkedHashSet<>();
        private final Set<String> visited = new HashSet<>();
        private final List<String> order = new ArrayList<>();
        private Map<String, Long> preferenceInventory = Map.of();
        private Map<String, Long> demandHints = Map.of();

        Planner(RecipeIndex index, Map<String, String> recipeChoices,
                Map<String, String> ingredientChoices, Set<String> stops, boolean includeSmelting,
                WoodType woodType, boolean gathering) {
            this.index = index;
            this.recipeChoices = recipeChoices;
            this.ingredientChoices = ingredientChoices;
            this.stops = stops;
            this.includeSmelting = includeSmelting;
            this.gathering = gathering;
            this.woodType = woodType == null ? WoodType.AUTO : woodType;
            this.diagnostics = new ArrayList<>(index.diagnostics());
        }

        Result failure(String message) {
            diagnostics.add(message);
            return new Result(Map.of(), new ArrayList<>(options.values()), diagnostics, Map.of(), false);
        }

        Result calculate(Map<String, Long> goals, Set<String> manuallyDone, Map<String, Long> stock) {
            if (!index.available()) return failure("Vanilla crafting recipe index is unavailable");
            Map<String, Long> inventory = new TreeMap<>();
            for (var entry : stock.entrySet()) {
                validate(entry.getKey(), entry.getValue());
                if (entry.getValue() > 0) inventory.put(entry.getKey(), entry.getValue());
            }
            Map<String, Long> demands = new HashMap<>();
            Map<String, Long> reserved = new HashMap<>();
            // Reserve all finished goals before any intermediate is allowed to consume inventory.
            for (var entry : new TreeMap<>(goals).entrySet()) {
                validate(entry.getKey(), entry.getValue());
                if (entry.getValue() == 0 || manuallyDone.contains(entry.getKey())) continue;
                demands.put(entry.getKey(), entry.getValue());
                reserved.put(entry.getKey(), take(inventory, entry.getKey(), entry.getValue()));
            }
            int initialDiagnostics = diagnostics.size();
            selectRoutes(demands, reserved, inventory);
            // Reconsider shared children once their parents' demands have accumulated. This
            // bounded second pass avoids choosing a four-item route for a combined eight-item need.
            demandHints = forecastDemands(demands, reserved, inventory);
            options.clear();
            selected.clear();
            ingredients.clear();
            resolvedIngredients.clear();
            seeds.clear();
            visited.clear();
            visiting.clear();
            order.clear();
            diagnostics.subList(initialDiagnostics, diagnostics.size()).clear();
            selectRoutes(demands, reserved, inventory);
            Map<String, Leaf> leaves = new TreeMap<>();
            Map<String, Long> leftovers = new HashMap<>();
            Map<List<String>, Long> flexible = new LinkedHashMap<>();
            for (String item : order) {
                long demand = demands.getOrDefault(item, 0L);
                if (demand == 0) continue;
                long held = reserved.getOrDefault(item, 0L);
                held = Math.addExact(held, take(inventory, item, demand - held));
                long recycled = take(leftovers, item, demand - held);
                long needed = demand - held - recycled;
                RecipeIndex.Recipe recipe = selected.get(item);
                if (recipe == null) {
                    if (demand > recycled) leaves.put(item, new Leaf(item, demand - recycled, held));
                } else if (needed > 0) {
                    long seed = seeds.getOrDefault(item, 0L);
                    if (seed > 0) {
                        // A duplication recipe returns its input seed together with the new
                        // output. One seed can be reused for every batch; it is not a cycle.
                        long seedRequired = Math.min(seed, demand);
                        long seedRecycled = Math.min(seedRequired, recycled);
                        long seedHeld = Math.min(seedRequired - seedRecycled, held);
                        leaves.put(item, new Leaf(item, seedRequired - seedRecycled, seedHeld));
                        needed -= Math.min(needed, seedRequired - seedRecycled - seedHeld);
                    }
                    if (needed == 0) continue;
                    // Division avoids the overflow of the usual (needed + outputCount - 1) formula.
                    long yield = recipe.outputCount() - seed;
                    long batches = batches(needed, yield);
                    long output = Math.multiplyExact(batches, yield);
                    add(leftovers, item, output - needed);
                    if (gathering) methods.add(recipe.kind());
                    for (ResolvedIngredient ingredient : resolvedIngredients.get(item)) {
                        long count = Math.multiplyExact(batches, ingredient.count());
                        if (gathering) {
                            boolean grouped = ingredient.grouped();
                            String id = grouped ? groupId(ingredient.alternatives()) : ingredient.chosen();
                            uses.computeIfAbsent(id, ignored -> new ArrayList<>()).add(new Use(recipe, ingredient.slot(), output));
                            if (grouped) {
                                flexible.merge(ingredient.alternatives(), count, Math::addExact);
                                continue;
                            }
                        }
                        // Reserve selected inputs immediately, before another producer can use
                        // them as interchangeable alternatives. Keep their full demand and held
                        // quantity on the child so raw required/available totals stay meaningful.
                        long chosenHeld = take(inventory, ingredient.chosen(), count);
                        add(reserved, ingredient.chosen(), chosenHeld);
                        // Reserve an already returned/produced selected input as well. It is
                        // recycled supply, so it reduces the child's demand instead of its stock.
                        long chosenRecycled = take(leftovers, ingredient.chosen(), count - chosenHeld);
                        count -= chosenRecycled;
                        if (ingredient.automatic()) {
                            // Tag/array slots may mix compatible items. Consume other on-hand
                            // and surplus alternatives now; only the remainder needs the chosen route.
                            long unfilled = count - chosenHeld;
                            for (String alternative : ingredient.alternatives()) {
                                if (alternative.equals(ingredient.chosen())) continue;
                                long consumed = take(inventory, alternative, unfilled);
                                consumed = Math.addExact(consumed, take(leftovers, alternative, unfilled - consumed));
                                count -= consumed;
                                unfilled -= consumed;
                                String returned = remainder(alternative);
                                if (returned != null) add(leftovers, returned, consumed);
                                if (unfilled == 0) break;
                            }
                            // Compatible inputs can also be made from different on-hand raw
                            // materials (one oak log plus one birch log supplies a chest).
                            for (String alternative : ingredient.alternatives()) {
                                if (unfilled == 0) break;
                                if (alternative.equals(ingredient.chosen())) continue;
                                long consumed = craftAvailable(alternative, unfilled, item, inventory, leftovers);
                                count -= consumed;
                                unfilled -= consumed;
                                String returned = remainder(alternative);
                                if (returned != null) add(leftovers, returned, consumed);
                            }
                        }
                        add(demands, ingredient.chosen(), count);
                        String returned = remainder(ingredient.chosen());
                        if (returned != null) add(leftovers, returned, Math.addExact(count, chosenRecycled));
                    }
                }
            }
            if (gathering) supplyShoppingList(leaves, flexible, inventory, leftovers);
            craftedStockLeaves.forEach((item, count) -> leaves.merge(item, new Leaf(item, count, count),
                    (first, second) -> new Leaf(item, Math.addExact(first.required(), second.required()),
                            Math.addExact(first.available(), second.available()))));
            return new Result(leaves, new ArrayList<>(options.values()), diagnostics, leftovers, true, uses, methods);
        }

        private static String groupId(List<String> options) {
            // Persist annotations by the compatible set, never by whichever stack happened to be held.
            if (options.size() == 1) return options.getFirst();
            return "any:" + String.join("|", options);
        }

        /** All fixed goals and their inputs have already claimed stock and emitted batch surplus. */
        private void supplyShoppingList(Map<String, Leaf> leaves, Map<List<String>, Long> flexible,
                                        Map<String, Long> inventory, Map<String, Long> leftovers) {
            List<List<String>> groups = new ArrayList<>(flexible.keySet());
            groups.sort(Comparator.comparingInt(List::size));
            Map<List<String>, Long> missing = new LinkedHashMap<>();
            // Spend actual items on the most restrictive recipes before converting any of them.
            for (List<String> choices : groups) {
                long wanted = flexible.get(choices);
                for (String id : choices) {
                    long held = take(inventory, id, wanted);
                    long supplied = held + take(leftovers, id, wanted - held);
                    wanted -= supplied;
                    String returned = remainder(id);
                    if (returned != null) add(leftovers, returned, supplied);
                    if (wanted == 0) break;
                }
                missing.put(choices, wanted);
            }
            // Keep the shopping unit (ingot, wool, leather, etc.) while crediting complete
            // batches from materials on hand. Explicitly collecting finished goods wins.
            leaves.replaceAll((id, leaf) -> {
                if (!naturalBase(id) || leaf.remaining() == 0 || stops.contains(id)) return leaf;
                long made = baseFromStock(id, leaf.remaining(), inventory, leftovers);
                return made == 0 ? leaf : new Leaf(id, leaf.required(), leaf.available() + made);
            });
            for (List<String> choices : groups) {
                String id = groupId(choices);
                String consumer = uses.get(id).getFirst().recipe().output();
                long required = flexible.get(choices);
                long wanted = missing.get(choices);
                for (String option : choices) {
                    if (wanted == 0) break;
                    // Earlier conversions can have produced reusable surplus after the direct pass.
                    wanted -= take(leftovers, option, wanted);
                    if (wanted == 0) break;
                    if (naturalBase(option) && !stops.contains(option)
                            && !recipeChoices.containsKey(option)) {
                        wanted -= baseFromStock(option, wanted, inventory, leftovers);
                    } else {
                        wanted -= craftAvailable(option, wanted, consumer, inventory, leftovers);
                    }
                }
                leaves.merge(id, new Leaf(id, required, required - wanted, choices),
                        (a, b) -> new Leaf(id, Math.addExact(a.required(), b.required()),
                                Math.addExact(a.available(), b.available()), choices));
            }
        }

        private long baseFromStock(String output, long demand, Map<String, Long> inventory,
                                   Map<String, Long> leftovers) {
            long remaining = demand;
            for (RecipeIndex.Recipe recipe : index.recipesFor(output)) {
                if (recipe.ingredients().stream().anyMatch(input -> effectiveOptions(input).stream()
                        .noneMatch(id -> inventory.getOrDefault(id, 0L) > 0 || leftovers.getOrDefault(id, 0L) > 0)))
                    continue;
                remaining -= tryStockRecipe(recipe, remaining, Set.of(), inventory, leftovers);
                if (remaining == 0) break;
            }
            return demand - remaining;
        }

        private void selectRoutes(Map<String, Long> demands, Map<String, Long> reserved, Map<String, Long> inventory) {
            preferenceInventory = new HashMap<>(inventory);
            for (String item : new TreeSet<>(demands.keySet())) {
                long needed = demands.get(item) - reserved.getOrDefault(item, 0L);
                visit(item, needed);
                previewItem(item, needed, preferenceInventory, new HashSet<>());
            }
            scheduleSupplies();
        }

        private Map<String, Long> forecastDemands(Map<String, Long> goals, Map<String, Long> reserved,
                                                Map<String, Long> inventory) {
            Map<String, Long> demands = new HashMap<>(goals);
            Map<String, Long> stock = new HashMap<>(inventory);
            Map<String, Long> hints = new HashMap<>();
            for (String item : order) {
                long demand = demands.getOrDefault(item, 0L);
                long held = reserved.getOrDefault(item, 0L);
                held = Math.addExact(held, take(stock, item, demand - held));
                long needed = demand - held;
                hints.put(item, needed);
                RecipeIndex.Recipe recipe = selected.get(item);
                if (recipe == null || needed == 0) continue;
                long seed = seeds.getOrDefault(item, 0L);
                needed -= Math.min(needed, Math.max(0, seed - held));
                long batches = batches(needed, recipe.outputCount() - seed);
                for (ResolvedIngredient ingredient : resolvedIngredients.get(item)) {
                    if (gathering && ingredient.grouped()) continue;
                    add(demands, ingredient.chosen(), Math.multiplyExact(batches, ingredient.count()));
                }
            }
            return hints;
        }

        private void scheduleSupplies() {
            Map<String, Set<String>> edges = new TreeMap<>();
            for (String item : options.keySet()) {
                edges.put(item, new TreeSet<>(ingredients.getOrDefault(item, Map.of()).keySet()));
            }
            // Returned containers can supply other targets. Add ordering constraints only when the
            // return does not itself have to be obtained before the producing recipe can run.
            for (var entry : new TreeMap<>(resolvedIngredients).entrySet()) {
                for (ResolvedIngredient ingredient : entry.getValue()) {
                    if (gathering && ingredient.grouped()) continue;
                    for (String candidate : ingredient.automatic() ? ingredient.alternatives() : List.of(ingredient.chosen())) {
                        String returned = remainder(candidate);
                        if (returned != null && edges.containsKey(returned)
                                && !reaches(edges, returned, entry.getKey(), new HashSet<>())) {
                            edges.get(entry.getKey()).add(returned);
                        }
                    }
                }
            }
            // A needed alternative producer may have rounded surplus that can satisfy a flexible
            // slot. Run it first, after all its selected demands have accumulated. Never reverse an
            // existing dependency: a consumer cannot borrow surplus from its own future inputs.
            for (var entry : new TreeMap<>(resolvedIngredients).entrySet()) {
                for (ResolvedIngredient ingredient : entry.getValue()) {
                    if (!ingredient.automatic() || gathering && ingredient.grouped()) continue;
                    for (String alternative : ingredient.alternatives()) {
                        if (selected.containsKey(alternative)
                                && !reaches(edges, entry.getKey(), alternative, new HashSet<>())) {
                            edges.get(alternative).add(entry.getKey());
                        }
                    }
                }
            }
            Map<String, Integer> incoming = new TreeMap<>();
            edges.keySet().forEach(item -> incoming.put(item, 0));
            edges.values().forEach(children -> children.forEach(child -> incoming.merge(child, 1, Integer::sum)));
            // Fixed inputs have fewer ways to use stock. Let them reserve their children before
            // flexible tag recipes consume compatible alternatives from the shared ledger.
            TreeSet<String> ready = new TreeSet<>(Comparator.comparingInt((String item) ->
                    resolvedIngredients.getOrDefault(item, List.of()).stream()
                            .anyMatch(ingredient -> ingredient.automatic() && ingredient.alternatives().size() > 1) ? 1 : 0)
                    .thenComparing(item -> item));
            incoming.forEach((item, count) -> { if (count == 0) ready.add(item); });
            order.clear();
            while (!ready.isEmpty()) {
                String item = ready.pollFirst();
                order.add(item);
                for (String child : edges.get(item)) {
                    if (incoming.merge(child, -1, Integer::sum) == 0) ready.add(child);
                }
            }
            if (order.size() != edges.size()) throw new IllegalArgumentException("Cyclic crafting dependency");
        }

        private static boolean reaches(Map<String, Set<String>> edges, String from, String target, Set<String> seen) {
            if (from.equals(target)) return true;
            if (!seen.add(from)) return false;
            for (String next : edges.getOrDefault(from, Set.of())) {
                if (reaches(edges, next, target, seen)) return true;
            }
            return false;
        }

        private void visit(String item, long demand) {
            if (visiting.contains(item)) {
                throw new IllegalArgumentException("Cyclic crafting dependency: " + String.join(" -> ", visiting) + " -> " + item);
            }
            if (!visited.add(item)) return;
            demand = Math.max(demand, demandHints.getOrDefault(item, 0L));
            visiting.add(item);
            List<RecipeIndex.Recipe> choices = index.recipesFor(item);
            String requested = recipeChoices.get(item);
            RecipeIndex.Recipe recipe = null;
            if (requested != null) {
                recipe = choices.stream().filter(candidate -> candidate.id().equals(requested)).findFirst().orElse(null);
                if (recipe == null) diagnostics.add("Recipe choice is unavailable for " + item + ": " + requested);
            }
            boolean needsSeed = !choices.isEmpty() && choices.stream().allMatch(candidate -> candidate.ingredients().stream()
                    .anyMatch(ingredient -> ingredient.options().size() == 1 && ingredient.options().getFirst().equals(item)));
            List<RecipeIndex.Recipe> automaticChoices = automaticRecipes(item, choices);
            boolean defaultStopped = defaultStopped(item, choices);
            boolean stopped = stops.contains(item) || (recipe == null && defaultStopped);
            if (!stopped && recipe == null && !automaticChoices.isEmpty()) recipe = preferredRecipe(automaticChoices, Math.max(1, demand));
            if (stopped) recipe = null;
            options.put(item, new Option(item, choices, recipe == null ? null : recipe.id(), stopped, defaultStopped));
            if (recipe == null && choices.isEmpty()) diagnostics.add("No supported vanilla crafting recipe for " + item);
            if (recipe == null && needsSeed) diagnostics.add("Crafting requires an existing seed item: " + item);
            if (recipe != null) {
                selected.put(item, recipe);
                long seed = seedCount(recipe);
                if (seed > 0) seeds.put(item, seed);
                Map<String, Long> selectedIngredients = new TreeMap<>();
                List<ResolvedIngredient> resolved = new ArrayList<>();
                long batches = batches(Math.max(1, demand), recipe.outputCount() - seed);
                for (RecipeIndex.Ingredient ingredient : recipe.ingredients()) {
                    if (isSeed(recipe, ingredient)) continue;
                    String chosen = ingredientChoices.get(ingredient.key());
                    if (chosen != null && !ingredient.options().contains(chosen)) {
                        diagnostics.add("Ingredient choice is unavailable: " + ingredient.key() + " = " + chosen);
                        chosen = null;
                    }
                    boolean automatic = chosen == null;
                    List<String> alternatives = effectiveOptions(ingredient);
                    if (gathering && automatic && requested == null && cooking(recipe)
                            && recipe.outputCount() == 1 && ingredient.count() == 1) {
                        // Different ores can be cooked in separate batches of the same product.
                        // A user-selected recipe always retains its exact inputs.
                        alternatives = automaticChoices.stream().filter(Planner::cooking)
                                .filter(route -> route.outputCount() == 1 && route.ingredients().size() == 1
                                        && route.ingredients().getFirst().count() == 1)
                                .flatMap(route -> effectiveOptions(route.ingredients().getFirst()).stream())
                                .distinct().toList();
                    }
                    // An explicit substitution keeps the same unit as the group. Choosing oak
                    // planks should show missing oak planks while still crediting logs on hand.
                    boolean keepMaterial = ingredient.options().size() > 1 && alternatives.size() == 1
                            && !recipeChoices.containsKey(alternatives.getFirst());
                    if (gathering && (alternatives.size() > 1 || keepMaterial)) {
                        resolved.add(new ResolvedIngredient(alternatives.getFirst(), alternatives, ingredient, automatic, true));
                        continue;
                    }
                    if (automatic) chosen = preferredIngredient(ingredient, Math.multiplyExact(batches, ingredient.count()));
                    resolved.add(new ResolvedIngredient(chosen, alternatives, ingredient, automatic, false));
                    add(selectedIngredients, chosen, ingredient.count());
                }
                ingredients.put(item, selectedIngredients);
                resolvedIngredients.put(item, resolved);
                for (var ingredient : selectedIngredients.entrySet()) {
                    long childDemand = Math.multiplyExact(batches, ingredient.getValue());
                    childDemand -= Math.min(childDemand, preferenceInventory.getOrDefault(ingredient.getKey(), 0L));
                    visit(ingredient.getKey(), childDemand);
                }
            }
            visiting.remove(item);
            order.add(item);
        }

        private record ResolvedIngredient(String chosen, List<String> alternatives,
                                          RecipeIndex.Ingredient slot, boolean automatic, boolean grouped) {
            long count() { return slot.count(); }
        }

        private static final class StockCraft {
            final Map<String, Long> inventory;
            final Map<String, Long> leftovers;
            final Map<String, Long> rawUsed = new TreeMap<>();
            final Map<String, Option> usedOptions = new LinkedHashMap<>();
            final Set<String> methods = new LinkedHashSet<>();

            StockCraft(Map<String, Long> inventory, Map<String, Long> leftovers) {
                this.inventory = new HashMap<>(inventory);
                this.leftovers = new HashMap<>(leftovers);
            }
        }

        /** Craft only fully supplied batches; failed trials never touch the allocation ledger. */
        private long craftAvailable(String item, long wanted, String consumer, Map<String, Long> inventory,
                                    Map<String, Long> leftovers) {
            if (inventory.values().stream().noneMatch(count -> count > 0)
                    && leftovers.values().stream().noneMatch(count -> count > 0)) return 0;
            RecipeIndex.Recipe recipe = stockRecipe(item, wanted, inventory);
            return tryStockRecipe(recipe, wanted, Set.of(consumer), inventory, leftovers);
        }

        private long tryStockRecipe(RecipeIndex.Recipe recipe, long wanted, Set<String> ancestors,
                                    Map<String, Long> inventory, Map<String, Long> leftovers) {
            if (recipe == null || seedCount(recipe) > 0) return 0;
            String item = recipe.output();
            long low = 0;
            long high = batches(wanted, recipe.outputCount());
            StockCraft best = null;
            while (low < high) {
                long middle = low + (high - low) / 2 + 1;
                StockCraft trial = new StockCraft(inventory, leftovers);
                boolean supplied;
                try {
                    supplied = produceStock(recipe, middle, trial, new HashSet<>(ancestors));
                } catch (ArithmeticException exception) {
                    supplied = false;
                }
                if (supplied) {
                    low = middle;
                    best = trial;
                } else {
                    high = middle - 1;
                }
            }
            if (best == null) return 0;
            long supplied = Math.min(wanted, Math.multiplyExact(low, recipe.outputCount()));
            take(best.leftovers, item, supplied);
            inventory.clear();
            inventory.putAll(best.inventory);
            leftovers.clear();
            leftovers.putAll(best.leftovers);
            if (gathering) methods.addAll(best.methods);
            else best.rawUsed.forEach((raw, count) -> add(craftedStockLeaves, raw, count));
            best.usedOptions.forEach(options::putIfAbsent);
            return supplied;
        }

        private static boolean cooking(RecipeIndex.Recipe recipe) {
            return switch (recipe.kind()) {
                case "smelting", "blasting", "smoking", "campfire_cooking" -> true;
                default -> false;
            };
        }

        /** Automatic expansion of a collection boundary may only use cooking recipes. */
        private List<RecipeIndex.Recipe> automaticRecipes(String item, List<RecipeIndex.Recipe> choices) {
            if (!naturalBase(item)) return choices;
            if (!includeSmelting) return List.of();
            return choices.stream().filter(Planner::cooking).toList();
        }

        private boolean defaultStopped(String item, List<RecipeIndex.Recipe> choices) {
            return naturalBase(item) && automaticRecipes(item, choices).isEmpty()
                    || !choices.isEmpty() && choices.stream().allMatch(candidate -> seedCount(candidate) > 0);
        }

        private RecipeIndex.Recipe stockRecipe(String item, long demand, Map<String, Long> stock) {
            if (stops.contains(item)) return null;
            List<RecipeIndex.Recipe> choices = index.recipesFor(item);
            String requested = recipeChoices.get(item);
            if (requested != null) {
                RecipeIndex.Recipe explicit = choices.stream().filter(recipe -> recipe.id().equals(requested))
                        .findFirst().orElse(null);
                if (explicit != null) return explicit;
            }
            if (defaultStopped(item, choices)) return null;
            RecipeIndex.Recipe recipe = selected.get(item);
            return recipe == null ? previewAutomaticRecipe(item, choices, demand, stock, new HashSet<>()) : recipe;
        }

        private long consumeStock(String item, long wanted, StockCraft trial) {
            long held = take(trial.inventory, item, wanted);
            long recycled = take(trial.leftovers, item, wanted - held);
            if (held > 0 || recycled > 0) {
                RecipeIndex.Recipe recipe = stockRecipe(item, wanted, trial.inventory);
                if (!gathering && held > 0 && recipe == null) add(trial.rawUsed, item, held);
                List<RecipeIndex.Recipe> choices = index.recipesFor(item);
                boolean defaultStopped = defaultStopped(item, choices);
                trial.usedOptions.putIfAbsent(item, new Option(item, choices,
                        recipe == null ? null : recipe.id(), recipe == null, defaultStopped));
            }
            return Math.addExact(held, recycled);
        }

        private boolean consumeFully(String item, long wanted, StockCraft trial, Set<String> path) {
            long held = consumeStock(item, wanted, trial);
            long needed = wanted - held;
            if (needed > 0) {
                RecipeIndex.Recipe recipe = stockRecipe(item, needed, trial.inventory);
                if (recipe == null || seedCount(recipe) > 0
                        || !produceStock(recipe, batches(needed, recipe.outputCount()), trial, path)) return false;
                if (take(trial.leftovers, item, needed) != needed) return false;
            }
            String returned = remainder(item);
            if (returned != null) add(trial.leftovers, returned, wanted);
            return true;
        }

        private boolean produceStock(RecipeIndex.Recipe recipe, long batches, StockCraft trial, Set<String> path) {
            if (!path.add(recipe.output())) return false;
            try {
                if (gathering) trial.methods.add(recipe.kind());
                trial.usedOptions.putIfAbsent(recipe.output(), new Option(recipe.output(), index.recipesFor(recipe.output()),
                        recipe.id(), false, defaultStopped(recipe.output(), index.recipesFor(recipe.output()))));
                for (RecipeIndex.Ingredient ingredient : recipe.ingredients()) {
                    long needed = Math.multiplyExact(batches, ingredient.count());
                    List<String> candidates = effectiveOptions(ingredient);
                    for (String candidate : candidates) {
                        long consumed = consumeStock(candidate, needed, trial);
                        needed -= consumed;
                        String returned = remainder(candidate);
                        if (returned != null) add(trial.leftovers, returned, consumed);
                        if (needed == 0) break;
                    }
                    if (needed > 0) {
                        // A collection boundary may use the ingredients we hold, but must
                        // not recursively invent a route through other processed materials.
                        if (gathering && naturalBase(recipe.output()) && !recipeChoices.containsKey(recipe.output()))
                            return false;
                        // The canonical ancestor keeps this a bounded stock conversion,
                        // rather than exploring combinations of recoloring/processing routes.
                        String candidate = candidates.stream().filter(item -> !path.contains(item)).findFirst().orElse(null);
                        if (candidate == null || !consumeFully(candidate, needed, trial, path)) return false;
                    }
                }
                add(trial.leftovers, recipe.output(), Math.multiplyExact(batches, recipe.outputCount()));
                return true;
            } finally {
                path.remove(recipe.output());
            }
        }

        private RecipeIndex.Recipe preferredRecipe(List<RecipeIndex.Recipe> choices, long demand) {
            return RecipeEfficiency.choose(preferredWoodRecipes(choices), demand, this::effectiveOptions,
                    recipe -> preferenceInventory.isEmpty() ? 0 : stockCoverage(recipe, demand));
        }

        private double stockCoverage(RecipeIndex.Recipe recipe, long demand) {
            try {
                return previewRecipe(recipe, demand, new HashMap<>(preferenceInventory), new HashSet<>(visiting));
            } catch (ArithmeticException exception) {
                // An unused alternative must not invalidate a representable chosen route.
                return -1;
            }
        }

        private String preferredIngredient(RecipeIndex.Ingredient ingredient, long demand) {
            List<String> effective = effectiveOptions(ingredient);
            List<String> candidates = effective.stream().filter(item -> !visiting.contains(item)).toList();
            if (candidates.isEmpty()) candidates = effective;
            String chosen = candidates.getFirst();
            long available = preferenceInventory.getOrDefault(chosen, 0L);
            double bestCoverage = previewCoverage(chosen, demand);
            for (String candidate : candidates) {
                long candidateAvailable = preferenceInventory.getOrDefault(candidate, 0L);
                double coverage = previewCoverage(candidate, demand);
                if (coverage > bestCoverage || coverage == bestCoverage && candidateAvailable > available) {
                    chosen = candidate;
                    available = candidateAvailable;
                    bestCoverage = coverage;
                }
            }
            return chosen;
        }

        private double previewCoverage(String item, long demand) {
            try {
                return previewItem(item, demand, new HashMap<>(preferenceInventory), new HashSet<>(visiting));
            } catch (ArithmeticException exception) {
                return -1;
            }
        }

        /** Bounded lookahead: inspect one deterministic route per ancestor, never search recipe combinations. */
        private double previewItem(String item, long demand, Map<String, Long> stock, Set<String> path) {
            if (demand == 0) return 1;
            if (stock.values().stream().noneMatch(count -> count > 0)) return 0;
            long held = take(stock, item, demand);
            long needed = demand - held;
            if (needed == 0) return 1;
            if (stops.contains(item) || !path.add(item)) return (double) held / demand;
            try {
                List<RecipeIndex.Recipe> choices = index.recipesFor(item);
                String requested = recipeChoices.get(item);
                RecipeIndex.Recipe recipe = requested == null ? selected.get(item) : choices.stream()
                        .filter(candidate -> candidate.id().equals(requested)).findFirst().orElse(null);
                if (recipe == null && defaultStopped(item, choices)) return (double) held / demand;
                if (recipe == null) recipe = previewAutomaticRecipe(item, choices, needed, stock, path);
                if (recipe == null) return (double) held / demand;
                long seed = seedCount(recipe);
                needed -= Math.min(needed, Math.max(0, seed - held));
                double coverage = needed == 0 ? 0 : previewRecipe(recipe, needed, stock, path);
                return (held + needed * coverage) / demand;
            } finally {
                path.remove(item);
            }
        }

        private RecipeIndex.Recipe previewAutomaticRecipe(String item, List<RecipeIndex.Recipe> choices,
                                                           long demand, Map<String, Long> stock, Set<String> path) {
            List<RecipeIndex.Recipe> automatic = preferredWoodRecipes(automaticRecipes(item, choices));
            if (automatic.isEmpty()) return null;
            RecipeIndex.Recipe best = automatic.getFirst();
            // Preserve the bounded canonical lookahead for other crafting routes. Cooking at a
            // new collection boundary must still recognize an on-hand ore instead of raw metal.
            if (automatic.size() == 1) return best;
            if (!naturalBase(item)) return RecipeEfficiency.choose(automatic, demand, this::effectiveOptions, ignored -> 0);
            double bestCoverage = -1;
            for (RecipeIndex.Recipe candidate : automatic) {
                double coverage;
                try {
                    coverage = previewRecipe(candidate, demand, new HashMap<>(stock), new HashSet<>(path));
                } catch (ArithmeticException exception) {
                    coverage = -1;
                }
                if (coverage > bestCoverage) {
                    best = candidate;
                    bestCoverage = coverage;
                }
            }
            return best;
        }

        private double previewRecipe(RecipeIndex.Recipe recipe, long demand, Map<String, Long> stock,
                                     Set<String> path) {
            long batches = batches(demand, recipe.outputCount() - seedCount(recipe));
            double supplied = 0;
            double required = 0;
            for (RecipeIndex.Ingredient ingredient : recipe.ingredients()) {
                if (isSeed(recipe, ingredient)) continue;
                long count = Math.multiplyExact(batches, ingredient.count());
                required += count;
                List<String> candidates = effectiveOptions(ingredient);
                long direct = 0;
                for (String candidate : candidates) direct = Math.addExact(direct, take(stock, candidate, count - direct));
                long needed = count - direct;
                double best = 0;
                Map<String, Long> bestStock = null;
                if (needed > 0) {
                    for (String candidate : candidates) {
                        if (path.contains(candidate)) continue;
                        Map<String, Long> candidateStock = new HashMap<>(stock);
                        double coverage = previewItem(candidate, needed, candidateStock, path);
                        best = coverage;
                        bestStock = candidateStock;
                        // Ancestor lookahead follows one canonical ingredient route. Trying
                        // every recolorable bundle/shulker variant at every depth enumerates
                        // color permutations; direct compatible stock was already used above.
                        break;
                    }
                }
                if (bestStock != null) {
                    stock.clear();
                    stock.putAll(bestStock);
                }
                supplied += direct + needed * best;
            }
            return required == 0 ? 0 : supplied / required;
        }

        /** Preferences narrow real recipe options, never manufacture a substitute for a fixed input. */
        private List<String> effectiveOptions(RecipeIndex.Ingredient ingredient) {
            String explicit = ingredientChoices.get(ingredient.key());
            if (explicit != null && ingredient.options().contains(explicit)) return List.of(explicit);
            if (woodType == WoodType.AUTO) return ingredient.options();
            List<String> preferred = ingredient.options().stream().filter(woodType::matches)
                    .sorted(Comparator.comparingInt(item -> (item.endsWith("_log") || item.endsWith("_stem"))
                            && !item.startsWith("minecraft:stripped_") ? 0 : 1)).toList();
            return preferred.isEmpty() ? ingredient.options() : preferred;
        }

        private List<RecipeIndex.Recipe> preferredWoodRecipes(List<RecipeIndex.Recipe> choices) {
            if (woodType == WoodType.AUTO || choices.size() < 2) return choices;
            List<RecipeIndex.Recipe> preferred = choices.stream().filter(recipe -> recipe.ingredients().stream()
                    .anyMatch(ingredient -> effectiveOptions(ingredient).stream().anyMatch(woodType::matches))).toList();
            return preferred.isEmpty() ? choices : preferred;
        }
    }

    private static long batches(long demand, long yield) {
        return demand / yield + (demand % yield == 0 ? 0 : 1);
    }

    private static boolean isSeed(RecipeIndex.Recipe recipe, RecipeIndex.Ingredient ingredient) {
        return ingredient.options().size() == 1 && ingredient.options().getFirst().equals(recipe.output());
    }

    private static long seedCount(RecipeIndex.Recipe recipe) {
        long count = 0;
        for (RecipeIndex.Ingredient ingredient : recipe.ingredients()) {
            if (isSeed(recipe, ingredient)) count = Math.addExact(count, ingredient.count());
        }
        if (count >= recipe.outputCount()) throw new IllegalArgumentException("Recipe has no net output: " + recipe.id());
        return count;
    }

    private static void validate(String item, Long count) {
        if (item == null || item.isBlank() || count == null || count < 0) {
            throw new IllegalArgumentException("Invalid item quantity: " + item + " = " + count);
        }
    }

    private static long take(Map<String, Long> inventory, String item, long wanted) {
        long current = inventory.getOrDefault(item, 0L);
        long taken = Math.min(current, wanted);
        if (taken > 0) inventory.put(item, current - taken);
        return taken;
    }

    private static void add(Map<String, Long> quantities, String item, long count) {
        if (count != 0) quantities.merge(item, count, Math::addExact);
    }

    private static boolean naturalBase(String item) {
        return BASE_MATERIALS.contains(item) || item.endsWith("_log") || item.endsWith("_stem")
                || item.endsWith("_wool") || item.endsWith("_dye")
                || (item.endsWith("_ingot") && !item.equals("minecraft:netherite_ingot"));
    }

    private static String remainder(String item) {
        return switch (item) {
            case "minecraft:milk_bucket", "minecraft:water_bucket", "minecraft:lava_bucket",
                    "minecraft:powder_snow_bucket" -> "minecraft:bucket";
            case "minecraft:honey_bottle" -> "minecraft:glass_bottle";
            default -> null;
        };
    }
}
