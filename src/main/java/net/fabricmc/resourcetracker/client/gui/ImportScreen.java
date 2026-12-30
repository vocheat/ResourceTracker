package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.resourcetracker.client.ResourceTrackerClient;
import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.importing.ImportResult;
import net.fabricmc.resourcetracker.importing.ImportService;
import net.fabricmc.resourcetracker.util.RenderUtils;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

/** A file browser and explicit preview/accept step; opening a file never changes a list. */
public final class ImportScreen extends PagedDataScreen {
    private static final ExecutorService READER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "ResourceTracker import");
        thread.setDaemon(true);
        return thread;
    });
    private static final Comparator<FileEntry> FILE_ORDER = Comparator.comparing(FileEntry::folder).reversed()
            .thenComparing(FileEntry::lowerName).thenComparing(entry -> entry.path().getFileName().toString());
    private Path directory = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
    private String pathText = directory.toString();
    private String query = "";
    private BrowserIssue issue;
    private ImportResult preview;
    private Future<?> pending;
    private OpenTarget pendingTarget;
    private Path cachedDirectory;
    private List<FileEntry> cachedEntries = List.of();
    private long request;
    private EditBox pathField;
    private EditBox fileSearch;
    private boolean focusPath;
    private FileEntry restoreEntry;
    private boolean browserNeedsRefresh;
    private final ResourceViewState previewView = new ResourceViewState();
    private String previewName = "";
    private OpenTarget previewOrigin;
    private EditBox materialSearch;
    private EditBox nameField;
    private int browserPage;

    private record FileEntry(Path path, boolean folder, String lowerName) { }
    private record DirectoryScan(Path directory, List<FileEntry> entries, String error) { }
    private record OpenTarget(Path path, FileEntry entry, boolean manual) { }
    private record OpenResult(DirectoryScan destination, ImportResult preview, DirectoryScan refreshed, BrowserIssue issue) { }
    private record BrowserIssue(Component message, String detail) { }

    public ImportScreen(net.minecraft.client.gui.screens.Screen parent) {
        super(parent, Component.translatable("gui.resourcetracker.import.title"));
    }

    @Override
    protected void init() {
        if (preview != null) {
            buildPreview();
            return;
        }
        boolean pathFocused = focusPath || pathField != null && pathField.isFocused();
        boolean searchFocused = fileSearch != null && fileSearch.isFocused();
        int pathCursor = cursorFor(pathField, pathText);
        int searchCursor = cursorFor(fileSearch, query);
        focusPath = false;
        browserNeedsRefresh = false;
        layout(134);
        showPanel();
        pathField = new EditBox(font, left, 30, contentWidth - 64, 18,
                Component.translatable("gui.resourcetracker.import.path"));
        pathField.setMaxLength(32767);
        pathField.setValue(pathText);
        pathField.setCursorPosition(pathCursor);
        pathField.setHighlightPos(pathCursor);
        pathField.setResponder(value -> {
            pathText = value;
            browserInputChanged();
        });
        addRenderableWidget(pathField);
        button(Component.translatable("gui.resourcetracker.import.open"), left + contentWidth - 58, 29, 58,
                b -> openPath());
        int quickWidth = (contentWidth - 12) / 3;
        button(Component.literal("schematics"), left, 54, quickWidth,
                b -> openFolder(FabricLoader.getInstance().getGameDir().resolve("schematics")));
        button(Component.literal("config/litematica"), left + quickWidth + 6, 54, quickWidth,
                b -> openFolder(FabricLoader.getInstance().getConfigDir().resolve("litematica")));
        button(Component.translatable("gui.resourcetracker.import.our_lists"), left + (quickWidth + 6) * 2, 54,
                contentWidth - (quickWidth + 6) * 2, b -> openFolder(TrackerConfig.getListsRootDir()));
        button(Component.translatable("gui.resourcetracker.import.up"), left, 79, 48, b -> {
            if (directory.getParent() != null) openFolder(directory.getParent());
        });
        fileSearch = new EditBox(font, left + 54, 80, contentWidth - 54, 18,
                Component.translatable("gui.resourcetracker.edit.search"));
        fileSearch.setValue(query);
        fileSearch.setCursorPosition(searchCursor);
        fileSearch.setHighlightPos(searchCursor);
        fileSearch.setResponder(value -> {
            query = value;
            page = 0;
            browserInputChanged();
            browserNeedsRefresh = true;
        });
        addRenderableWidget(fileSearch);
        if (pathFocused) setFocused(pathField);
        else if (searchFocused) setFocused(fileSearch);

        String path = directory.toString();
        if (font.width(path) > contentWidth && directory.getFileName() != null) {
            path = "…" + directory.getFileSystem().getSeparator() + directory.getFileName();
        }
        label(Component.literal(RenderUtils.shortenText(font, path, contentWidth)), left, 102, contentWidth)
                .setTooltip(Tooltip.create(Component.literal(directory.toString())));
        if (pending == null && !directory.equals(cachedDirectory)) scanDirectory();
        if (issue != null) showIssue(issue, 116);
        else if (pending != null) label(Component.translatable("gui.resourcetracker.import.reading"), left, 116, contentWidth);
        if (pending == null) buildFiles();
        button(Component.translatable("gui.cancel"), left + contentWidth - 90, height - 26, 90, b -> onClose());
    }

    private static int cursorFor(EditBox field, String value) {
        return field != null && value.equals(field.getValue()) ? field.getCursorPosition() : value.length();
    }

    private void browserInputChanged() {
        restoreEntry = null;
        if (pendingTarget != null) {
            cancelRead();
            browserNeedsRefresh = true;
        }
        if (issue != null) {
            issue = null;
            browserNeedsRefresh = true;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (preview == null && browserNeedsRefresh) init();
    }

    @Override
    protected boolean editorKeyPressed(int keyCode) {
        if (preview == null && pathField != null && pathField.isFocused()
                && (keyCode == 257 || keyCode == 335)) {
            openPath();
            return true;
        }
        return super.editorKeyPressed(keyCode);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return pending == null && super.mouseScrolled(x, y, horizontal, vertical);
    }

    private void showIssue(BrowserIssue problem, int y) {
        String full = problem.message().getString();
        var field = label(Component.literal(RenderUtils.shortenText(font, full, contentWidth)), left, y, contentWidth);
        field.setTextColorUneditable(UiTheme.DANGER);
        String detail = problem.detail();
        field.setTooltip(detail != null && !detail.isBlank() ? Tooltip.create(problem.message().copy().append("\n").append(detail))
                : font.width(full) > contentWidth ? Tooltip.create(problem.message()) : null);
    }

    private void buildFiles() {
        String filter = query.toLowerCase(Locale.ROOT);
        List<FileEntry> entries = cachedEntries.stream().filter(entry -> entry.lowerName().contains(filter)).toList();
        int focusedIndex = -1;
        if (restoreEntry != null && !entries.isEmpty()) {
            focusedIndex = Collections.binarySearch(entries, restoreEntry, FILE_ORDER);
            if (focusedIndex < 0) focusedIndex = Math.min(-focusedIndex - 1, entries.size() - 1);
            if (!restoreEntry.folder() && entries.get(focusedIndex).folder()) focusedIndex = -1;
            if (focusedIndex >= 0) page = focusedIndex / pageSize;
        }
        if (restoreEntry != null && focusedIndex < 0) setFocused(fileSearch);
        restoreEntry = null;
        pagination(entries.size());
        for (int i = page * pageSize; i < Math.min(entries.size(), (page + 1) * pageSize); i++) {
            FileEntry entry = entries.get(i);
            String name = (entry.folder() ? "[+] " : "") + entry.path().getFileName();
            var row = button(Component.literal(name), left, rowTop + (i % pageSize) * 24, contentWidth,
                    b -> open(new OpenTarget(entry.path(), entry, false)));
            if (i == focusedIndex) setFocused(row);
        }
        if (entries.isEmpty()) label(Component.translatable("gui.resourcetracker.edit.no_results"), left, rowTop, contentWidth);
    }

    private static boolean supported(String name) {
        return name.endsWith(".litematic") || name.endsWith(".json") || name.endsWith(".txt");
    }

    private void scanDirectory() {
        long token = ++request;
        Path target = directory;
        var client = minecraft;
        pending = READER.submit(() -> {
            DirectoryScan result = readDirectory(target);
            if (client != null && result != null) client.execute(() -> completeScan(token, result));
        });
    }

    private static DirectoryScan readDirectory(Path target) {
        List<FileEntry> entries = new ArrayList<>();
        try (Stream<Path> paths = Files.list(target)) {
            Iterator<Path> iterator = paths.iterator();
            while (iterator.hasNext()) {
                if (Thread.currentThread().isInterrupted()) return null;
                Path path = iterator.next();
                boolean folder = Files.isDirectory(path);
                String lowerName = path.getFileName().toString().toLowerCase(Locale.ROOT);
                if (folder || supported(lowerName) && Files.isRegularFile(path)) entries.add(new FileEntry(path, folder, lowerName));
            }
            if (Thread.currentThread().isInterrupted()) return null;
            entries.sort(FILE_ORDER);
            return new DirectoryScan(target, List.copyOf(entries), null);
        } catch (IOException | UncheckedIOException | SecurityException ex) {
            return new DirectoryScan(target, List.of(), detail(ex));
        }
    }

    private void completeScan(long token, DirectoryScan result) {
        if (!currentRequest(token) || !directory.equals(result.directory())) return;
        pending = null;
        cache(result);
        if (issue == null && result.error() != null) {
            issue = issue("folder_unavailable", result.error(), displayName(directory));
        }
        init();
    }

    private void cache(DirectoryScan result) {
        cachedDirectory = result.directory();
        cachedEntries = result.entries();
    }

    private void openPath() {
        try {
            if (pathText.isEmpty()) throw new InvalidPathException(pathText, "Empty path");
            Path target = Path.of(pathText).toAbsolutePath().normalize();
            if (pendingTarget != null && pendingTarget.manual() && target.equals(pendingTarget.path())) return;
            open(new OpenTarget(target, null, true));
        } catch (InvalidPathException ex) {
            cancelRead();
            restoreEntry = null;
            focusPath = true;
            issue = issue("path_invalid", detail(ex));
            init();
        }
    }

    private void openFolder(Path path) {
        open(new OpenTarget(path.toAbsolutePath().normalize(), null, false));
    }

    private void open(OpenTarget target) {
        cancelRead();
        issue = null;
        restoreEntry = null;
        focusPath = target.manual();
        pendingTarget = target;
        long token = request;
        var client = minecraft;
        Path browserDirectory = directory;
        pending = READER.submit(() -> {
            OpenResult result = readTarget(target, browserDirectory);
            if (client != null && result != null) client.execute(() -> completeOpen(token, target, result));
        });
        init();
    }

    private static OpenResult readTarget(OpenTarget target, Path browserDirectory) {
        Path path = target.path();
        boolean folder = !target.manual() && (target.entry() == null || target.entry().folder());
        boolean unknownPath = target.manual();
        BrowserIssue problem;
        try {
            if (target.manual()) {
                folder = Files.isDirectory(path);
                if (!folder && !Files.isRegularFile(path)) {
                    return new OpenResult(null, null, null, issue("path_unavailable", null));
                }
                unknownPath = false;
            }
            if (!folder) return new OpenResult(null, ImportService.read(path), null, null);
            DirectoryScan destination = readDirectory(path);
            if (destination == null) return null;
            if (destination.error() == null) return new OpenResult(destination, null, null, null);
            problem = issue("folder_unavailable", destination.error(), displayName(path));
        } catch (Exception ex) {
            problem = unknownPath ? issue("path_unavailable", detail(ex))
                    : issue(folder ? "folder_unavailable" : "file_unavailable", detail(ex), displayName(path));
        }
        if (Thread.currentThread().isInterrupted()) return null;
        DirectoryScan refreshed = target.entry() == null ? null : readDirectory(browserDirectory);
        return new OpenResult(null, null, refreshed, problem);
    }

    private void completeOpen(long token, OpenTarget target, OpenResult result) {
        if (!currentRequest(token)) return;
        pending = null;
        pendingTarget = null;
        issue = result.issue();
        if (result.destination() != null) {
            directory = result.destination().directory();
            cache(result.destination());
            pathText = directory.toString();
            query = "";
            page = 0;
        } else if (result.preview() != null) {
            browserPage = page;
            page = 0;
            previewView.query = "";
            previewView.page = 0;
            preview = result.preview();
            previewName = preview.name();
            previewOrigin = target;
        } else {
            if (result.refreshed() != null) cache(result.refreshed());
            restoreBrowserFocus(target);
        }
        init();
    }

    private boolean currentRequest(long token) {
        return token == request && minecraft != null && VersionCompat.currentScreen(minecraft) == this;
    }

    private static BrowserIssue issue(String key, String detail, Object... arguments) {
        return new BrowserIssue(Component.translatable("gui.resourcetracker.import." + key, arguments), detail);
    }

    private static String detail(Exception ex) {
        return ex.getMessage() == null ? ex.toString() : ex.getMessage();
    }

    private static String displayName(Path path) {
        return path.getFileName() == null ? path.toString() : path.getFileName().toString();
    }

    private void restoreBrowserFocus(OpenTarget target) {
        focusPath = target.manual();
        restoreEntry = target.entry();
    }

    private void backToFiles() {
        preview = null;
        materialSearch = null;
        nameField = null;
        page = browserPage;
        restoreBrowserFocus(previewOrigin);
        previewOrigin = null;
        scanDirectory();
        init();
    }

    private void buildPreview() {
        boolean naming = nameField != null && nameField.isFocused();
        int nameCursor = nameField == null ? previewName.length() : nameField.getCursorPosition();
        boolean searching = materialSearch != null && materialSearch.isFocused();
        int cursor = materialSearch == null ? previewView.query.length() : materialSearch.getCursorPosition();
        boolean hasError = !preview.canImport() && !preview.diagnostics().isEmpty();
        layout(hasError ? 124 : 108, Component.translatable("gui.resourcetracker.draft.title"));
        showPanel();
        EditBox name = new EditBox(font, left, 30, contentWidth, 20,
                Component.translatable("gui.resourcetracker.edit.list_name"));
        name.setMaxLength(120);
        name.setValue(previewName);
        addRenderableWidget(name);
        nameField = name;
        name.setCursorPosition(Math.min(nameCursor, previewName.length()));
        Component source = Component.translatable("gui.resourcetracker.draft.file_source",
                preview.source().getFileName(), preview.materials().size());
        Component backFiles = Component.translatable("gui.resourcetracker.import.back_files");
        int backWidth = font.width(backFiles) + 12;
        var sourceDetails = Component.literal(preview.source().toString()).append("\n").append(source);
        Component diagnostic = preview.diagnostics().isEmpty() ? null
                : DiagnosticText.of(hasError ? preview.diagnostics().getLast() : preview.diagnostics().getFirst());
        if (diagnostic != null) sourceDetails.append("\n").append(diagnostic);
        label(source, left, 58, contentWidth - backWidth - 6)
                .setTooltip(Tooltip.create(sourceDetails));
        button(backFiles, left + contentWidth - backWidth, 54, backWidth, b -> backToFiles());
        int notesWidth = preview.diagnostics().isEmpty() ? 0 : 94;
        materialSearch = DraftMaterialsTable.search(this, previewView, left, 80,
                contentWidth - (notesWidth == 0 ? 0 : notesWidth + 6), () -> {
                    if (minecraft != null) minecraft.execute(() -> { init(); setFocused(materialSearch); });
                });
        materialSearch.setCursorPosition(Math.min(cursor, previewView.query.length()));
        if (searching) setFocused(materialSearch);
        if (notesWidth > 0) button(Component.translatable("gui.resourcetracker.draft.notes", preview.diagnostics().size()),
                left + contentWidth - notesWidth, 80, notesWidth,
                b -> { if (minecraft != null) VersionCompat.setScreen(minecraft, new NotesScreen(this,
                        Component.translatable("gui.resourcetracker.draft.notes", preview.diagnostics().size()),
                        preview.diagnostics().stream().map(DiagnosticText::of).toList())); });
        if (hasError) showIssue(new BrowserIssue(diagnostic, null), 106);
        List<TrackerConfig.TrackedItem> materials = preview.materials().entrySet().stream()
                .map(entry -> new TrackerConfig.TrackedItem(entry.getKey(), entry.getValue())).toList();
        DraftMaterialsTable.rows(this, materials, previewView, contentWidth,
                DraftMaterialsTable.Capability.READ_ONLY,
                item -> Component.literal(item.getDisplayName() + " × " + item.targetCount), item -> {});
        int half = (contentWidth - 6) / 2;
        var accept = button(Component.translatable("gui.resourcetracker.import.accept"), left, height - 26, half, b -> accept());
        accept.active = preview.canImport() && TrackerConfig.hasActiveContext() && !TrackerConfig.isGlobalWriteBlocked() && !previewName.isBlank();
        name.setResponder(value -> {
            previewName = value;
            accept.active = preview.canImport() && TrackerConfig.hasActiveContext() && !TrackerConfig.isGlobalWriteBlocked() && !previewName.isBlank();
        });
        button(Component.translatable("gui.cancel"), left + half + 6, height - 26, contentWidth - half - 6, b -> onClose());
        if (naming) setFocused(nameField);
    }

    private void accept() {
        if (preview == null || !preview.canImport() || previewName.isBlank() || !TrackerConfig.hasActiveContext()
                || TrackerConfig.isGlobalWriteBlocked() || minecraft == null) return;
        TrackerConfig.TrackingList created = TrackerConfig.createList(previewName.trim());
        preview.materials().forEach((id, count) -> created.items.add(new TrackerConfig.TrackedItem(id, count)));
        created.isVisible = true;
        TrackerConfig.INSTANCE.lists.add(created);
        TrackerConfig.saveList(created);
        ResourceTrackerClient.invalidateTargetItemCache();
        VersionCompat.setScreen(minecraft, new EditScreen(parent, created));
    }

    private void cancelRead() {
        request++;
        if (pending != null) pending.cancel(true);
        pending = null;
        pendingTarget = null;
    }

    @Override
    public void onClose() {
        cancelRead();
        super.onClose();
    }

    @Override
    public void removed() {
        cancelRead();
        super.removed();
    }
}
