package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.client.render.HudRenderCache;
import net.fabricmc.resourcetracker.client.render.HudRenderModel;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.model.HudLayout;
import net.fabricmc.resourcetracker.model.HudPlacement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.HumanoidArm;

import java.util.ArrayList;
import java.util.List;

/** Keeps placement and hit testing in the same coordinates as the in-game HUD. */
final class HudMoveLayout {
    static final int PANEL_HEIGHT = 30;
    static final int DONE_WIDTH = 58;
    private static final int MARGIN = 2;

    private final List<Card> cards = new ArrayList<>();
    private final List<Zone> zones = new ArrayList<>();
    private int width;
    private int height;
    private Panel panel;
    private Drag drag;
    private DragPreview preview;

    void resize(int width, int height) {
        this.width = width;
        this.height = height;
        panel = null;
        drag = null;
        preview = null;
    }

    void refresh(Font font, int mouseX, int mouseY) {
        cards.clear();
        preview = null;
        for (TrackerConfig.TrackingList list : TrackerConfig.INSTANCE.lists) {
            if (!list.isVisible) continue;
            if (drag != null && drag.start.list == list) {
                Coordinates requested = requestedPosition(mouseX, mouseY);
                Card result = resolve(list, font, requested.x, requested.y);
                Card start = drag.start;
                HudPlacement heldPlacement = start.model.placement(start.placement.x() + mouseX - drag.mouseX,
                        start.placement.y() + mouseY - drag.mouseY, start.placement.scale(), width, height);
                Card held = new Card(list, start.model, heldPlacement);
                preview = new DragPreview(held, result);
                cards.add(held);
            } else {
                cards.add(resolve(list, font, list.x, list.y));
            }
        }
        if (preview == null) drag = null;
    }

    boolean beginDrag(Font font, int mouseX, int mouseY) {
        refresh(font, mouseX, mouseY);
        Card card = hoveredCard(mouseX, mouseY);
        if (card == null) return false;
        drag = new Drag(card, mouseX, mouseY);
        return true;
    }

    boolean endDrag(int mouseX, int mouseY) {
        if (drag == null) return false;
        TrackerConfig.TrackingList list = drag.start.list;
        Coordinates requested = requestedPosition(mouseX, mouseY);
        drag = null;
        if (list.isVisible && TrackerConfig.INSTANCE.lists.contains(list)
                && (list.x != requested.x || list.y != requested.y)) {
            list.x = requested.x;
            list.y = requested.y;
            TrackerConfig.saveAllActiveContextLists();
        }
        return true;
    }

    private Coordinates requestedPosition(int mouseX, int mouseY) {
        Card start = drag.start;
        // Preserve the saved coordinate on an untouched axis, even if it is currently clamped.
        int x = requestedAxis(start.list.x, start.placement.x(), mouseX - drag.mouseX, width);
        int y = requestedAxis(start.list.y, start.placement.y(), mouseY - drag.mouseY, height);
        return new Coordinates(x, y);
    }

    private static int requestedAxis(int saved, float placed, int delta, int size) {
        if (delta == 0) return saved;
        return Math.max(0, Math.min(size - 1, Math.round(placed + delta)));
    }

    private Card resolve(TrackerConfig.TrackingList list, Font font, int x, int y) {
        HudRenderCache.Resolved result = HudRenderCache.resolve(list, font, width, height, x, y);
        return new Card(list, result.model(), result.placement());
    }

    Card hoveredCard(int mouseX, int mouseY) {
        if (panel != null && panel.contains(mouseX, mouseY)) return null;
        for (int i = cards.size() - 1; i >= 0; i--) {
            Card card = cards.get(i);
            if (card.placement.contains(mouseX, mouseY)) return card;
        }
        return null;
    }

    Card overlappingCard(Card target) {
        Bounds bounds = target.bounds();
        for (int i = cards.size() - 1; i >= 0; i--) {
            Card other = cards.get(i);
            if (other.list != target.list && bounds.overlaps(other.bounds())) return other;
        }
        return null;
    }

    /** The vanilla HUD regions use GUI-scale coordinates. */
    void updateZones(Minecraft client, boolean hiddenHud) {
        zones.clear();
        if (client == null || client.player == null || hiddenHud) return;

        int centerX = width / 2;
        int centerY = height / 2;
        if (!client.player.isSpectator()) {
            int left = centerX - 92;
            int right = centerX + 92;
            if (!client.player.getOffhandItem().isEmpty()) {
                if (client.player.getMainArm() == HumanoidArm.RIGHT) left -= 29;
                else right += 29;
            }
            addZone("hotbar", left, height - 23, right, height);
            if (client.gameMode != null && client.gameMode.canHurtPlayer()) {
                int heartRows = (int) Math.ceil((client.player.getMaxHealth() + client.player.getAbsorptionAmount()) / 20);
                int rowSpacing = Math.max(10 - (heartRows - 2), 3);
                int extraHeight = Math.max(0, heartRows - 1) * rowSpacing;
                if (client.player.getArmorValue() > 0) extraHeight += 10;
                addZone("survival", centerX - 91, height - 40 - extraHeight, centerX + 91, height - 23);
            }
        }
        if (client.options.getCameraType().isFirstPerson()) {
            addZone("crosshair", centerX - 8, centerY - 8, centerX + 7, centerY + 7);
        }
    }

    private void addZone(String kind, int left, int top, int right, int bottom) {
        zones.add(new Zone(kind, Math.max(0, left), Math.max(0, top), Math.min(width, right), Math.min(height, bottom)));
    }

    Warning warning(Card hovered) {
        if (preview != null) return warningFor(preview.result);
        if (hovered != null) {
            Warning hit = warningFor(hovered);
            if (hit != null) return hit;
        }
        for (int i = cards.size() - 1; i >= 0; i--) {
            Warning hit = warningFor(cards.get(i));
            if (hit != null) return hit;
        }
        return null;
    }

    private Warning warningFor(Card target) {
        Bounds bounds = target.bounds();
        List<Zone> hits = zones.stream().filter(zone -> bounds.overlaps(zone.bounds())).toList();
        Card other = overlappingCard(target);
        return hits.isEmpty() && other == null ? null : new Warning(target, hits, other);
    }

    /** Prefer an empty corner, then use space above or below a card or drop outline. */
    Panel fitPanel(int desiredWidth) {
        int panelWidth = Math.min(desiredWidth, width - 2 * MARGIN);
        int rightX = width - MARGIN - panelWidth;
        int bottomY = height - MARGIN - PANEL_HEIGHT;
        Panel best = new Panel(rightX, bottomY, panelWidth);
        double bestCost = panelCost(best);
        if (panel != null) {
            Panel previous = new Panel(Math.min(panel.left, rightX), panel.top, panelWidth);
            double cost = panelCost(previous);
            if (cost <= bestCost) {
                best = previous;
                bestCost = cost;
            }
        }
        if (bestCost == 0) return panel = best;

        List<Integer> rows = new ArrayList<>();
        rows.add(bottomY);
        rows.add(height - 48 - PANEL_HEIGHT);
        rows.add(MARGIN);
        for (Card card : cards) addPanelRows(rows, card.bounds());
        if (preview != null) addPanelRows(rows, preview.result.bounds());
        for (int y : rows) {
            if (y < MARGIN || y > bottomY) continue;
            for (int x : new int[]{rightX, MARGIN}) {
                Panel candidate = new Panel(x, y, panelWidth);
                double cost = panelCost(candidate);
                if (cost == 0) return panel = candidate;
                if (cost < bestCost) {
                    best = candidate;
                    bestCost = cost;
                }
            }
        }
        return panel = best;
    }

    private static void addPanelRows(List<Integer> rows, Bounds bounds) {
        rows.add((int) Math.floor(bounds.top) - PANEL_HEIGHT - MARGIN);
        rows.add((int) Math.ceil(bounds.bottom) + MARGIN);
    }

    private double panelCost(Panel candidate) {
        double cost = 0;
        for (Zone zone : zones) cost += 10 * candidate.intersection(zone.bounds());
        for (Card card : cards) {
            Bounds bounds = card.bounds();
            double headerBottom = Math.min(bounds.bottom, bounds.top + HudLayout.HEADER_HEIGHT * card.placement.scale());
            Bounds header = new Bounds(bounds.left, bounds.top, bounds.right, headerBottom);
            cost += 10 * candidate.intersection(header);
            cost += (preview != null && card == preview.held ? 10 : 1) * candidate.intersection(bounds);
        }
        if (preview != null) cost += 10 * candidate.intersection(preview.result.bounds());
        return cost;
    }

    List<Card> cards() { return cards; }
    DragPreview preview() { return preview; }

    private record Drag(Card start, int mouseX, int mouseY) {}
    private record Coordinates(int x, int y) {}
    record DragPreview(Card held, Card result) {
        String description(boolean showOutline) {
            HudRenderModel model = result.model;
            String scale = Math.round(result.placement.scale() * 100) + "%";
            if (model.rows.isEmpty()) return result.list.name + " · " + scale;
            String grid = model.columns + " × " + model.itemsPerColumn;
            return showOutline ? Component.translatable("gui.resourcetracker.move.after_drop", grid, scale).getString()
                    : result.list.name + " · " + grid + " · " + scale;
        }
    }
    record Warning(Card target, List<Zone> zones, Card other) {}

    record Card(TrackerConfig.TrackingList list, HudRenderModel model, HudPlacement placement) {
        Bounds bounds() {
            double scale = placement.scale();
            return new Bounds(placement.x() + model.backgroundMinX * scale,
                    placement.y() + model.backgroundMinY * scale,
                    placement.x() + model.backgroundMaxX * scale, placement.y() + model.backgroundMaxY * scale);
        }
    }

    record Zone(String kind, int left, int top, int right, int bottom) {
        Bounds bounds() { return new Bounds(left, top, right, bottom); }
    }

    record Bounds(double left, double top, double right, double bottom) {
        boolean overlaps(Bounds other) {
            return left < other.right && other.left < right && top < other.bottom && other.top < bottom;
        }
    }

    record Panel(int left, int top, int width) {
        int right() { return left + width; }
        int bottom() { return top + PANEL_HEIGHT; }

        boolean contains(int x, int y) {
            return x >= left && x < right() && y >= top && y < bottom();
        }

        double intersection(Bounds bounds) {
            return Math.max(0, Math.min(right(), bounds.right) - Math.max(left, bounds.left))
                    * Math.max(0, Math.min(bottom(), bounds.bottom) - Math.max(top, bounds.top));
        }
    }
}
