package net.fabricmc.resourcetracker.crafting;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

final class RecipeEfficiency {
    private RecipeEfficiency() { }

    static RecipeIndex.Recipe choose(List<RecipeIndex.Recipe> choices, long demand,
                                     Function<RecipeIndex.Ingredient, List<String>> effectiveOptions,
                                     ToDoubleFunction<RecipeIndex.Recipe> stockCoverage) {
        if (choices.size() == 1) return choices.getFirst();
        List<RecipeIndex.Recipe> candidates = choices.stream().anyMatch(RecipeEfficiency::stonecutting)
                ? economicalCandidates(choices, demand, effectiveOptions) : choices;
        RecipeIndex.Recipe best = candidates.getFirst();
        if (candidates.size() == 1) return best;
        double bestCoverage = stockCoverage.applyAsDouble(best);
        for (int i = 1; i < candidates.size(); i++) {
            RecipeIndex.Recipe candidate = candidates.get(i);
            double coverage = stockCoverage.applyAsDouble(candidate);
            if (coverage > bestCoverage) {
                best = candidate;
                bestCoverage = coverage;
            }
        }
        return best;
    }

    private static List<RecipeIndex.Recipe> economicalCandidates(
            List<RecipeIndex.Recipe> choices, long demand,
            Function<RecipeIndex.Ingredient, List<String>> effectiveOptions) {
        Map<String, Cost> costs = new LinkedHashMap<>();
        Map<List<String>, Cost> preferred = new HashMap<>();
        for (RecipeIndex.Recipe recipe : choices) {
            if (!stonecutting(recipe) && !standardCrafting(recipe)) continue;
            Cost cost = singleInputCost(recipe, demand, effectiveOptions);
            if (cost == null) continue;
            costs.put(recipe.id(), cost);
            if (stonecutting(recipe)) preferred.merge(cost.options(), cost, RecipeEfficiency::cheaper);
        }
        for (Cost cost : costs.values()) {
            preferred.computeIfPresent(cost.options(), (options, best) -> cheaper(best, cost));
        }
        // Substitute the economical route at the group's original position. Recipes using
        // different materials still compete by stock coverage with the existing order on ties.
        Set<RecipeIndex.Recipe> candidates = new LinkedHashSet<>();
        for (RecipeIndex.Recipe recipe : choices) {
            Cost cost = costs.get(recipe.id());
            Cost best = cost == null ? null : preferred.get(cost.options());
            candidates.add(best == null ? recipe : best.recipe());
        }
        return List.copyOf(candidates);
    }

    private static Cost singleInputCost(RecipeIndex.Recipe recipe, long demand,
                                        Function<RecipeIndex.Ingredient, List<String>> effectiveOptions) {
        List<String> options = effectiveOptions.apply(recipe.ingredients().getFirst());
        long perBatch = 0;
        boolean overflow = false;
        for (RecipeIndex.Ingredient ingredient : recipe.ingredients()) {
            // A seed is returned in the output, so its cost differs from consumable inputs.
            if (ingredient.options().size() == 1 && ingredient.options().getFirst().equals(recipe.output())) return null;
            if (!options.equals(effectiveOptions.apply(ingredient))) return null;
            if (ingredient.count() > Long.MAX_VALUE - perBatch) overflow = true;
            else perBatch += ingredient.count();
        }
        long batches = 1 + (demand - 1) / recipe.outputCount();
        if (overflow || batches > Long.MAX_VALUE / perBatch || batches > Long.MAX_VALUE / recipe.outputCount()) {
            return new Cost(recipe, options, 0);
        }
        return new Cost(recipe, options, batches * perBatch);
    }

    private static Cost cheaper(Cost first, Cost second) {
        if (second.required() > 0 && (first.required() == 0 || second.required() < first.required())) return second;
        return first;
    }

    private static boolean stonecutting(RecipeIndex.Recipe recipe) {
        return recipe.kind().equals("stonecutting");
    }

    private static boolean standardCrafting(RecipeIndex.Recipe recipe) {
        return recipe.kind().equals("crafting_shaped") || recipe.kind().equals("crafting_shapeless");
    }

    /** Zero denotes a total input or output quantity beyond the planner's range. */
    private record Cost(RecipeIndex.Recipe recipe, List<String> options, long required) { }
}
