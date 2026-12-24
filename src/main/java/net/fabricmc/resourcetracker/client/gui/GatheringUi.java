package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.client.ResourceTrackerClient;
import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.fabricmc.resourcetracker.config.TrackerConfig.TrackedItem;
import net.fabricmc.resourcetracker.config.TrackerConfig.TrackingList;
import net.fabricmc.resourcetracker.config.TrackerHistory;
import net.fabricmc.resourcetracker.crafting.CraftingPlan;
import net.fabricmc.resourcetracker.crafting.CraftingRuntime;
import net.fabricmc.resourcetracker.crafting.RecipeIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Presentation of the tick's single shared plan. Never samples the player's inventory. */
public final class GatheringUi {
    private GatheringUi() { }

    private static Component raw(String key, Object... args) {
        return Component.translatable("gui.resourcetracker.raw." + key, args);
    }

    private static Component recipe(String key, Object... args) {
        return Component.translatable("gui.resourcetracker.recipe." + key, args);
    }

    private static String name(String id) { return new TrackedItem(id, 1).getDisplayName(); }

    /** Manual material annotations must never be reported as craftable stock. */
    public static boolean ready(TrackingList list) {
        return list.rawPlanValid && list.items.stream().anyMatch(item -> item.isValid() && !item.isCompleted())
                && list.getRawItems().stream().allMatch(item -> item.cachedCount >= item.targetCount);
    }

    public static Component summary(TrackingList list) {
        if (list.items.isEmpty()) return Component.translatable("gui.resourcetracker.edit.empty_list");
        if (!list.rawPlanValid) return raw(list.rawDiagnostics.isEmpty() ? "loading" : "unavailable");
        var pending = list.items.stream().filter(item -> item.isValid() && !item.isCompleted()).toList();
        if (pending.isEmpty()) return Component.translatable("gui.resourcetracker.overlay.done");
        Component status;
        if (list.getRawItems().stream().anyMatch(item -> !item.isCompleted())) status = raw("to_gather");
        else if (!ready(list)) return raw("marked");
        else if (pending.size() == 1) {
            var goal = pending.getFirst();
            status = raw("ready_one", goal.getDisplayName(), goal.remaining());
        } else status = raw("ready");
        var methods = CraftingRuntime.plan(list).methods();
        var result = status.copy();
        if (methods.stream().anyMatch(GatheringUi::cooking)) result.append(" · ").append(recipe("method.smelting"));
        if (methods.contains("stonecutting")) result.append(" · ").append(recipe("method.stonecutting"));
        return result;
    }

    private static boolean cooking(String kind) {
        return switch (kind) {
            case "smelting", "blasting", "smoking", "campfire_cooking" -> true;
            default -> false;
        };
    }

    static boolean matches(TrackedItem item, String filter) {
        if (filter.isEmpty() || item.itemId.toLowerCase(Locale.ROOT).contains(filter)
                || item.getDisplayName().toLowerCase(Locale.ROOT).contains(filter)) return true;
        return item instanceof CraftingRuntime.MaterialGroup group && group.members.stream()
                .anyMatch(id -> name(id).toLowerCase(Locale.ROOT).contains(filter));
    }

    static Component details(TrackingList list, TrackedItem item) {
        List<String> lines = new ArrayList<>();
        if (item instanceof CraftingRuntime.MaterialGroup group) {
            String names = group.members.stream().limit(6).map(GatheringUi::name).collect(Collectors.joining(", "));
            lines.add(raw("alternatives", names + (group.members.size() > 6 ? " …" : "")).getString());
        }
        var uses = CraftingRuntime.plan(list).uses().getOrDefault(item.itemId, List.of());
        uses.stream().map(CraftingPlan.Use::recipe).distinct().limit(4).forEach(route -> {
            String kind = route.kind().startsWith("crafting_") ? "crafting" : route.kind();
            lines.add(raw("used_for", name(route.output())).getString() + " · "
                    + raw("method", recipe("method." + kind)).getString());
        });
        if (uses.stream().anyMatch(use -> cooking(use.recipe().kind()))) lines.add(raw("auto_smelt_hint").getString());
        return Component.literal(String.join("\n", lines));
    }

    private record Action(Component label, Runnable apply) { }

    /** Walk back through the selected routes only. A sand row can lead to glass and then panes. */
    static void choices(Screen parent, TrackingList list, TrackedItem item) {
        var plan = CraftingRuntime.plan(list);
        Map<String, Action> actions = new LinkedHashMap<>();
        Set<String> outputs = new LinkedHashSet<>();
        Set<String> visited = new HashSet<>();
        ArrayDeque<String> pending = new ArrayDeque<>();
        pending.add(item.itemId);
        while (!pending.isEmpty()) {
            String id = pending.removeFirst();
            if (!visited.add(id)) continue;
            for (var use : plan.uses().getOrDefault(id, List.of())) {
                var slot = use.ingredient();
                String output = use.recipe().output();
                if (slot.options().size() > 1) {
                    String material = id.equals(item.itemId) ? item.getDisplayName() : name(id);
                    actions.putIfAbsent(slot.key(), new Action(
                            raw("replace", material).copy().append(" · ").append(name(output)),
                            () -> chooseIngredient(parent, list, use)));
                }
                outputs.add(output);
                pending.addLast(output);
            }
        }
        if (!(item instanceof CraftingRuntime.MaterialGroup)) outputs.add(item.itemId);
        for (String output : outputs) {
            var recipes = CraftingRuntime.index().recipesFor(output);
            if (recipes.isEmpty()) continue;
            actions.put("recipe:" + output, new Action(recipe("select", name(output)),
                    () -> chooseRecipe(parent, list, output, recipes)));
        }
        if (actions.isEmpty()) {
            open(new RecipeOptionsScreen(parent, list, item.itemId));
        } else if (actions.size() == 1) {
            actions.values().iterator().next().apply().run();
        } else {
            open(ChoiceScreen.actions(parent, raw("row_hint").copy().append(" · ").append(item.getDisplayName()),
                    List.copyOf(actions.values()), Action::label, action -> action.apply().run()));
        }
    }

    private static void chooseIngredient(Screen parent, TrackingList list, CraftingPlan.Use use) {
        var slot = use.ingredient();
        List<String> values = new ArrayList<>();
        values.add(null);
        slot.options().stream().filter(VersionCompat::isValidItemId).forEach(values::add);
        open(new ChoiceScreen<>(parent, raw("used_for", name(use.recipe().output())), values,
                list.ingredientChoices.get(slot.key()),
                id -> id == null ? raw("any") : Component.literal(name(id)),
                id -> RecipeOptionsScreen.setIngredient(list, use.recipe(), slot, id)));
    }

    private static void chooseRecipe(Screen parent, TrackingList list, String output, List<RecipeIndex.Recipe> recipes) {
        List<String> values = new ArrayList<>(List.of("", "ready"));
        Map<String, Component> labels = new LinkedHashMap<>();
        labels.put("", recipe("automatic"));
        labels.put("ready", recipe("collect_ready"));
        for (var route : recipes) {
            values.add(route.id());
            labels.put(route.id(), RecipeOptionsScreen.recipeDescription(list, route));
        }
        String selected = list.terminalItems.contains(output) ? "ready" : list.recipeChoices.getOrDefault(output, "");
        open(new ChoiceScreen<>(parent, recipe("select", name(output)), values, selected, labels::get, choice -> {
            if (choice.equals(selected)) return;
            TrackerHistory.record(list);
            if (choice.equals("ready")) list.terminalItems.add(output);
            else {
                list.terminalItems.remove(output);
                if (choice.isEmpty()) list.recipeChoices.remove(output);
                else list.recipeChoices.put(output, choice);
            }
            ResourceTrackerClient.invalidateTargetItemCache();
        }));
    }

    private static void open(Screen screen) { VersionCompat.setScreen(Minecraft.getInstance(), screen); }
}
