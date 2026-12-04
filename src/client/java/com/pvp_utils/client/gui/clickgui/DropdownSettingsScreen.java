package com.pvp_utils.client.gui.clickgui;

import com.pvp_utils.Config;
import com.pvp_utils.client.ModuleKeybindManager;
import com.pvp_utils.client.gui.clickgui.pages.AddServerPage;
import com.pvp_utils.client.gui.clickgui.pages.BasePage;
import com.pvp_utils.client.gui.clickgui.pages.ThemePage;
import com.pvp_utils.client.gui.clickgui.theme.AccentColors;
import com.pvp_utils.client.gui.clickgui.theme.ClickGuiThemeColors;
import com.pvp_utils.client.gui.clickgui.widget.SettingButton;
import com.pvp_utils.client.gui.clickgui.widget.SettingModule;
import com.pvp_utils.client.gui.clickgui.widget.SettingTextBox;
import com.pvp_utils.client.plugin.PluginDirectory;
import com.pvp_utils.client.plugin.PluginManager;
import com.pvp_utils.client.render.chroma.ChromaDraw;
import com.pvp_utils.client.render.chroma.ChromaGraphics;
import com.pvp_utils.client.render.chroma.effects.ChromaShadow;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PaintStrokeCap;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.PathBuilder;
import io.github.humbleui.skija.PathDirection;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class DropdownSettingsScreen extends NewSettingsScreen {
    private static final float HEADER_H = 30f;
    private static final float DETAIL_HEADER_H = 40f;
    private static final float TOOLBAR_H = 44f;
    private static final float TOOLBAR_BUTTON_SIZE = 32f;
    private static final float TOOLBAR_BUTTON_GAP = 6f;
    private static final float TOOLBAR_SIDE_PADDING = 12f;
    private static final float GAP = 8f;
    private static final float MARGIN = 12f;
    private static final float MAX_PANEL_W = 180f;
    private static final float MIN_TOOLBAR_W = 262f;
    private static final float PANEL_OPEN_DURATION = 0.42f;
    private static final float PANEL_OPEN_STAGGER = 0.045f;
    private static final float DETAIL_BACKGROUND_ZOOM = 0.94f;
    private static final String[] NAMES_ZH = {"战斗", "视觉", "工具", "优化", "其他"};
    private static final String[] NAMES_EN = {"Combat", "Render", "Tools", "Optimize", "Misc"};
    private static final String[] ICONS = {"\uE903", "\uE901", "\uE026", "\uE121", "\uE900"};
    private final Screen parent;
    private final List<Panel> panels = new ArrayList<>();
    private final List<ToolbarButton> buttons = new ArrayList<>();
    private String query = "";
    private final SettingTextBox search = new SettingTextBox(() -> query, this::setQuery, 128) {
        @Override public float getWidth() { return searchWidth; }
        @Override public float getHeight() { return 32f; }
        @Override protected float getCornerRadius() { return 16f; }
        @Override protected float getTextInset() { return 29f; }
        @Override protected String getPlaceholderText() { return UiText.t("搜索", "Search"); }
    };
    private final SettingButton pluginDirectory = new SettingButton(
            () -> UiText.t("打开目录", "Open Directory"), PluginDirectory::open);
    private final SettingButton refreshPlugins = new SettingButton(
            () -> UiText.t("刷新列表", "Refresh"), () -> PluginManager.INSTANCE.refresh());
    private Panel detail;
    private SettingModule standaloneDetail;
    private SettingModule.FlyoutExit standaloneExit;
    private boolean standaloneClosing;
    private float detailOpenProgress;
    private boolean detailClosing;
    private Panel draggingPanel;
    private Panel activePanel;
    private SettingModule activeModule;
    private boolean draggingScrollbar;
    private float scrollbarGrab;
    private float dragX;
    private float dragY;
    private float uiWidth;
    private float uiHeight;
    private float toolbarX;
    private float toolbarWidth;
    private float scale = 1f;
    private float screenZoom = 0.88f;
    private float backgroundZoom = 1f;
    private float toolbarHeight;
    private float searchX;
    private float searchY;
    private float searchWidth = 220f;
    private float openProgress;
    private float panelOpenTime;
    private float slide;
    private long lastFrame;
    private int mouseX;
    private int mouseY;
    private boolean pendingFrame;
    private boolean closing;
    private boolean initialized;
    private boolean returningFromPluginScreen;

    public DropdownSettingsScreen(Screen parent) {
        super(parent);
        this.parent = parent;
        for (int i = 0; i < NAMES_ZH.length; i++) panels.add(new Panel(i, pages.get(i)));
    }

    @Override
    protected void init() {
        super.init();
        lastFrame = 0L;
        if (!initialized) {
            openProgress = 0f;
            screenZoom = 0.88f;
            closing = false;
            initialized = true;
        }
        configureLayout();
    }

    private void configureLayout() {
        float guiScale = minecraft == null ? 1f : (float) minecraft.getWindow().getGuiScale();
        scale = Math.max(0.01f, Math.min(1.5f / Math.max(1f, guiScale),
                Math.min(width / 650f, height / 420f)));
        uiWidth = width / scale;
        uiHeight = height / scale;
        toolbarHeight = TOOLBAR_H;
        toolbarWidth = Math.min(uiWidth - MARGIN * 2f, Math.max(uiWidth * 0.20f, MIN_TOOLBAR_W));
        toolbarX = (uiWidth - toolbarWidth) * 0.5f;
        int columns = panels.size();
        float panelWidth = Math.min(MAX_PANEL_W, (uiWidth - MARGIN * 2f - GAP * (columns - 1)) / columns);
        float top = MARGIN + toolbarHeight + GAP;
        float panelLimit = Math.max(HEADER_H + 36f, uiHeight - top - 30f - HEADER_H);
        float startX = (uiWidth - panelWidth * columns - GAP * (columns - 1)) * 0.5f;
        for (Panel panel : panels) {
            panel.width = panelWidth;
            panel.x = startX + panel.index * (panelWidth + GAP);
            panel.y = top;
            panel.limit = panelLimit;
        }
        restorePanelLayout();
        for (Panel panel : panels) clampPanel(panel);
        buttons.clear();
        float right = toolbarX + toolbarWidth - TOOLBAR_SIDE_PADDING;
        float buttonY = MARGIN + (toolbarHeight - TOOLBAR_BUTTON_SIZE) * 0.5f;
        for (Action action : new Action[]{Action.CLOSE, Action.RESET, Action.PLUGINS, Action.THEME}) {
            float buttonWidth = TOOLBAR_BUTTON_SIZE;
            right -= buttonWidth;
            buttons.add(new ToolbarButton(action, right, buttonY, buttonWidth));
            right -= TOOLBAR_BUTTON_GAP;
        }
        searchX = toolbarX + TOOLBAR_SIDE_PADDING;
        searchY = buttonY;
        searchWidth = Math.max(80f, right - searchX - 6f);
        positionDetail();
    }

    private void clampPanel(Panel panel) {
        float top = MARGIN + toolbarHeight + GAP;
        panel.x = Math.clamp(panel.x, MARGIN, Math.max(MARGIN, uiWidth - panel.width - MARGIN));
        panel.y = Math.clamp(panel.y, top, Math.max(top, uiHeight - HEADER_H - 42f));
    }

    private void restorePanelLayout() {
        if (Config.clickGuiDropdownLayout == null || Config.clickGuiDropdownLayout.isBlank()) return;
        for (String entry : Config.clickGuiDropdownLayout.split(";")) {
            String[] values = entry.split(",");
            if (values.length != 4) continue;
            try {
                int index = Integer.parseInt(values[0]);
                float x = Float.parseFloat(values[1]);
                float y = Float.parseFloat(values[2]);
                if (!Float.isFinite(x) || !Float.isFinite(y)) continue;
                for (Panel panel : panels) {
                    if (panel.index != index) continue;
                    panel.x = Math.clamp(x, 0f, 1f) * uiWidth;
                    panel.y = Math.clamp(y, 0f, 1f) * uiHeight;
                    panel.collapsed = Boolean.parseBoolean(values[3]);
                    panel.expansion = panel.collapsed ? 0f : 1f;
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private void savePanelLayout() {
        StringBuilder layout = new StringBuilder();
        for (Panel panel : panels) {
            if (!layout.isEmpty()) layout.append(';');
            layout.append(String.format(Locale.ROOT, "%d,%.5f,%.5f,%b", panel.index,
                    panel.x / uiWidth, panel.y / uiHeight, panel.collapsed));
        }
        Config.clickGuiDropdownLayout = layout.toString();
        Config.save();
    }

    private void setQuery(String value) {
        query = value;
        for (Panel panel : panels) panel.scroll = panel.targetScroll = 0f;
        if (detail != null) detail.scroll = detail.targetScroll = 0f;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        pendingFrame = true;
    }

    @Override
    public void renderChroma(Canvas canvas) {
        if (!pendingFrame || minecraft == null || minecraft.screen != this) return;
        pendingFrame = false;
        long now = System.nanoTime();
        float dt = lastFrame == 0L ? 0.016f : Math.clamp((now - lastFrame) / 1_000_000_000f, 0f, 0.1f);
        lastFrame = now;
        if (!closing) panelOpenTime = Math.min(PANEL_OPEN_DURATION + PANEL_OPEN_STAGGER * (NAMES_ZH.length - 1),
                panelOpenTime + dt);
        openProgress = Math.clamp(openProgress + (closing ? -dt : dt) / 0.18f, 0f, 1f);
        if (closing && openProgress <= 0f) {
            minecraft.setScreen(parent);
            return;
        }
        float alpha = 1f - (float) Math.pow(1f - openProgress, 3f);
        screenZoom = 0.88f + 0.12f * alpha;
        slide = -12f * (1f - alpha);
        if (standaloneDetail != null) {
            standaloneDetail.update(dt);
            if (standaloneClosing && (standaloneExit == null || !standaloneExit.update(dt))) {
                finishStandaloneSettings();
            }
        }
        if (detail != null) {
            float step = dt / 0.7f;
            if (detailClosing) {
                detailOpenProgress = Math.max(0f, detailOpenProgress - step * 1.6f);
                if (detailOpenProgress <= 0f) finishDetail();
            } else {
                detailOpenProgress = Math.min(1f, detailOpenProgress + step);
            }
        }
        float[] screenPointer = screenPointer(mouseX, mouseY);
        float mx = screenPointer[0];
        float my = screenPointer[1];
        if (standaloneDetail != null) {
            float[] pointer = standalonePointer(mouseX, mouseY);
            mx = pointer[0];
            my = pointer[1];
        } else if (detail != null) {
            float[] pointer = detailPointer(mouseX, mouseY);
            mx = pointer[0];
            my = pointer[1];
        }
        search.update(dt);
        float backgroundProgress = standaloneDetail != null ? standalonePageProgress()
                : detail != null ? detailPageProgress() : 0f;
        float backgroundAlpha = alpha * (1f - 0.32f * backgroundProgress);
        backgroundZoom = 1f - (1f - DETAIL_BACKGROUND_ZOOM) * backgroundProgress;
        if (backgroundAlpha > 0.001f) {
            for (Panel panel : panels) updateCategoryPanel(panel, dt);
        }
        if (detail != null) {
            detail.page.update(dt);
            pluginDirectory.update(dt);
            refreshPlugins.update(dt);
            measurePanel(detail, dt);
        }
        if (backgroundAlpha > 0.001f) {
            if (!closing && openProgress >= 1f
                    && panelOpenTime >= PANEL_OPEN_DURATION + PANEL_OPEN_STAGGER * (NAMES_ZH.length - 1)) {
                drawCombinedBackdrop(canvas, backgroundAlpha);
            } else {
                RRect bounds = toolbarSurfaceBounds();
                drawBackdrop(canvas, bounds.getLeft(), bounds.getTop(), bounds.getWidth(), bounds.getHeight(),
                        toolbarHeight * 0.5f, 1f, backgroundAlpha);
                for (Panel panel : panels) drawCategoryBackdrop(canvas, panel, backgroundAlpha);
            }
            int save = canvas.save();
            try {
                canvas.scale(scale, scale);
                canvas.translate(uiWidth * 0.5f, uiHeight * 0.5f);
                canvas.scale(screenZoom * backgroundZoom, screenZoom * backgroundZoom);
                canvas.translate(-uiWidth * 0.5f, -uiHeight * 0.5f);
                canvas.translate(0f, slide);
                ClickGuiThemeColors colors = ClickGuiThemeColors.current();
                float pointerX = detail == null && standaloneDetail == null && !closing ? mx : Float.NEGATIVE_INFINITY;
                drawToolbar(canvas, backgroundAlpha, pointerX, my, colors);
            } finally {
                canvas.restoreToCount(save);
            }
            Panel hovered = detail == null && standaloneDetail == null ? panelAt(mx, my) : null;
            for (Panel panel : panels) {
                PanelPose pose = categoryPose(panel);
                if (pose.opacity() <= 0.001f) continue;
                int panelSave = canvas.save();
                try {
                    canvas.scale(scale, scale);
                    canvas.translate(pose.x(), pose.y());
                    canvas.scale(pose.zoom(), pose.zoom());
                    canvas.translate(-panel.x, -panel.y);
                    drawPanel(canvas, panel, backgroundAlpha * pose.opacity(),
                            panel == hovered && !closing ? mx : Float.NEGATIVE_INFINITY, my,
                            ClickGuiThemeColors.current());
                } finally {
                    canvas.restoreToCount(panelSave);
                }
            }
        }
        if (detail != null) {
            float progress = detailPageProgress();
            float pageLift = 54f * (1f - progress);
            drawGuiBackdrop(canvas, detail.x, detail.y + pageLift / screenZoom,
                    detail.width, detail.height(), 12f, alpha * progress);
            int detailSave = canvas.save();
            try {
                canvas.scale(scale, scale);
                canvas.translate(uiWidth * 0.5f, uiHeight * 0.5f);
                canvas.scale(screenZoom, screenZoom);
                canvas.translate(-uiWidth * 0.5f, -uiHeight * 0.5f);
                canvas.translate(0f, slide + pageLift);
                drawPanel(canvas, detail, alpha * progress,
                        closing || detailClosing ? Float.NEGATIVE_INFINITY : mx, my,
                        ClickGuiThemeColors.current());
            } finally {
                canvas.restoreToCount(detailSave);
            }
        }
        if (standaloneDetail != null) {
            float[] bounds = standaloneBounds();
            float[] rect = standaloneClosing ? standaloneExit.rect(0f, 0f)
                    : standaloneDetail.flyoutMorphRect(bounds[0], bounds[1], bounds[2], bounds[3], 0f);
            float fade = standaloneClosing ? standaloneExit.alpha() : 1f;
            float radius = 9f + 3f * standalonePageProgress();
            drawGuiBackdrop(canvas, rect[0], rect[1], rect[2], rect[3], radius, alpha * fade);
            int settingsSave = canvas.save();
            try {
                canvas.scale(scale, scale);
                canvas.translate(uiWidth * 0.5f, uiHeight * 0.5f);
                canvas.scale(screenZoom, screenZoom);
                canvas.translate(-uiWidth * 0.5f, -uiHeight * 0.5f);
                canvas.translate(0f, slide);
                if (standaloneClosing) {
                    standaloneExit.draw(canvas, 0f, 0f, alpha);
                } else {
                    standaloneDetail.draw(canvas, bounds[0], bounds[1], bounds[2], bounds[3], 0f,
                            alpha, closing ? Float.NEGATIVE_INFINITY : mx, my);
                }
            } finally {
                canvas.restoreToCount(settingsSave);
            }
        }
    }

    private void updateCategoryPanel(Panel panel, float dt) {
        measurePanel(panel, dt);
        if (panel.expansion <= 0.001f) return;
        float top = panel.listTop();
        float bottom = Math.min(top + panel.listHeight(), panel.y + panel.headerHeight + panel.viewport * panel.expansion);
        for (ModuleRow row : panel.rows) {
            float y = top + 4f + row.offset - panel.scroll;
            if (y >= bottom) break;
            if (y + row.height > top && row.module != standaloneDetail) row.module.updateDropdown(dt);
        }
    }

    private void measurePanel(Panel panel, float dt) {
        float content = 0f;
        if (panel.page instanceof ThemePage theme) {
            panel.rows.clear();
            theme.prepareLayout(panel.width - 20f);
            if (theme.consumeScrollReset()) panel.scroll = panel.targetScroll = 0f;
            content = theme.getTotalHeight();
        } else {
            int rowIndex = 0;
            for (SettingModule module : panel.page.getModules()) {
                if (!module.isVisible() || !module.matchesSearch(query)) continue;
                float height = module.dropdownHeight(panel.width - 10f);
                if (rowIndex >= panel.rows.size()) {
                    panel.rows.add(new ModuleRow(module, content, height));
                } else {
                    ModuleRow row = panel.rows.get(rowIndex);
                    if (row.module != module || row.offset != content || row.height != height) {
                        panel.rows.set(rowIndex, new ModuleRow(module, content, height));
                    }
                }
                rowIndex++;
                content += height + 1f;
            }
            if (rowIndex < panel.rows.size()) panel.rows.subList(rowIndex, panel.rows.size()).clear();
        }
        panel.contentHeight = content;
        float available = Math.max(0f, Math.min(panel.limit, uiHeight - panel.y - panel.headerHeight - 26f));
        float contentPadding = panel.page instanceof ThemePage ? 16f : 10f;
        float listOffset = panel.index == 6 ? 40f : 0f;
        panel.viewport = panel == detail ? available
                : Math.min(Math.max(content + contentPadding + listOffset, 36f + listOffset), available);
        panel.expansion += ((panel.collapsed ? 0f : 1f) - panel.expansion) * Math.min(1f, dt * 10f);
        if (Math.abs(panel.expansion - (panel.collapsed ? 0f : 1f)) < 0.001f) panel.expansion = panel.collapsed ? 0f : 1f;
        panel.maxScroll = Math.max(0f, content + contentPadding - panel.listHeight());
        panel.targetScroll = Math.clamp(panel.targetScroll, 0f, panel.maxScroll);
        panel.scroll = Math.clamp(panel.scroll, 0f, panel.maxScroll);
        panel.scroll += (panel.targetScroll - panel.scroll) * Math.min(1f, dt * 18f);
        if (Math.abs(panel.targetScroll - panel.scroll) < 0.1f) panel.scroll = panel.targetScroll;
    }

    private void drawBackdrop(Canvas canvas, float x, float y, float width, float height) {
        drawBackdrop(canvas, x, y, width, height, 11f);
    }

    private void drawBackdrop(Canvas canvas, float x, float y, float width, float height, float radius) {
        drawBackdrop(canvas, x, y, width, height, radius, 1f);
    }

    private void drawBackdrop(Canvas canvas, float x, float y, float width, float height, float radius, float strength) {
        drawBackdrop(canvas, x, y, width, height, radius, strength,
                easeOutCubic(openProgress) * Math.clamp(strength, 0f, 1f));
    }

    private void drawBackdrop(Canvas canvas, float x, float y, float width, float height,
                              float radius, float strength, float opacity) {
        drawBackdropBounds(canvas, backgroundBounds(x, y, width, height, radius), strength, opacity);
    }

    private RRect backgroundBounds(float x, float y, float width, float height, float radius) {
        float zoom = screenZoom * backgroundZoom;
        float left = uiWidth * 0.5f + (x - uiWidth * 0.5f) * zoom;
        float top = uiHeight * 0.5f + (y + slide - uiHeight * 0.5f) * zoom;
        return RRect.makeXYWH(left * scale, top * scale, width * zoom * scale,
                height * zoom * scale, radius * zoom * scale);
    }

    private void drawGuiBackdrop(Canvas canvas, float x, float y, float width, float height, float radius, float opacity) {
        if (!Config.isClickGuiPanelBlurEnabled()) return;
        float left = uiWidth * 0.5f + (x - uiWidth * 0.5f) * screenZoom;
        float top = uiHeight * 0.5f + (y - uiHeight * 0.5f) * screenZoom + slide;
        RRect bounds = RRect.makeXYWH(left * scale, top * scale, width * screenZoom * scale,
                height * screenZoom * scale, radius * screenZoom * scale);
        ChromaGraphics.drawBlurredGuiBackdrop(canvas, bounds,
                Math.clamp(Config.skiaBlurStrength, 0f, 2f) * 10.5f, opacity);
    }

    private void drawBackdropBounds(Canvas canvas, RRect bounds, float strength, float opacity) {
        if (!Config.isClickGuiPanelBlurEnabled() || opacity <= 0.001f || strength <= 0.01f) return;
        if (opacity >= 1f) {
            ChromaGraphics.drawBlurredBackdrop(canvas, bounds, bounds.getLeft(), bounds.getTop(),
                    bounds.getWidth(), bounds.getHeight(), Math.clamp(Config.skiaBlurStrength, 0f, 2f) * 10.5f * strength);
            return;
        }
        try (Paint fade = new Paint().setAlphaf(opacity)) {
            int save = canvas.saveLayer(Rect.makeXYWH(bounds.getLeft(), bounds.getTop(),
                    bounds.getWidth(), bounds.getHeight()), fade);
            try {
                ChromaGraphics.drawBlurredBackdrop(canvas, bounds, bounds.getLeft(), bounds.getTop(),
                        bounds.getWidth(), bounds.getHeight(),
                        Math.clamp(Config.skiaBlurStrength, 0f, 2f) * 10.5f * strength);
            } finally {
                canvas.restoreToCount(save);
            }
        }
    }

    private void drawCombinedBackdrop(Canvas canvas, float opacity) {
        if (!Config.isClickGuiPanelBlurEnabled()) return;
        RRect toolbar = toolbarSurfaceBounds();
        RRect toolbarBounds = backgroundBounds(toolbar.getLeft(), toolbar.getTop(), toolbar.getWidth(),
                toolbar.getHeight(), toolbarHeight * 0.5f);
        float left = toolbarBounds.getLeft();
        float top = toolbarBounds.getTop();
        float right = left + toolbarBounds.getWidth();
        float bottom = top + toolbarBounds.getHeight();
        try (PathBuilder builder = new PathBuilder()) {
            builder.addRRect(toolbarBounds, PathDirection.CLOCKWISE);
            for (Panel panel : panels) {
                RRect bounds = backgroundBounds(panel.x, panel.y, panel.width, panel.height(), 11f);
                left = Math.min(left, bounds.getLeft());
                top = Math.min(top, bounds.getTop());
                right = Math.max(right, bounds.getLeft() + bounds.getWidth());
                bottom = Math.max(bottom, bounds.getTop() + bounds.getHeight());
                builder.addRRect(bounds, PathDirection.CLOCKWISE);
            }
            try (Path clip = builder.detach()) {
                ChromaGraphics.drawBlurredBackdrop(canvas, clip, left, top,
                         right - left, bottom - top,
                         Math.clamp(Config.skiaBlurStrength, 0f, 2f) * 10.5f, opacity);
            }
        }
    }

    private float categoryOpenProgress(Panel panel) {
        return Math.clamp((panelOpenTime - panel.index * PANEL_OPEN_STAGGER) / PANEL_OPEN_DURATION, 0f, 1f);
    }

    private PanelPose categoryPose(Panel panel) {
        float progress = easeOutCubic(categoryOpenProgress(panel));
        float zoom = 0.55f + 0.45f * progress;
        float centerX = uiWidth * (2f / 3f);
        float centerY = uiHeight * 0.5f;
        centerX += (panel.x + panel.width * 0.5f - centerX) * progress;
        centerY += (panel.y + panel.height() * 0.5f - centerY) * progress;
        float exitZoom = (closing ? screenZoom : 1f) * backgroundZoom;
        centerX = uiWidth * 0.5f + (centerX - uiWidth * 0.5f) * exitZoom;
        centerY = uiHeight * 0.5f + (centerY - uiHeight * 0.5f) * exitZoom
                + (closing ? slide : 0f) * exitZoom;
        zoom *= exitZoom;
        return new PanelPose(centerX - panel.width * zoom * 0.5f,
                centerY - panel.height() * zoom * 0.5f, zoom, progress);
    }

    private void drawCategoryBackdrop(Canvas canvas, Panel panel, float alpha) {
        PanelPose pose = categoryPose(panel);
        RRect bounds = RRect.makeXYWH(pose.x() * scale, pose.y() * scale,
                panel.width * pose.zoom() * scale, panel.height() * pose.zoom() * scale,
                11f * pose.zoom() * scale);
        drawBackdropBounds(canvas, bounds, 1f, alpha * pose.opacity());
    }

    private void drawSurface(Canvas canvas, float x, float y, float width, float height, float alpha, ClickGuiThemeColors colors) {
        drawSurface(canvas, x, y, width, height, alpha, colors, 11f);
    }

    private void drawSurface(Canvas canvas, float x, float y, float width, float height, float alpha,
                             ClickGuiThemeColors colors, float radius) {
        drawSurface(canvas, x, y, width, height, alpha, colors, radius, colors.window);
    }

    private void drawSurface(Canvas canvas, float x, float y, float width, float height, float alpha,
                             ClickGuiThemeColors colors, float radius, int surface) {
        drawSurface(canvas, x, y, width, height, alpha, colors, radius, surface, true);
    }

    private void drawSurface(Canvas canvas, float x, float y, float width, float height, float alpha,
                             ClickGuiThemeColors colors, float radius, int surface, boolean fill) {
        if (Config.clickGuiAppearance.shadow) ChromaShadow.drawRounded(canvas, x, y, width, height, radius,
                Config.clickGuiAppearance.shadowStrength * alpha, 0xA0000000);
        if (fill) ChromaDraw.rounded(canvas, x, y, width, height, radius,
                color(surface, ClickGuiThemeColors.panelBackgroundAlpha(alpha)));
        try (Paint border = new Paint().setAntiAlias(true).setMode(PaintMode.STROKE)
                .setStrokeWidth(0.8f).setColor(color(colors.border, alpha * 0.6f))) {
            canvas.drawRRect(RRect.makeXYWH(x, y, width, height, radius), border);
        }
    }

    private RRect toolbarSurfaceBounds() {
        float inset = TOOLBAR_SIDE_PADDING - (toolbarHeight - TOOLBAR_BUTTON_SIZE) * 0.5f;
        return RRect.makeXYWH(toolbarX + inset, MARGIN, toolbarWidth - inset * 2f,
                toolbarHeight, toolbarHeight * 0.5f);
    }

    private void drawToolbar(Canvas canvas, float alpha, float mx, float my, ClickGuiThemeColors colors) {
        RRect bounds = toolbarSurfaceBounds();
        drawSurface(canvas, bounds.getLeft(), bounds.getTop(), bounds.getWidth(), bounds.getHeight(),
                alpha, colors, toolbarHeight * 0.5f);
        search.draw(canvas, searchX, searchY, alpha);
        ChromaDraw.icon(canvas, "\uE8B6", searchX + 9f, searchY, TOOLBAR_BUTTON_SIZE,
                color(colors.mutedText, alpha), 14f, ChromaDraw.IconSet.MATERIAL_SYMBOLS);
        for (ToolbarButton button : buttons) {
            boolean hover = contains(mx, my, button.x, button.y, button.width, button.width);
            ChromaDraw.rounded(canvas, button.x, button.y, button.width, button.width, button.width * 0.5f,
                    color(hover ? colors.hoverBackground : colors.buttonBackground,
                            ClickGuiThemeColors.panelBackgroundAlpha(alpha)));
            String icon = switch (button.action) {
                case THEME -> "\uE3A9";
                case PLUGINS -> "\uE87B";
                case RESET -> "\uE042";
                case CLOSE -> "\uE5CD";
            };
            float iconWidth = ChromaDraw.iconWidth(icon, 14f, ChromaDraw.IconSet.MATERIAL_SYMBOLS);
            ChromaDraw.icon(canvas, icon, button.x + (button.width - iconWidth) * 0.5f, button.y,
                    button.width, color(hover ? colors.accent : colors.primaryText, alpha),
                    14f, ChromaDraw.IconSet.MATERIAL_SYMBOLS);
        }
    }

    private void drawPanel(Canvas canvas, Panel panel, float alpha, float mx, float my, ClickGuiThemeColors colors) {
        boolean page = panel == detail;
        float radius = page ? 12f : 11f;
        drawSurface(canvas, panel.x, panel.y, panel.width, panel.height(), alpha, colors, radius,
                page ? colors.content : colors.window);
        int save = canvas.save();
        try {
            canvas.clipRRect(RRect.makeXYWH(panel.x, panel.y, panel.width, panel.height(), radius), true);
            float titleX = panel.x + (page ? 16f : 9f);
            if (!page && panel.index >= 0 && panel.index < ICONS.length) {
                ChromaDraw.IconSet iconSet = panel.index == 2 || panel.index == 3
                        ? ChromaDraw.IconSet.MATERIAL_SYMBOLS : ChromaDraw.IconSet.PVP_CONTROLS;
                ChromaDraw.icon(canvas, ICONS[panel.index], titleX, panel.y, panel.headerHeight,
                        color(colors.accent, alpha), 13f, iconSet);
                titleX += 20f;
            }
            String title = page ? panel.page.getTitle() : UiText.t(NAMES_ZH[panel.index], NAMES_EN[panel.index]);
            float titleSize = page ? 13f : 10f;
            ChromaDraw.text(canvas, panel.titleText.fit(title, panel.width - (page ? 96f : 66f), titleSize), titleX,
                    panel.y, panel.headerHeight, color(colors.primaryText, alpha), titleSize);
            if (page) {
                float closeX = panel.x + panel.width - 12f - 18f;
                float closeY = panel.y + (panel.headerHeight - 18f) * 0.5f;
                boolean closeHover = contains(mx, my, closeX, closeY, 18f, 18f);
                if (closeHover) ChromaDraw.rounded(canvas, closeX, closeY, 18f, 18f, 5f,
                        color(colors.hoverBackground, ClickGuiThemeColors.panelBackgroundAlpha(alpha)));
                int closeColor = color(colors.secondaryText, alpha);
                ChromaDraw.line(canvas, closeX + 5f, closeY + 5f, closeX + 13f, closeY + 13f,
                        1.4f, closeColor, PaintStrokeCap.ROUND);
                ChromaDraw.line(canvas, closeX + 13f, closeY + 5f, closeX + 5f, closeY + 13f,
                        1.4f, closeColor, PaintStrokeCap.ROUND);
            } else {
                String count = Integer.toString(panel.rows.size());
                ChromaDraw.text(canvas, count, panel.x + panel.width - 34f, panel.y, panel.headerHeight,
                        color(colors.secondaryText, alpha), 8f);
                ChromaDraw.icon(canvas, panel.collapsed ? "\uE5CE" : "\uE5CF",
                        panel.x + panel.width - 23f, panel.y, panel.headerHeight,
                        color(colors.secondaryText, alpha), 12f, ChromaDraw.IconSet.MATERIAL_SYMBOLS);
            }
            if (panel.expansion <= 0.001f) return;
            int bodySave = canvas.save();
            try {
                canvas.clipRect(Rect.makeXYWH(panel.x + 4f, panel.y + panel.headerHeight,
                        panel.width - 8f, panel.viewport * panel.expansion));
                if (panel.page instanceof ThemePage theme) {
                    theme.draw(canvas, panel.x + 10f, panel.y + panel.headerHeight + 8f, panel.width - 20f,
                            panel.viewport - 16f, alpha, panel.scroll, mx, my);
                } else {
                    if (panel.index == 6) {
                        pluginDirectory.draw(canvas, panel.x + 12f, panel.y + panel.headerHeight + 8f, alpha);
                        refreshPlugins.draw(canvas, panel.x + 24f + pluginDirectory.getWidth(),
                                panel.y + panel.headerHeight + 8f, alpha);
                    }
                    drawModules(canvas, panel, alpha, mx, my, colors);
                }
                drawScrollbar(canvas, panel, alpha, colors);
            } finally {
                canvas.restoreToCount(bodySave);
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private void drawModules(Canvas canvas, Panel panel, float alpha, float mx, float my, ClickGuiThemeColors colors) {
        float top = panel.listTop();
        float bottom = Math.min(top + panel.listHeight(), panel.y + panel.headerHeight + panel.viewport * panel.expansion);
        int save = canvas.save();
        try {
            canvas.clipRect(Rect.makeXYWH(panel.x + 4f, top, panel.width - 8f, Math.max(0f, panel.listHeight())));
            if (panel.rows.isEmpty()) ChromaDraw.text(canvas, UiText.t("暂无匹配模块", "No matching modules"),
                    panel.x + 11f, top + 10f, 24f, color(colors.secondaryText, alpha), 9f);
            for (ModuleRow row : panel.rows) {
                float y = top + 4f + row.offset - panel.scroll;
                if (y >= bottom) break;
                if (y + row.height <= top || row.module == standaloneDetail) continue;
                float pointerX = my >= top && my <= bottom ? mx : Float.NEGATIVE_INFINITY;
                row.module.drawDropdown(canvas, panel.x + 5f, y, panel.width - 10f, alpha, pointerX, my);
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private void drawScrollbar(Canvas canvas, Panel panel, float alpha, ClickGuiThemeColors colors) {
        if (panel.maxScroll <= 0f || panel.listHeight() <= 0f) return;
        float track = panel.listHeight() - 8f;
        float thumb = Math.min(track, Math.max(18f, track * panel.listHeight() / panel.scrollContentHeight()));
        float top = panel.listTop() + 4f + (track - thumb) * panel.scroll / panel.maxScroll;
        ChromaDraw.rounded(canvas, panel.x + panel.width - 4f, top, 2f, thumb, 1f,
                color(colors.scrollbarThumb, alpha * 0.8f));
    }

    private void openDetail(int index) {
        finishStandaloneSettings();
        releaseInteraction();
        SettingTextBox.clearFocus();
        boolean fresh = detail == null;
        detail = new Panel(index, pages.get(index));
        detail.headerHeight = DETAIL_HEADER_H;
        detailClosing = false;
        if (fresh) detailOpenProgress = 0f;
        positionDetail();
        measurePanel(detail, 0f);
    }

    private void positionDetail() {
        if (detail == null) return;
        detail.width = Math.min(580f, uiWidth - MARGIN * 2f);
        float height = Math.min(540f, uiHeight - 58f);
        detail.x = (uiWidth - detail.width) * 0.5f;
        detail.y = Math.max(MARGIN, (uiHeight - height) * 0.5f);
        detail.limit = Math.max(0f, height - DETAIL_HEADER_H);
    }

    private void closeDetail() {
        if (detail == null || detailClosing) return;
        detailClosing = true;
        releaseInteraction();
        SettingTextBox.clearFocus();
    }

    private void finishDetail() {
        detail = null;
        detailClosing = false;
        detailOpenProgress = 0f;
        releaseInteraction();
        SettingTextBox.clearFocus();
    }

    private float detailPageProgress() {
        return detailClosing ? easeInCubic(detailOpenProgress) : easeOutCubic(detailOpenProgress);
    }

    private float standalonePageProgress() {
        if (standaloneDetail == null) return 0f;
        float progress = standaloneClosing && standaloneExit != null
                ? standaloneExit.progress() : standaloneDetail.getFlyoutProgress();
        return SettingModule.cubicBezierEase(progress);
    }

    private float detailLift() {
        return 54f * (1f - detailPageProgress());
    }

    private void openStandaloneSettings(SettingModule module, float x, float y, float width) {
        finishStandaloneSettings();
        finishDetail();
        releaseInteraction();
        SettingTextBox.clearFocus();
        module.resetFlyout();
        module.setFlyoutSource(x, y, width, SettingModule.DROPDOWN_HEADER_H);
        module.setFlyoutOpen(true);
        standaloneDetail = module;
        standaloneExit = null;
        standaloneClosing = false;
    }

    private void closeStandaloneSettings() {
        if (standaloneDetail == null || standaloneClosing) return;
        float[] bounds = standaloneBounds();
        standaloneExit = standaloneDetail.captureFlyoutExit(0f, 0f,
                bounds[0], bounds[1], bounds[2], bounds[3], 0f);
        standaloneDetail.setFlyoutOpen(false);
        if (standaloneExit == null) {
            finishStandaloneSettings();
            return;
        }
        standaloneClosing = true;
        SettingTextBox.clearFocus();
        activePanel = null;
        activeModule = null;
    }

    private void finishStandaloneSettings() {
        if (standaloneDetail == null) return;
        standaloneDetail.resetFlyout();
        standaloneDetail = null;
        standaloneExit = null;
        standaloneClosing = false;
        SettingTextBox.clearFocus();
        activePanel = null;
        activeModule = null;
    }

    private float[] standaloneBounds() {
        float pageWidth = Math.min(uiWidth - 48f, Math.max(420f, uiWidth * 0.68f));
        float pageHeight = Math.min(uiHeight - 48f, Math.max(300f, uiHeight * 0.76f));
        return new float[]{(uiWidth - pageWidth) * 0.5f, (uiHeight - pageHeight) * 0.5f,
                pageWidth, pageHeight};
    }

    private float[] standalonePointer(double screenX, double screenY) {
        return screenPointer(screenX, screenY);
    }

    private float[] detailPointer(double screenX, double screenY) {
        float[] basePointer = screenPointer(screenX, screenY);
        return new float[]{basePointer[0], basePointer[1] - detailLift()};
    }

    private float[] screenPointer(double screenX, double screenY) {
        float centerX = uiWidth * 0.5f;
        float centerY = uiHeight * 0.5f;
        float x = (float) screenX / scale;
        float y = (float) screenY / scale;
        return new float[]{centerX + (x - centerX) / screenZoom,
                centerY + (y - centerY - slide) / screenZoom};
    }

    private static float easeOutCubic(float progress) {
        float value = Math.clamp(progress, 0f, 1f);
        return 1f - (float) Math.pow(1f - value, 3f);
    }

    private static float easeInCubic(float progress) {
        float value = Math.clamp(progress, 0f, 1f);
        return value * value * value;
    }

    @Override
    public void showAddServerPage() {
        boolean had = detail != null && !detailClosing;
        if (detail != null) finishDetail();
        detail = new Panel(-1, new AddServerPage());
        detail.headerHeight = DETAIL_HEADER_H;
        detailOpenProgress = had ? 1f : 0f;
        detailClosing = false;
        positionDetail();
        measurePanel(detail, 0f);
    }

    @Override
    public void rebuildCurrentPage() {
        releaseInteraction();
        SettingTextBox.clearFocus();
        pages.clear();
        pages.addAll(createPages());
        for (Panel panel : panels) panel.page = pages.get(panel.index);
        if (detail != null) {
            if (detail.index < 0) finishDetail();
            else detail.page = pages.get(detail.index);
        }
    }

    private Panel panelAt(float mx, float my) {
        for (int i = panels.size() - 1; i >= 0; i--) {
            Panel panel = panels.get(i);
            if (categoryOpenProgress(panel) < 1f) continue;
            if (contains(mx, my, panel.x, panel.y, panel.width, panel.height())) return panel;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean consumed) {
        if (closing) return true;
        if (ModuleKeybindManager.captureMouseButton(event.button())) return true;
        float[] pointer = screenPointer(event.x(), event.y());
        float mx = pointer[0];
        float my = pointer[1];
        int button = event.button();
        if (standaloneDetail != null) {
            if (standaloneClosing) return true;
            float[] standalonePosition = standalonePointer(event.x(), event.y());
            mx = standalonePosition[0];
            my = standalonePosition[1];
            float[] bounds = standaloneBounds();
            float[] rect = standaloneDetail.flyoutMorphRect(bounds[0], bounds[1], bounds[2], bounds[3], 0f);
            if (!contains(mx, my, rect[0], rect[1], rect[2], rect[3])) {
                if (button == 0) closeStandaloneSettings();
                return true;
            }
            if (standaloneDetail.getFlyoutProgress() < 0.5f) return true;
            SettingTextBox.clearFocus();
            standaloneDetail.flyoutClick(mx, my, bounds[0], bounds[1], bounds[2], bounds[3], button);
            if (standaloneDetail != null && !standaloneDetail.isFlyoutOpen()) closeStandaloneSettings();
            return true;
        }
        if (detail != null) {
            if (detailClosing || detailPageProgress() < 0.5f) return true;
            float[] detailPosition = detailPointer(event.x(), event.y());
            mx = detailPosition[0];
            my = detailPosition[1];
            if (!contains(mx, my, detail.x, detail.y, detail.width, detail.height())) {
                if (button == 0) closeDetail();
                return true;
            }
            if (my < detail.y + detail.headerHeight) {
                if (button == 0 && mx >= detail.x + detail.width - 30f) closeDetail();
                return true;
            }
            SettingTextBox.clearFocus();
            return clickPanel(detail, mx, my, button);
        }
        if (button == 0 && search.onClick(mx, my, searchX, searchY, button)) return true;
        SettingTextBox.clearFocus();
        for (ToolbarButton control : buttons) {
            if (button != 0 || !contains(mx, my, control.x, control.y, control.width, control.width)) continue;
            switch (control.action) {
                case THEME -> openDetail(5);
                case PLUGINS -> openDetail(6);
                case RESET -> {
                    releaseInteraction();
                    Config.clickGuiDropdownLayout = "";
                    for (Panel panel : panels) {
                        panel.collapsed = false;
                        panel.expansion = 1f;
                        panel.scroll = panel.targetScroll = 0f;
                    }
                    configureLayout();
                    Config.save();
                }
                case CLOSE -> onClose();
            }
            return true;
        }
        Panel panel = panelAt(mx, my);
        if (panel == null) return false;
        panels.remove(panel);
        panels.add(panel);
        if (my <= panel.y + panel.headerHeight) {
            if (button == 1 || button == 0 && mx >= panel.x + panel.width - 34f) {
                releaseInteraction();
                panel.collapsed = !panel.collapsed;
                savePanelLayout();
            } else if (button == 0) {
                draggingPanel = panel;
                dragX = mx - panel.x;
                dragY = my - panel.y;
            }
            return true;
        }
        return clickPanel(panel, mx, my, button);
    }

    private boolean clickPanel(Panel panel, float mx, float my, int button) {
        if (panel.collapsed || panel.expansion < 0.9f) return true;
        activePanel = panel;
        if (button == 0 && panel.maxScroll > 0f && mx >= panel.x + panel.width - 9f) {
            float track = Math.max(1f, panel.listHeight() - 8f);
            float thumb = Math.min(track, Math.max(18f, track * panel.listHeight() / panel.scrollContentHeight()));
            float top = panel.listTop() + 4f + (track - thumb) * panel.scroll / panel.maxScroll;
            scrollbarGrab = my >= top && my <= top + thumb ? my - top : thumb * 0.5f;
            draggingScrollbar = true;
            scrollFromPointer(panel, my);
            return true;
        }
        if (panel.page instanceof ThemePage theme) {
            return theme.onClick(mx, my, panel.x + 10f, panel.y + panel.headerHeight + 8f,
                    panel.width - 20f, panel.scroll, button);
        }
        if (panel.index == 6 && (pluginDirectory.onClick(mx, my, panel.x + 12f, panel.y + panel.headerHeight + 8f, button)
                || refreshPlugins.onClick(mx, my, panel.x + 24f + pluginDirectory.getWidth(),
                panel.y + panel.headerHeight + 8f, button))) return true;
        if (my < panel.listTop()) return true;
        for (ModuleRow row : panel.rows) {
            float y = panel.listTop() + 4f + row.offset - panel.scroll;
            if (!contains(mx, my, panel.x + 5f, y, panel.width - 10f, row.height)) continue;
            float rowX = panel.x + 5f;
            float rowWidth = panel.width - 10f;
            boolean mainControlHit = isDropdownMainControlHit(row.module, mx, my, rowX, y, rowWidth);
            boolean keybindHit = row.module.isDropdownKeybindHit(mx, my, rowX, y, rowWidth);
            if (row.module.hasSubEntries() && !keybindHit && (button == 1
                    || button == 0 && (row.module.opensStandaloneSettingsPage()
                    || row.module.mainWidget == null || !row.module.isToggleable() && !mainControlHit
                    || mx >= panel.x + panel.width - 23f))) {
                openStandaloneSettings(row.module, rowX, y, rowWidth);
                return true;
            }
            boolean hit = row.module.dropdownClick(mx, my, rowX, y, rowWidth, button);
            if (hit && button == 0 && minecraft != null && minecraft.screen == this) activeModule = row.module;
            return true;
        }
        return true;
    }

    private boolean isDropdownMainControlHit(SettingModule module, float mx, float my,
                                             float x, float y, float width) {
        if (module.mainWidget == null || module.isToggleable()) return false;
        float widgetScale = Math.min(1f, Math.min(82f / Math.max(1f, module.mainWidget.getWidth()),
                24f / Math.max(1f, module.mainWidget.getHeight())));
        float right = x + width - 9f - (module.hasSubEntries() ? 18f : 0f);
        float widgetWidth = module.getDropdownWidgetWidth();
        float widgetHeight = module.mainWidget.getHeight() * widgetScale;
        float widgetX = right - widgetWidth;
        float widgetY = y + (SettingModule.DROPDOWN_HEADER_H - widgetHeight) * 0.5f;
        return contains(mx, my, widgetX, widgetY, widgetWidth, widgetHeight);
    }

    private void scrollFromPointer(Panel panel, float my) {
        float track = Math.max(1f, panel.listHeight() - 8f);
        float thumb = Math.min(track, Math.max(18f, track * panel.listHeight() / panel.scrollContentHeight()));
        panel.targetScroll = panel.maxScroll * Math.clamp((my - panel.listTop() - 4f - scrollbarGrab)
                / Math.max(1f, track - thumb), 0f, 1f);
        panel.scroll = panel.targetScroll;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (closing || event.button() != 0) return false;
        float[] pointer = screenPointer(event.x(), event.y());
        float mx = pointer[0];
        float my = pointer[1];
        if (standaloneDetail != null) {
            if (standaloneClosing || standaloneDetail.getFlyoutProgress() < 0.5f) return true;
            float[] standalonePosition = standalonePointer(event.x(), event.y());
            mx = standalonePosition[0];
            my = standalonePosition[1];
            float[] bounds = standaloneBounds();
            return standaloneDetail.flyoutDrag(mx, my, bounds[0], bounds[1], bounds[2], bounds[3]);
        }
        if (detail != null) {
            if (detailClosing || detailPageProgress() < 0.5f) return true;
            float[] detailPosition = detailPointer(event.x(), event.y());
            mx = detailPosition[0];
            my = detailPosition[1];
        }
        if (draggingPanel != null) {
            draggingPanel.x = mx - dragX;
            draggingPanel.y = my - dragY;
            clampPanel(draggingPanel);
            return true;
        }
        if (activePanel == null) return search.onDrag(mx, my, searchX, searchY);
        if (draggingScrollbar) {
            scrollFromPointer(activePanel, my);
            return true;
        }
        if (activePanel.page instanceof ThemePage theme) {
            return theme.onDrag(mx, my, activePanel.x + 10f, activePanel.y + activePanel.headerHeight + 8f,
                    activePanel.width - 20f, activePanel.scroll);
        }
        if (activeModule != null) {
            for (ModuleRow row : activePanel.rows) {
                if (row.module == activeModule) return activeModule.dropdownDrag(mx, my, activePanel.x + 5f,
                        activePanel.listTop() + 4f + row.offset - activePanel.scroll, activePanel.width - 10f);
            }
        }
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingPanel != null) savePanelLayout();
        releaseInteraction();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (closing) return true;
        float[] pointer = screenPointer(mouseX, mouseY);
        float mx = pointer[0];
        float my = pointer[1];
        if (standaloneDetail != null) {
            if (standaloneClosing || standaloneDetail.getFlyoutProgress() < 0.5f) return true;
            float[] standalonePosition = standalonePointer(mouseX, mouseY);
            mx = standalonePosition[0];
            my = standalonePosition[1];
            float[] bounds = standaloneBounds();
            float[] rect = standaloneDetail.flyoutMorphRect(bounds[0], bounds[1], bounds[2], bounds[3], 0f);
            if (contains(mx, my, rect[0], rect[1], rect[2], rect[3])) {
                standaloneDetail.scrollFlyout((float) -vertical * 28f * Math.max(0.2f, Config.clickGuiScrollSpeed));
            }
            return true;
        }
        if (detail != null) {
            if (detailClosing || detailPageProgress() < 0.5f) return true;
            float[] detailPosition = detailPointer(mouseX, mouseY);
            mx = detailPosition[0];
            my = detailPosition[1];
        }
        Panel panel = detail == null ? panelAt(mx, my) : detail;
        if (panel == null || panel.collapsed || !contains(mx, my, panel.x, panel.y + panel.headerHeight,
                panel.width, panel.viewport * panel.expansion)) return detail != null;
        panel.targetScroll = Math.clamp(panel.targetScroll - (float) vertical * 28f
                * Math.max(0.2f, Config.clickGuiScrollSpeed), 0f, panel.maxScroll);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (closing) return true;
        if (ModuleKeybindManager.isCapturing()) {
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) ModuleKeybindManager.cancelCapture();
            else ModuleKeybindManager.captureKey(event.key());
            return true;
        }
        if (SettingTextBox.keyPressed(event)) return true;
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (standaloneDetail != null) closeStandaloneSettings();
            else if (detail != null) closeDetail();
            else if (!query.isEmpty()) setQuery("");
            else onClose();
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return !closing && !ModuleKeybindManager.isCapturing() && SettingTextBox.charTyped(event);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
    }

    private void releaseInteraction() {
        draggingPanel = null;
        activePanel = null;
        activeModule = null;
        draggingScrollbar = false;
        search.releaseDrag();
        for (BasePage page : pages) page.releaseDrag();
        if (detail != null && !pages.contains(detail.page)) detail.page.releaseDrag();
    }

    @Override
    public void onClose() {
        releaseInteraction();
        SettingTextBox.clearFocus();
        ModuleKeybindManager.cancelCapture();
        finishStandaloneSettings();
        finishDetail();
        closing = true;
    }

    public void prepareForPluginScreen() {
        returningFromPluginScreen = true;
    }

    @Override
    public void removed() {
        pendingFrame = false;
        releaseInteraction();
        SettingTextBox.clearFocus();
        ModuleKeybindManager.cancelCapture();
        if (returningFromPluginScreen) {
            returningFromPluginScreen = false;
            return;
        }
        finishStandaloneSettings();
        finishDetail();
        super.removed();
    }

    private static boolean contains(float mx, float my, float x, float y, float width, float height) {
        return mx >= x && mx <= x + width && my >= y && my <= y + height;
    }

    private static int color(int rgb, float alpha) {
        return AccentColors.withAlpha(rgb | 0xFF000000, Math.clamp(alpha, 0f, 1f));
    }

    private static String fitText(String text, float width, float size) {
        if (text == null || width <= 0f) return "";
        if (ChromaDraw.textWidth(text, size) <= width) return text;
        float available = width - ChromaDraw.textWidth("…", size);
        if (available <= 0f) return "";
        int low = 0;
        int high = text.codePointCount(0, text.length());
        while (low < high) {
            int mid = (low + high + 1) / 2;
            int end = text.offsetByCodePoints(0, mid);
            if (ChromaDraw.textWidth(text.substring(0, end), size) <= available) low = mid;
            else high = mid - 1;
        }
        return text.substring(0, text.offsetByCodePoints(0, low)) + "…";
    }

    private enum Action { THEME, PLUGINS, RESET, CLOSE }
    private record ToolbarButton(Action action, float x, float y, float width) { }
    private record ModuleRow(SettingModule module, float offset, float height) { }
    private record PanelPose(float x, float y, float zoom, float opacity) { }

    private static final class FittedText {
        private String source = "";
        private String rendered = "";
        private float width = -1f;
        private float size = -1f;
        private long fontRevision = -1L;

        private String fit(String text, float width, float size) {
            if (text == null) text = "";
            long revision = ChromaDraw.textFontRevision();
            if (!source.equals(text) || this.width != width || this.size != size || fontRevision != revision) {
                source = text;
                this.width = width;
                this.size = size;
                fontRevision = revision;
                rendered = fitText(text, width, size);
            }
            return rendered;
        }
    }

    private static final class Panel {
        private final int index;
        private BasePage page;
        private final List<ModuleRow> rows = new ArrayList<>();
        private final FittedText titleText = new FittedText();
        private float x;
        private float y;
        private float width = 160f;
        private float limit;
        private float viewport;
        private float contentHeight;
        private float scroll;
        private float targetScroll;
        private float maxScroll;
        private float expansion = 1f;
        private boolean collapsed;
        private float headerHeight = HEADER_H;

        private Panel(int index, BasePage page) {
            this.index = index;
            this.page = page;
        }

        private float height() { return headerHeight + viewport * expansion; }
        private float listTop() { return y + headerHeight + (index == 6 ? 40f : 0f); }
        private float listHeight() { return Math.max(0f, viewport - (index == 6 ? 40f : 0f)); }
        private float scrollContentHeight() { return contentHeight + (page instanceof ThemePage ? 16f : 10f); }
    }
}
