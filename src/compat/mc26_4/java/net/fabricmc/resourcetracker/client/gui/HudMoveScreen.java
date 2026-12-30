package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.client.ResourceTrackerClient;
import net.fabricmc.resourcetracker.client.render.HudRenderModel;
import net.fabricmc.resourcetracker.client.render.HudRenderer;
import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.model.HudPlacement;
import net.fabricmc.resourcetracker.util.RenderUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.StringJoiner;

/** Screen for repositioning HUD lists by dragging their rendered cards. */
public class HudMoveScreen extends EditorInputScreen {
    private static final String MOVE_KEY = "gui.resourcetracker.move.";
    private static final int CARD_EDGE = (UiTheme.BORDER & 0x00FFFFFF) | 0x90000000;

    private final Screen parent;
    private final HudMoveLayout layout = new HudMoveLayout();
    private TrackerButton done;

    public HudMoveScreen(Screen parent) {
        super(Component.translatable(MOVE_KEY + "title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        clearWidgets();
        layout.resize(width, height);
        done = addRenderableWidget(TrackerButton.builder(Component.translatable("gui.resourcetracker.done"), b -> onClose())
                .bounds(0, 0, HudMoveLayout.DONE_WIDTH, 20).primary().build());
    }

    @Override
    protected boolean drawEditorBackground(BackgroundFill fill) {
        fill.draw(0, 0, width, height, 0x38000000);
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        int mouseX = context.mouseX(), mouseY = context.mouseY();
        layout.refresh(font, mouseX, mouseY);
        layout.updateZones(minecraft, minecraft.gui.hud.isHidden());
        HudMoveLayout.DragPreview preview = layout.preview();
        HudMoveLayout.Card held = preview == null ? null : preview.held();
        HudMoveLayout.Card hovered = held == null ? layout.hoveredCard(mouseX, mouseY) : null;
        HudMoveLayout.Warning warning = layout.warning(hovered);

        for (HudMoveLayout.Card card : layout.cards()) {
            if (card == held) continue;
            int edge = card == hovered ? UiTheme.TEXT : CARD_EDGE;
            if (held == null && warning != null && card == warning.target()) edge = UiTheme.DANGER;
            drawCard(context, card, edge, false);
        }
        if (held != null) {
            VersionCompat.nextGuiLayer(context);
            drawCard(context, held, UiTheme.ACCENT, layout.overlappingCard(held) != null);
        }
        boolean showDropOutline = preview != null && !held.bounds().equals(preview.result().bounds());
        if (showDropOutline || warning != null) {
            VersionCompat.nextGuiLayer(context);
            if (warning != null) {
                for (HudMoveLayout.Zone zone : warning.zones()) {
                    outline(context, zone.left(), zone.top(), zone.right(), zone.bottom(), UiTheme.DANGER);
                }
            }
            if (showDropOutline) drawDropOutline(context, preview.result().bounds());
        }

        VersionCompat.nextGuiLayer(context);
        drawControls(context, preview, warning, showDropOutline, mouseX, mouseY);
        super.extractRenderState(context);
    }

    private void drawCard(GuiGraphicsExtractor context, HudMoveLayout.Card card, int edge, boolean opaqueBacking) {
        HudPlacement placement = card.placement();
        HudRenderModel model = card.model();
        VersionCompat.push(context);
        VersionCompat.translate(context, placement.x(), placement.y());
        VersionCompat.scale(context, placement.scale(), placement.scale());
        if (opaqueBacking) {
            context.fill(model.backgroundMinX, model.backgroundMinY, model.backgroundMaxX, model.backgroundMaxY,
                    UiTheme.WINDOW);
            VersionCompat.nextGuiLayer(context);
        }
        HudRenderer.render(context, font, model);
        outline(context, model.backgroundMinX - 1, model.backgroundMinY - 1,
                model.backgroundMaxX + 1, model.backgroundMaxY + 1, edge);
        VersionCompat.pop(context);
    }

    private static void drawDropOutline(GuiGraphicsExtractor context, HudMoveLayout.Bounds bounds) {
        int left = (int) Math.floor(bounds.left()), top = (int) Math.floor(bounds.top());
        int right = (int) Math.ceil(bounds.right()), bottom = (int) Math.ceil(bounds.bottom());
        outline(context, left, top, right, bottom, UiTheme.WINDOW);
        for (int x = left; x < right; x += 8) {
            int end = Math.min(x + 5, right);
            context.fill(x, top, end, top + 1, UiTheme.TEXT);
            context.fill(x, bottom - 1, end, bottom, UiTheme.TEXT);
        }
        for (int y = top + 1; y < bottom - 1; y += 8) {
            int end = Math.min(y + 5, bottom - 1);
            context.fill(left, y, left + 1, end, UiTheme.TEXT);
            context.fill(right - 1, y, right, end, UiTheme.TEXT);
        }
    }

    private void drawControls(GuiGraphicsExtractor context, HudMoveLayout.DragPreview preview, HudMoveLayout.Warning warning,
                              boolean showDropOutline, int mouseX, int mouseY) {
        String hint = warningHint(warning);
        String detail = "";
        if (preview != null) {
            detail = preview.description(showDropOutline);
        } else if (warning != null) {
            detail = Component.translatable(MOVE_KEY + "overlap_hint", warning.target().list().name).getString();
        }

        int padding = HudMoveLayout.DONE_WIDTH + 18;
        int desiredWidth = Math.max(font.width(hint), Math.min(font.width(detail), 220)) + padding;
        HudMoveLayout.Panel panel = layout.fitPanel(desiredWidth);
        done.setX(panel.right() - HudMoveLayout.DONE_WIDTH - 5);
        done.setY(panel.top() + 5);

        context.fill(panel.left(), panel.top(), panel.right(), panel.bottom(), UiTheme.PANEL);
        outline(context, panel.left(), panel.top(), panel.right(), panel.bottom(), UiTheme.BORDER);
        int textWidth = Math.max(1, panel.width() - padding);
        context.text(font, RenderUtils.shortenText(font, hint, textWidth), panel.left() + 6,
                panel.top() + (detail.isEmpty() ? 11 : 5), warning == null ? UiTheme.TEXT : UiTheme.DANGER);
        if (!detail.isEmpty()) {
            context.text(font, RenderUtils.shortenText(font, detail, textWidth),
                    panel.left() + 6, panel.top() + 16, UiTheme.MUTED);
        }
        if (font.width(hint) > textWidth && panel.contains(mouseX, mouseY)) {
            VersionCompat.setTooltip(context, font, Component.literal(hint), mouseX, mouseY);
        }
    }

    private static String warningHint(HudMoveLayout.Warning warning) {
        if (warning == null) return Component.translatable(MOVE_KEY + "drag_hint").getString();
        if (warning.zones().isEmpty()) return Component.translatable(MOVE_KEY + "overlap").getString();
        StringJoiner names = new StringJoiner(", ");
        for (HudMoveLayout.Zone zone : warning.zones()) {
            names.add(Component.translatable(MOVE_KEY + zone.kind()).getString());
        }
        if (warning.other() != null) names.add(Component.translatable(MOVE_KEY + "card").getString());
        return Component.translatable(MOVE_KEY + "obstructs", names.toString()).getString();
    }

    private static void outline(GuiGraphicsExtractor context, int left, int top, int right, int bottom, int color) {
        context.fill(left, top, right, top + 1, color);
        context.fill(left, bottom - 1, right, bottom, color);
        context.fill(left, top + 1, left + 1, bottom - 1, color);
        context.fill(right - 1, top + 1, right, bottom - 1, color);
    }

    @Override
    protected boolean editorLeftClicked(double x, double y) {
        return layout.beginDrag(font, (int) x, (int) y);
    }

    @Override
    protected boolean editorLeftReleased(double x, double y) {
        return layout.endDrag((int) x, (int) y);
    }

    @Override
    public void onClose() {
        TrackerConfig.saveAllActiveContextLists();
        ResourceTrackerClient.invalidateTargetItemCache();
        if (minecraft != null) VersionCompat.setScreen(minecraft, parent);
    }
}
