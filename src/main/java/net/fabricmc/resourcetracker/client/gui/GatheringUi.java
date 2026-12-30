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
                && list.getRawItems().stream().noneMatch(item -> deficit(item) > 0);
    }

    public static Component summary(TrackingList list) {
        return status(list).heading();
    }

    record Status(Component heading, Component detail, boolean reviewMarks) {
        private Status(Component heading) { this(heading, Component.empty(), false); }
    }

    static Status status(TrackingList list) {
        if (list.items.isEmpty()) return new Status(Component.translatable("gui.resourcetracker.edit.empty_list"));
        if (!list.rawPlanValid) return new Status(raw(list.rawDiagnostics.isEmpty() ? "loading" : "unavailable"));
        var goals = list.items.stream().filter(TrackedItem::isValid).toList();
        if (goals.isEmpty()) return new Status(raw("unavailable"));
        var pending = goals.stream().filter(item -> !item.isCompleted()).toList();
        if (pending.isEmpty()) {
            return new Status(raw(goals.stream().anyMatch(item -> deficit(item) > 0) ? "goals_marked" : "goals_done"));
        }
        if (list.getRawItems().stream().anyMatch(item -> !item.isCompleted())) {
            return new Status(withMethods(list, raw("to_gather")));
        }
        if (list.getRawItems().stream().anyMatch(item -> deficit(item) > 0)) {
            return new Status(raw("marked"), raw("marked_detail"), true);
        }
        var heading = raw("materials_ready").copy();
        Component detail = raw("ready_detail");
        if (pending.size() == 1) {
            var goal = pending.getFirst();
            heading.append(" · ").append(goal.getDisplayName() + " × " + goal.remaining());
            detail = raw("ready_stock", goal.getDisplayName(), goal.cachedCount, goal.targetCount);
        }
        return new Status(withMethods(list, heading), detail, false);
    }

    private static Component withMethods(TrackingList list, Component status) {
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

    static int deficit(TrackedItem item) { return Math.max(0, item.targetCount - item.cachedCount); }

    static Component accounted(TrackedItem item) {
        return raw("accounted", Math.min(item.cachedCount, item.targetCount), item.targetCount);
    }

    static Component quantityDetails(TrackedItem item) {
        return accounted(item).copy().append(" · ").append(raw("deficit", deficit(item)));
    }

    static List<Component> usageDetails(TrackingList list, TrackedItem item) {
        var uses = CraftingRuntime.plan(list).uses().getOrDefault(item.itemId, List.of());
        Map<RecipeIndex.Recipe, Long> routes = new LinkedHashMap<>();
        uses.forEach(use -> routes.putIfAbsent(use.recipe(), use.plannedOutput()));
        return routes.entrySet().stream().<Component>map(entry -> {
            RecipeIndex.Recipe route = entry.getKey();
            String kind = route.kind().startsWith("crafting_") ? "crafting" : route.kind();
            return raw("used_for", name(route.output()) + " × " + entry.getValue()).copy().append(" · ")
                    .append(raw("method", recipe("method." + kind)));
        }).toList();
    }

    static Component details(TrackingList list, TrackedItem item) {
        var text = quantityDetails(item).copy();
        usageDetails(list, item).stream().limit(4).forEach(line -> text.append("\n").append(line));
        materialNotes(list, item).forEach(line -> text.append("\n").append(line));
        return text;
    }

    static List<Component> materialNotes(TrackingList list, TrackedItem item) {
        List<Component> notes = new ArrayList<>();
        if (item instanceof CraftingRuntime.MaterialGroup group) {
            String names = group.members.stream().limit(6).map(GatheringUi::name).collect(Collectors.joining(", "));
            notes.add(raw("alternatives", names + (group.members.size() > 6 ? " …" : "")));
        }
        var uses = CraftingRuntime.plan(list).uses().getOrDefault(item.itemId, List.of());
        if (uses.stream().anyMatch(use -> cooking(use.recipe().kind()))) notes.add(raw("auto_smelt_hint"));
        return notes;
    }

    record Action(Component label, Runnable apply, Component tooltip) {
        private Action(Component label, Runnable apply) { this(label, apply, label); }
    }

    static void choices(Screen parent, TrackingList list, TrackedItem item) {
        open(new MaterialDetailsScreen(parent, list, item));
    }

    /** Walk back through the selected routes only. A sand row can lead to glass and then panes. */
    static List<Action> actions(Screen parent, TrackingList list, TrackedItem item) {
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
                    String selected = RecipeOptionsScreen.selectedIngredient(list, slot);
                    Component material = selected == null ? recipe("general") : Component.literal(name(selected));
                    if (use.recipe().ingredients().stream().filter(ingredient -> ingredient.options().size() > 1).count() > 1) {
                        material = recipe("ingredient", use.recipe().ingredients().indexOf(slot) + 1, material);
                    }
                    Component label = raw("ingredient_choice", name(output), material);
                    actions.putIfAbsent(slot.key(), new Action(label,
                            () -> RecipeOptionsScreen.chooseIngredient(parent, list, use.recipe(), slot, label),
                            label.copy().append("\n").append(raw("ingredient_pins_recipe"))));
                }
                outputs.add(output);
                pending.addLast(output);
            }
        }
        if (!(item instanceof CraftingRuntime.MaterialGroup)) outputs.add(item.itemId);
        for (String output : outputs) {
            var recipes = CraftingRuntime.index().recipesFor(output);
            if (recipes.isEmpty()) continue;
            Component setting = list.terminalItems.contains(output) ? recipe("collect_ready")
                    : recipe(list.recipeChoices.containsKey(output) ? "pinned" : "automatic");
            actions.put("recipe:" + output, new Action(raw("recipe_choice", name(output), setting),
                    () -> chooseRecipe(parent, list, output, recipes)));
        }
        return List.copyOf(actions.values());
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
