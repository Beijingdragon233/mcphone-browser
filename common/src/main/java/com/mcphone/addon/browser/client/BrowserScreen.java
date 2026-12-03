package com.mcphone.addon.browser.client;

import com.mcphone.addon.browser.BrowserAddon;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.renderer.RenderPipelines;

/** Independent screen: MCphone is used only to discover and launch the App. */
public final class BrowserScreen extends Screen {
    private static final String HOME_URL = "https://www.bing.com";
    private static final String SEARCH_URL = "https://www.bing.com/search?q=";
    private static final int BAR_H = 22;
    private static final int NAV_BTN_W = 22;
    private static final int ROW_H = 28, MAX_TABS = BrowserSession.MAX_TABS;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault());
    private final Screen parent;
    private final String launchUrl;
    private final IBrowserBackend backend;
    private IBrowser browser;
    private Component backendStatus;
    private boolean waitingForBackend;
    private EditBox urlBox;
    private EditBox imeProxy;
    private int panelX, panelY, panelW, panelH, barY;
    private int viewX, viewY, viewW, viewH;
    private int lastPxW = -1, lastPxH = -1;
    private int viewportButtons;
    private boolean urlEdited, writingUrl;
    private final List<Tab> tabs = new ArrayList<>();
    private int activeTab = -1, sidebarW, tabScroll, historyScroll;
    private boolean showingHistory, confirmClear;
    private BrowserHistory history;
    private BrowserPreferences preferences;
    private BrowserSession session;
    private boolean sessionReady;
    private boolean resizingSidebar;
    private double resizeOffset;

    private static final class Tab {
        final IBrowser browser;
        long recordedSequence;
        String editedValue = "";
        boolean edited;
        Tab(IBrowser browser) { this.browser = browser; }
    }

    public BrowserScreen(Screen parent) {
        this(parent, null);
    }

    public BrowserScreen(Screen parent, String initialUrl) {
        super(Component.translatable("mcphonebrowser.app.browser"));
        this.parent = parent;
        this.launchUrl = initialUrl != null && BrowserSession.validUrl(initialUrl.trim())
                ? initialUrl.trim()
                : null;
        backend = BrowserBackendHolder.get();
    }

    /** Open the fullscreen browser directly on a specific URL. */
    public static void openUrl(Screen parent, String url) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.setScreenAndShow(new BrowserScreen(parent, url));
        }
    }

    @Override protected void init() {
        super.init();
        if (preferences == null) preferences = BrowserPreferences.load(preferencesPath());
        resizingSidebar = false;
        layout();
        if (history == null) history = BrowserHistory.at(minecraft.gameDirectory.toPath()
                .resolve("mcphone/browser/history.json"));
        String editedValue = urlBox == null ? "" : urlBox.getValue();
        boolean focused = urlBox != null && urlBox.isFocused();
        urlBox = new EditBox(font, panelX + NAV_BTN_W * 3 + 6, barY + 4,
                Math.max(20, panelW - NAV_BTN_W * 3 - 20), BAR_H - 8,
                Component.translatable("mcphonebrowser.browser.url"));
        urlBox.setMaxLength(2000);
        urlBox.setValue(editedValue);
        urlBox.setFocused(focused);
        urlBox.setResponder(value -> { if (!writingUrl) urlEdited = true; });
        addRenderableWidget(urlBox);
        // Hidden EditBox proxy keeps Minecraft/IME mods (e.g. IMBlocker) unlocked when typing in the webpage.
        imeProxy = new EditBox(font, viewX + 8, viewY + 8, 1, 16, Component.empty());
        imeProxy.setMaxLength(1);
        addWidget(imeProxy);
        if (browser == null && backendStatus == null) tryOpenBrowser();
        syncBrowserSize();
        if (focused) setFocused(urlBox);
        else focusBrowser();
    }

    @Override public void tick() {
        super.tick();
        if (waitingForBackend) tryOpenBrowser();
        collectHistory();
        saveSession();
    }

    private void saveSession() {
        if (!sessionReady) return;
        List<String> urls = new ArrayList<>();
        for (Tab tab : tabs) {
            String url = tab.browser.sessionUrl();
            urls.add(BrowserSession.validUrl(url) ? url : HOME_URL);
        }
        session.save(urls, activeTab);
    }

    private void collectHistory() {
        if (history == null) return;
        for (Tab tab : tabs) {
            IBrowser.Navigation nav = tab.browser.navigation();
            if (nav != null && nav.sequence() != tab.recordedSequence) {
                tab.recordedSequence = nav.sequence();
                String title = tab.browser.currentUrl().equals(nav.url()) ? tab.browser.pageTitle() : nav.title();
                history.record(nav.url(), title);
            }
        }
    }

    private void tryOpenBrowser() {
        waitingForBackend = false;
        try {
            if (!backend.isAvailable()) {
                waitingForBackend = backend.isStarting();
                backendStatus = backend.unavailableReason();
                return;
            }
            int w = Math.max(1, toPx(viewW)), h = Math.max(1, toPx(viewH));
            if (session == null) session = new BrowserSession(minecraft.gameDirectory.toPath()
                    .resolve("mcphone/browser/session.json"));
            BrowserSession.State saved = session.state();
            List<String> urls = new ArrayList<>(saved.urls().isEmpty() ? List.of(HOME_URL) : saved.urls());
            int initialActive = Math.min(saved.activeTab(), urls.size() - 1);
            if (launchUrl != null) {
                int existing = urls.indexOf(launchUrl);
                if (existing >= 0) {
                    initialActive = existing;
                } else {
                    while (urls.size() >= MAX_TABS) urls.remove(0);
                    urls.add(launchUrl);
                    initialActive = urls.size() - 1;
                }
            }
            for (String url : urls) {
                IBrowser created = backend.create(url, w, h);
                if (created == null) throw new IllegalStateException("Rinku returned no browser instance");
                tabs.add(new Tab(created));
            }
            if (!tabs.isEmpty()) {
                selectTab(Mth.clamp(initialActive, 0, tabs.size() - 1));
                sessionReady = true;
                lastPxW = w;
                lastPxH = h;
                backendStatus = null;
                return;
            }
            BrowserAddon.LOGGER.warn("Rinku returned no browser instance");
        } catch (RuntimeException | LinkageError e) {
            BrowserAddon.LOGGER.error("Could not create browser", e);
            for (Tab tab : tabs) closeBrowser(tab.browser);
            tabs.clear();
            browser = null;
            activeTab = -1;
        }
        backendStatus = Component.translatable("mcphonebrowser.browser.open_failed");
    }

    private void newTab(String url) {
        if (tabs.size() >= MAX_TABS || !backend.isAvailable()) return;
        try {
            IBrowser created = backend.create(url, Math.max(1, toPx(viewW)), Math.max(1, toPx(viewH)));
            if (created == null) return;
            tabs.add(new Tab(created));
            selectTab(tabs.size() - 1);
            backendStatus = null;
        } catch (RuntimeException | LinkageError e) {
            BrowserAddon.LOGGER.error("Could not create browser tab", e);
            backendStatus = Component.translatable("mcphonebrowser.browser.open_failed");
        }
    }

    private void selectTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        if (browser != null) {
            releaseViewportButtons();
            browser.setFocus(false);
            Tab previous = tabs.get(activeTab);
            previous.editedValue = urlBox.getValue();
            previous.edited = urlEdited;
        }
        activeTab = index;
        browser = tabs.get(index).browser;
        Tab selected = tabs.get(index);
        urlEdited = selected.edited;
        writingUrl = true;
        urlBox.setValue(urlEdited ? selected.editedValue : browser.currentUrl());
        writingUrl = false;
        showingHistory = false;
        confirmClear = false;
        focusBrowser();
        int visible = visibleTabs();
        tabScroll = Mth.clamp(tabScroll, Math.max(0, index - visible + 1), index);
        syncBrowserSize();
    }

    private void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        if (tabs.size() == 1) {
            // Explicitly closing the last tab clears the session; exiting with
            // Esc keeps it. Do not let removed() save the closed page again.
            session.save(List.of(), 0);
            sessionReady = false;
            onClose();
            return;
        }
        collectHistory();
        Tab closing = tabs.get(index);
        boolean active = index == activeTab;
        if (active) { releaseViewportButtons(); browser = null; }
        tabs.remove(index);
        closeBrowser(closing.browser);
        if (active) selectTab(Math.min(index, tabs.size() - 1));
        else if (index < activeTab) activeTab--;
        tabScroll = Mth.clamp(tabScroll, 0, Math.max(0, tabs.size() - visibleTabs()));
    }

    private void releaseViewportButtons() {
        if (browser != null) for (int button = 1; button <= 5; button++)
            if ((viewportButtons & (1 << button)) != 0) browser.mouseRelease(0, 0, button);
        viewportButtons = 0;
    }

    private void toggleHistory() {
        releaseViewportButtons();
        showingHistory = !showingHistory;
        confirmClear = false;
        historyScroll = 0;
        focusBrowser();
    }

    private void focusBrowser() {
        if (urlBox != null) urlBox.setFocused(false);
        urlEdited = false;
        if (browser != null && !showingHistory) {
            browser.setFocus(true);
            if (imeProxy != null) {
                imeProxy.setFocused(true);
                setFocused(imeProxy);
            }
        } else {
            if (browser != null) browser.setFocus(false);
            if (imeProxy != null) imeProxy.setFocused(false);
            setFocused(null);
        }
    }

    private void focusUrlBox() {
        if (browser != null) browser.setFocus(false);
        if (imeProxy != null) imeProxy.setFocused(false);
        if (urlBox != null) {
            urlBox.setFocused(true);
            setFocused(urlBox);
            urlBox.setHighlightPos(0);
        }
    }

    private void layout() {
        int base = (int) (Math.min(width, height) * 0.05f);
        int side = Math.max(8, base);
        panelX = side;
        panelY = Math.max(BAR_H + 6, base);
        panelW = Math.max(1, width - side * 2);
        panelH = Math.max(1, height - panelY - Math.max(8, base));
        barY = panelY - BAR_H - 3;
        sidebarW = preferences.iconsOnly ? 30 : Math.min(preferences.sidebarWidth, maxSidebarWidth());
        viewX = panelX + sidebarW + 5;
        viewY = panelY;
        viewW = Math.max(1, panelW - sidebarW - 5);
        viewH = panelH;
    }

    private java.nio.file.Path preferencesPath() {
        return minecraft.gameDirectory.toPath().resolve("mcphone/browser/preferences.json");
    }
    private int maxSidebarWidth() { return Math.max(76, Math.min(320, panelW / 2)); }
    private int tabsTop() { return preferences.iconsOnly ? 70 : 48; }
    private void toggleSidebar() {
        releaseViewportButtons();
        preferences.iconsOnly = !preferences.iconsOnly;
        layout(); syncBrowserSize(); preferences.save(preferencesPath());
    }
    private void dragSidebar(double x) {
        int requested = (int) Math.round(x - panelX - resizeOffset);
        if (requested <= 54) preferences.iconsOnly = true;
        else {
            preferences.iconsOnly = false;
            preferences.sidebarWidth = Mth.clamp(requested, 76, maxSidebarWidth());
        }
        layout(); syncBrowserSize();
    }

    private int toPx(double value) {
        return (int) Math.round(value * minecraft.getWindow().getGuiScale());
    }
    private void syncBrowserSize() {
        if (browser == null) return;
        int w = Math.max(1, toPx(viewW)), h = Math.max(1, toPx(viewH));
        if (w == lastPxW && h == lastPxH) return;
        for (Tab tab : tabs) tab.browser.resize(w, h);
        lastPxW = w;
        lastPxH = h;
    }

    @Override public void onClose() { minecraft.setScreenAndShow(parent); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        super.removed();
        waitingForBackend = false;
        resizingSidebar = false;
        if (preferences != null) preferences.save(preferencesPath());
        backendStatus = null;
        viewportButtons = 0;
        collectHistory();
        saveSession();
        sessionReady = false;
        browser = null;
        for (Tab tab : tabs) closeBrowser(tab.browser);
        tabs.clear();
        activeTab = -1;
        if (history != null) try { history.pendingWrite().get(2, TimeUnit.SECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (Exception e) { BrowserAddon.LOGGER.warn("History write is still pending", e); }
    }

    private void closeBrowser(IBrowser closing) {
        try { closing.close(); }
        catch (RuntimeException | LinkageError e) { BrowserAddon.LOGGER.error("Could not close browser tab", e); }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        layout();
        syncBrowserSize();
        g.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xFF19212B);
        g.fill(panelX, barY, panelX + panelW, barY + BAR_H, 0xFF263446);
        renderSidebar(g, mouseX, mouseY);
        String[] glyphs = {"◀", "▶", "↻"};
        for (int i = 0; i < 3; i++) {
            int x = panelX + 2 + NAV_BTN_W * i;
            boolean enabled = browser != null && (i == 2 || (i == 0 ? browser.canGoBack() : browser.canGoForward()));
            if (enabled && hit(mouseX, mouseY, x, barY + 2, NAV_BTN_W, BAR_H - 4))
                g.fill(x, barY + 2, x + NAV_BTN_W, barY + BAR_H - 2, 0xFF415B78);
            g.text(font, glyphs[i], x + (NAV_BTN_W - font.width(glyphs[i])) / 2,
                    barY + (BAR_H - font.lineHeight) / 2, enabled ? 0xFFFFFFFF : 0xFF718094, false);
        }
        if (browser != null) {
            if (showingHistory) renderHistory(g, mouseX, mouseY);
            else browser.render(g, viewX, viewY, viewW, viewH);
            if (!urlEdited && !urlBox.isFocused()) {
                String current = browser.currentUrl();
                if (!current.equals(urlBox.getValue())) {
                    writingUrl = true;
                    urlBox.setValue(current);
                    writingUrl = false;
                }
            }
            if (browser.isLoading()) g.fill(panelX + panelW - 8, barY + 8,
                    panelX + panelW - 3, barY + 13, 0xFF72C6FF);
        } else if (backendStatus != null) {
            // Wrap long errors so they remain readable at high GUI scale.
            var lines = font.split(backendStatus, Math.max(1, viewW - 16));
            int y = viewY + (viewH - lines.size() * font.lineHeight) / 2;
            for (var line : lines) {
                g.text(font, line, viewX + (viewW - font.width(line)) / 2, y, 0xFFFFFFFF, false);
                y += font.lineHeight;
            }
        }
        urlBox.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private int visibleTabs() { return Math.max(1, (panelH - tabsTop()) / ROW_H); }
    private int visibleHistory() { return Math.max(0, (viewH - 30) / 38); }
    private String label(String key) { return Component.translatable("mcphonebrowser.browser." + key).getString(); }
    private void text(GuiGraphicsExtractor g, String value, int x, int y, int width, int color) {
        g.text(font, font.plainSubstrByWidth(value, Math.max(0, width)), x, y, color, false);
    }
    private void renderSidebar(GuiGraphicsExtractor g, int mx, int my) {
        boolean compact = preferences.iconsOnly;
        g.fill(panelX, panelY, panelX + sidebarW, panelY + panelH, 0xFF202C3B);
        g.text(font, compact ? "»" : "«", panelX + 10, panelY + 6, 0xFF72C6FF, false);
        if (!compact) text(g, label("tabs") + " " + tabs.size(), panelX + 28, panelY + 7, sidebarW - 55, 0xFFBBCADA);
        g.text(font, "+", compact ? panelX + 11 : panelX + sidebarW - 17, panelY + (compact ? 28 : 6), tabs.size() < MAX_TABS ? 0xFF72C6FF : 0xFF718094, false);
        int hy = panelY + (compact ? 46 : 23);
        if (showingHistory || hit(mx, my, panelX + 3, hy, sidebarW - 6, 20))
            g.fill(panelX + 3, hy, panelX + sidebarW - 3, hy + 20, 0xFF34485F);
        if (compact) {
            int cx = panelX + sidebarW / 2, cy = hy + 10;
            g.fill(cx - 4, cy - 5, cx + 4, cy - 4, 0xFFDCE7F2);
            g.fill(cx - 4, cy + 4, cx + 4, cy + 5, 0xFFDCE7F2);
            g.fill(cx - 5, cy - 4, cx - 4, cy + 4, 0xFFDCE7F2);
            g.fill(cx + 4, cy - 4, cx + 5, cy + 4, 0xFFDCE7F2);
            g.fill(cx, cy - 3, cx + 1, cy + 1, 0xFF72C6FF);
            g.fill(cx, cy, cx + 3, cy + 1, 0xFF72C6FF);
        } else text(g, label("history"), panelX + 8, hy + 6, sidebarW - 12, 0xFFDCE7F2);
        if (hit(mx, my, panelX, panelY, compact ? sidebarW : 25, 22))
            g.setTooltipForNextFrame(font, Component.literal(label(compact ? "expand_sidebar" : "collapse_sidebar")), mx, my);
        if (compact && hit(mx, my, panelX, panelY + 23, sidebarW, 20))
            g.setTooltipForNextFrame(font, Component.literal(label("new_tab")), mx, my);
        if (compact && hit(mx, my, panelX, hy, sidebarW, 20))
            g.setTooltipForNextFrame(font, Component.literal(label("history")), mx, my);
        for (int row = 0; row < visibleTabs() && tabScroll + row < tabs.size(); row++) {
            int index = tabScroll + row, y = panelY + tabsTop() + row * ROW_H;
            Tab tab = tabs.get(index);
            boolean selected = index == activeTab;
            g.fill(panelX + 3, y, panelX + sidebarW - 3, y + ROW_H - 2, selected ? 0xFF344B64 : 0xFF263446);
            if (selected) g.fill(panelX + 3, y, panelX + 5, y + ROW_H - 2, 0xFF72C6FF);
            String title = tab.browser.pageTitle();
            if (title == null || title.isBlank()) title = label("new_tab");
            String host = tab.browser.currentUrl();
            try { String h = java.net.URI.create(host).getHost(); if (h != null) host = h; }
            catch (IllegalArgumentException ignored) {}
            int iconX = panelX + (compact ? (sidebarW - 16) / 2 : 9);
            var icon = tab.browser.favicon();
            if (icon != null) g.blit(RenderPipelines.GUI_TEXTURED, icon, iconX, y + 5, 0, 0, 16, 16, 16, 16, -1);
            else {
                g.fill(iconX, y + 5, iconX + 16, y + 21, 0xFF415B78);
                String letter = host.isBlank() || host.startsWith("about:") ? "?" : host.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
                text(g, letter, iconX + (16 - font.width(letter)) / 2, y + 9, 16, 0xFFEAF2FA);
            }
            if (!compact) {
                text(g, title, panelX + 30, y + 4, sidebarW - 54, 0xFFEAF2FA);
                text(g, host, panelX + 30, y + 15, sidebarW - 54, 0xFF9CAFC3);
                g.text(font, "×", panelX + sidebarW - 17, y + 8, 0xFFBBCADA, false);
            }
            if (hit(mx, my, panelX + 3, y, sidebarW - 6, ROW_H - 2))
                g.setTooltipForNextFrame(font, Component.literal(title + " — " + host), mx, my);
        }
        if (tabs.size() > visibleTabs()) {
            int track = Math.max(1, panelH - tabsTop());
            int thumb = Math.max(8, track * visibleTabs() / tabs.size());
            int y = panelY + tabsTop() + (track - thumb) * tabScroll / Math.max(1, tabs.size() - visibleTabs());
            g.fill(panelX + sidebarW - 2, y, panelX + sidebarW, y + thumb, 0xFF72C6FF);
        }
        boolean grip = resizingSidebar || hit(mx, my, panelX + sidebarW, panelY, 5, panelH);
        g.fill(panelX + sidebarW + 1, panelY, panelX + sidebarW + 4, panelY + panelH, grip ? 0xFF72C6FF : 0xFF34485F);
        if (grip) g.setTooltipForNextFrame(font, Component.literal(label("resize_sidebar")), mx, my);
    }

    private void renderHistory(GuiGraphicsExtractor g, int mx, int my) {
        g.fill(viewX, viewY, viewX + viewW, viewY + viewH, 0xFF19212B);
        text(g, label("history"), viewX + 8, viewY + 9, viewW - 85, 0xFFEAF2FA);
        String clear = label(confirmClear ? "confirm_clear" : "clear_history");
        text(g, clear, viewX + viewW - 77, viewY + 9, 73, confirmClear ? 0xFFFFBAA5 : 0xFF72C6FF);
        List<BrowserHistory.Entry> entries = history.entries();
        historyScroll = Mth.clamp(historyScroll, 0, Math.max(0, entries.size() - visibleHistory()));
        if (entries.isEmpty()) text(g, label("empty_history"), viewX + 8, viewY + 39, viewW - 16, 0xFF9CAFC3);
        for (int row = 0; row < visibleHistory() && historyScroll + row < entries.size(); row++) {
            BrowserHistory.Entry entry = entries.get(historyScroll + row);
            int y = viewY + 30 + row * 38;
            if (hit(mx, my, viewX + 4, y, viewW - 8, 36)) g.fill(viewX + 4, y, viewX + viewW - 4, y + 36, 0xFF263446);
            text(g, entry.title(), viewX + 8, y + 3, viewW - 16, 0xFFEAF2FA);
            text(g, entry.url(), viewX + 8, y + 14, viewW - 16, 0xFF72C6FF);
            text(g, TIME.format(Instant.ofEpochMilli(entry.visitedAt())), viewX + 8, y + 25, viewW - 16, 0xFF9CAFC3);
        }
        if (visibleHistory() > 0 && entries.size() > visibleHistory()) {
            int track = viewH - 30;
            int thumb = Math.max(8, track * visibleHistory() / entries.size());
            int y = viewY + 30 + (track - thumb) * historyScroll / (entries.size() - visibleHistory());
            g.fill(viewX + viewW - 3, y, viewX + viewW - 1, y + thumb, 0xFF72C6FF);
        }
    }

    private static boolean hit(double x, double y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }
    private boolean inViewport(double x, double y) { return !showingHistory && hit(x, y, viewX, viewY, viewW, viewH); }
    private int browserX(double x) { return toPx(Mth.clamp(x - viewX, 0, viewW)); }
    private int browserY(double y) { return toPx(Mth.clamp(y - viewY, 0, viewH)); }

    private boolean handleMouseClicked(double x, double y, int button) {
        if (button == 1 && hit(x, y, panelX + sidebarW, panelY, 5, panelH)) {
            releaseViewportButtons();
            resizingSidebar = true; resizeOffset = x - panelX - sidebarW;
            if (browser != null) browser.setFocus(false);
            return true;
        }
        if (hit(x, y, panelX, panelY, sidebarW, panelH)) {
            boolean compact = preferences.iconsOnly;
            if (button == 1 && hit(x, y, panelX, panelY, compact ? sidebarW : 25, 22)) { toggleSidebar(); return true; }
            if (button == 1 && hit(x, y, compact ? panelX : panelX + sidebarW - 24, panelY + (compact ? 23 : 0), compact ? sidebarW : 24, 22)) { newTab(HOME_URL); return true; }
            if (button == 1 && hit(x, y, panelX, panelY + (compact ? 46 : 23), sidebarW, 20)) { toggleHistory(); return true; }
            int row = (int) (y - panelY - tabsTop()) / ROW_H;
            int index = tabScroll + row;
            if (y >= panelY + tabsTop() && row < visibleTabs() && index < tabs.size()) {
                if (button == 2 || (!compact && button == 1 && x >= panelX + sidebarW - 24)) closeTab(index);
                else if (button == 1) selectTab(index);
            }
            return true;
        }
        if (showingHistory && hit(x, y, viewX, viewY, viewW, viewH)) {
            if (button == 1 && hit(x, y, viewX + viewW - 81, viewY, 81, 28)) {
                if (confirmClear) { history.clear(); historyScroll = 0; confirmClear = false; }
                else confirmClear = true;
            } else if (button == 1 && y >= viewY + 30) {
                int row = (int) (y - viewY - 30) / 38;
                int index = historyScroll + row;
                if (row < visibleHistory() && index < history.entries().size()) {
                    browser.loadUrl(history.entries().get(index).url());
                    showingHistory = false; confirmClear = false; focusBrowser();
                }
            }
            return true;
        }
        if (button == 1) {
            for (int i = 0; i < 3; i++) {
                if (!hit(x, y, panelX + 2 + i * NAV_BTN_W, barY + 2, NAV_BTN_W, BAR_H - 4)) continue;
                if (browser != null) {
                    showingHistory = false;
                    switch (i) {
                        case 0 -> { if (browser.canGoBack()) browser.goBack(); }
                        case 1 -> { if (browser.canGoForward()) browser.goForward(); }
                        default -> browser.reload();
                    }
                    focusBrowser();
                }
                return true;
            }
        }
        if (inViewport(x, y) && browser != null) {
            focusBrowser();
            viewportButtons |= 1 << button;
            browser.mousePress(browserX(x), browserY(y), button);
            return true;
        }
        if (browser != null) browser.setFocus(false);
        if (imeProxy != null) imeProxy.setFocused(false);
        return false;
    }

    private boolean handleMouseReleased(double x, double y, int button) {
        if (resizingSidebar && button == 1) {
            dragSidebar(x); resizingSidebar = false; preferences.save(preferencesPath()); return true;
        }
        boolean pressedHere = (viewportButtons & (1 << button)) != 0;
        viewportButtons &= ~(1 << button);
        if (pressedHere && browser != null) {
            browser.mouseRelease(browserX(x), browserY(y), button);
            return true;
        }
        return false;
    }

    @Override public void mouseMoved(double x, double y) {
        if (resizingSidebar) { dragSidebar(x); return; }
        if (browser != null && (viewportButtons != 0 || inViewport(x, y))) browser.mouseMove(browserX(x), browserY(y));
        super.mouseMoved(x, y);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int steps = (int) Math.copySign(Math.max(1, Math.ceil(Math.abs(dy))), dy);
        if (dy != 0 && hit(x, y, panelX, panelY, sidebarW, panelH)) {
            tabScroll = Mth.clamp(tabScroll - steps, 0, Math.max(0, tabs.size() - visibleTabs()));
            return true;
        }
        if (dy != 0 && showingHistory && hit(x, y, viewX, viewY, viewW, viewH)) {
            historyScroll = Mth.clamp(historyScroll - steps, 0, Math.max(0, history.entries().size() - visibleHistory()));
            return true;
        }
        if (browser == null || !inViewport(x, y)) return super.mouseScrolled(x, y, dx, dy);
        int mods = (Minecraft.getInstance().hasShiftDown() ? 1 : 0)
                | (Minecraft.getInstance().hasControlDown() ? 2 : 0)
                | (Minecraft.getInstance().hasAltDown() ? 4 : 0);
        browser.mouseWheel(browserX(x), browserY(y), dy, mods);
        return true;
    }

    private int handleKeyPressed(int key, long scanCode, int modifiers) {
        if (key == InputConstants.KEY_ESCAPE) {
            if (showingHistory) { showingHistory = false; confirmClear = false; focusBrowser(); } else onClose();
            return 1;
        }
        if ((modifiers & org.lwjgl.sdl.SDLKeycode.SDL_KMOD_CTRL) != 0) {
            switch (key) {
                case org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_T -> { newTab(HOME_URL); return 1; }
                case org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_W -> { closeTab(activeTab); return 1; }
                case org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_H -> { toggleHistory(); return 1; }
                case org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_L -> { focusUrlBox(); return 1; }
                case org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_TAB -> {
                    if (!tabs.isEmpty()) selectTab(Math.floorMod(activeTab + ((modifiers & org.lwjgl.sdl.SDLKeycode.SDL_KMOD_SHIFT) != 0 ? -1 : 1), tabs.size()));
                    return 1;
                }
            }
        }
        if (urlBox.isFocused()) {
            if (key == InputConstants.KEY_TAB) return 1;
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                if (browser != null && !urlBox.getValue().isBlank()) {
                    browser.loadUrl(toUrl(urlBox.getValue().trim()));
                    showingHistory = false;
                    focusBrowser();
                }
                return 1;
            }
            return -1;
        }
        if (showingHistory || browser == null) return -1;
        browser.keyPress(key, scanCode, modifiers);
        return 1;
    }

    private boolean handleKeyReleased(int key, long scanCode, int modifiers) {
        if (showingHistory || browser == null || urlBox.isFocused()) return false;
        browser.keyRelease(key, scanCode, modifiers);
        return true;
    }

    private int handleCharTyped(int codePoint) {
        if (urlBox.isFocused()) return -1;
        if (showingHistory || browser == null || !Character.isValidCodePoint(codePoint)) return 0;
        for (char c : Character.toChars(codePoint)) browser.charTyped(c, 0);
        return 1;
    }

    // @INPUT_ADAPTER_START
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return handleMouseClicked(event.x(), event.y(), event.button()) || super.mouseClicked(event, doubleClick);
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        return handleMouseReleased(event.x(), event.y(), event.button()) || super.mouseReleased(event);
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (resizingSidebar) { dragSidebar(event.x()); return true; }
        return super.mouseDragged(event, dx, dy);
    }
    @Override public boolean keyPressed(KeyEvent event) {
        int res = handleKeyPressed(event.key(), event.keycode(), event.modifiers());
        return res >= 0 ? res != 0 : super.keyPressed(event);
    }
    @Override public boolean keyReleased(KeyEvent event) {
        return handleKeyReleased(event.key(), event.keycode(), event.modifiers()) || super.keyReleased(event);
    }
    @Override public boolean charTyped(CharacterEvent event) {
        int res = handleCharTyped(event.codepoint());
        return res >= 0 ? res != 0 : super.charTyped(event);
    }
    // @INPUT_ADAPTER_END
    private static String toUrl(String input) {
        if (input.contains("://")) return input;
        if (!input.contains(" ") && input.contains(".")) return "https://" + input;
        return SEARCH_URL + URLEncoder.encode(input, StandardCharsets.UTF_8);
    }
}
