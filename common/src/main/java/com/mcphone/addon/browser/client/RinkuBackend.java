package com.mcphone.addon.browser.client;

import com.mcphone.addon.browser.BrowserAddon;
import net.minecraft.client.renderer.RenderPipelines;
import de.keksuccino.rinku.Rinku;
import de.keksuccino.rinku.RinkuBrowser;
import de.keksuccino.rinku.RinkuClient;
import de.keksuccino.rinku.binarydownload.RinkuDownloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.sdl.SDLKeycode;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefRequestHandlerAdapter;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.network.CefRequest;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.Predicate;

/** Optional Chromium backend. Rinku owns engine startup and shutdown. */
public final class RinkuBackend implements IBrowserBackend {
    private static final String MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    private static final String NAVIGATION_SCRIPT = readNavigationScript();
    private volatile boolean initializationFailed;

    private static String readNavigationScript() {
        try (var stream = RinkuBackend.class.getResourceAsStream("/assets/mcphonebrowser/single-page-navigation.js")) {
            if (stream == null) throw new IllegalStateException("Missing single-page navigation script");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read single-page navigation script", e);
        }
    }

    public RinkuBackend() {
        if (!Rinku.isInitialized()) {
            Rinku.scheduleForInit(success -> {
                initializationFailed = !success;
                if (!success) BrowserAddon.LOGGER.warn("[MCphone] Rinku initialization failed");
            });
        }
    }

    @Override public boolean isAvailable() { return Rinku.isInitialized(); }

    @Override
    public boolean isStarting() {
        return !initializationFailed && !RinkuDownloadListener.INSTANCE.isFailed();
    }

    @Override
    public Component unavailableReason() {
        return Component.translatable(isStarting() ? "mcphonebrowser.browser.rinku_starting" : "mcphonebrowser.browser.rinku_failed");
    }

    @Override
    public IBrowser create(String url, int width, int height) {
        return createEmbedded(url, width, height, false, 0.0, null);
    }

    @Override
    public IBrowser createEmbedded(String initialUrl, int width, int height,
                                   boolean mobileMode, double zoomLevel,
                                   Predicate<String> navigationInterceptor) {
        // JCEF supports one handler per kind on each client. Own a client so our
        // navigation policy cannot replace handlers belonging to other Rinku mods.
        CefClient client = Rinku.getApp().getHandle().createClient();
        RinkuBrowser handle = null;
        try {
            RinkuClient relay = new RinkuClient(client);
            handle = new RinkuBrowser(relay, "about:blank", false);
            Browser browser = new Browser(handle, relay, initialUrl, mobileMode, zoomLevel, navigationInterceptor);
            handle.setCloseAllowed();
            handle.resize(width, height);
            handle.createImmediately();
            return browser;
        } catch (RuntimeException | LinkageError e) {
            try { if (handle != null) handle.close(); }
            finally { client.dispose(); }
            throw e;
        }
    }

    private static final class Browser implements IBrowser {
        private final RinkuBrowser handle;
        private final CefClient client;
        private final boolean mobileMode;
        private volatile double zoomLevel;
        private volatile Predicate<String> navigationInterceptor;
        private volatile boolean closed;
        private volatile boolean nativeCreated;
        private boolean navigationReady;
        private volatile String pendingUrl;
        private volatile String title = "";
        private volatile Navigation navigation;
        private long navigationSequence;
        private final BrowserFavicon favicon = new BrowserFavicon();

        private Browser(RinkuBrowser handle, RinkuClient relay, String initialUrl,
                        boolean mobileMode, double zoomLevel, Predicate<String> navigationInterceptor) {
            this.handle = handle;
            this.client = relay.getHandle();
            this.mobileMode = mobileMode;
            this.zoomLevel = zoomLevel;
            this.navigationInterceptor = navigationInterceptor;
            pendingUrl = initialUrl;
            relay.addLoadHandler(new CefLoadHandlerAdapter() {
                @Override
                public void onLoadEnd(CefBrowser source, CefFrame frame, int status) {
                    if (!closed && source == handle && frame.isMain() && status < 400) {
                        if (Browser.this.zoomLevel != 0.0) handle.setZoomLevel(Browser.this.zoomLevel);
                        publishNavigation(frame.getURL(), true);
                        favicon.fallback(frame.getURL());
                    }
                }
                @Override
                public void onLoadStart(CefBrowser source, CefFrame frame, CefRequest.TransitionType transition) {
                    if (!closed && source == handle && frame.isMain()) {
                        if (Browser.this.zoomLevel != 0.0) handle.setZoomLevel(Browser.this.zoomLevel);
                        favicon.page(frame.getURL());
                    }
                    if (!closed && source == handle) frame.executeJavaScript(NAVIGATION_SCRIPT, frame.getURL(), 0);
                }
            });
            // RinkuClient 3.0.5 does not forward the default favicon callback.
            // Install on our owned client and preserve its cursor relay explicitly.
            client.removeDisplayHandler();
            client.addDisplayHandler(new CefDisplayHandlerAdapter() {
                @Override public boolean onCursorChange(CefBrowser source, int cursor) {
                    return relay.onCursorChange(source, cursor);
                }
                @Override public void onFaviconURLChange(CefBrowser source, java.util.List<String> urls) {
                    if (source == handle && !closed) favicon.candidates(source.getURL(), urls);
                }
                @Override public void onTitleChange(CefBrowser source, String value) {
                    if (source == handle && !closed) title = value == null ? "" : value;
                }
                @Override public void onAddressChange(CefBrowser source, CefFrame frame, String url) {
                    // Ignore the native bootstrap blank page, but retain redirects,
                    // same-document navigation and failed target URLs for reopening.
                    if (source == handle && !closed && frame.isMain() && url != null
                            && !url.isBlank() && !"about:blank".equals(url)) pendingUrl = url;
                    // Same-document changes (hash links / history.pushState) do not emit onLoadEnd.
                    if (source == handle && !closed && frame.isMain() && !source.isLoading())
                        publishNavigation(url, false);
                }
            });
            client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
                @Override
                public void onBeforeClose(CefBrowser source) {
                    if (source == handle) Minecraft.getInstance().execute(client::dispose);
                }
                @Override
                public void onAfterCreated(CefBrowser source) {
                    if (source != handle) return;
                    nativeCreated = true;
                    if (closed) {
                        Minecraft.getInstance().execute(handle::close);
                        return;
                    }
                    if (Browser.this.mobileMode) {
                        JsonObject uaParams = new JsonObject();
                        uaParams.addProperty("userAgent", MOBILE_USER_AGENT);
                        uaParams.addProperty("platform", "Linux armv8l");
                        handle.getDevToolsClient().executeDevToolsMethod("Emulation.setUserAgentOverride", uaParams.toString())
                                .whenComplete((res, err) -> {
                                    if (err != null && !closed) BrowserAddon.LOGGER.debug("Mobile UA override skipped", err);
                                });
                    }
                    JsonObject params = new JsonObject();
                    params.addProperty("source", NAVIGATION_SCRIPT);
                    handle.getDevToolsClient().executeDevToolsMethod("Page.addScriptToEvaluateOnNewDocument", params.toString())
                            .whenComplete((result, error) -> {
                                if (error != null && !closed) BrowserAddon.LOGGER.warn("Could not install early navigation compatibility", error);
                                Minecraft.getInstance().execute(() -> {
                                    if (closed) return;
                                    if (Browser.this.zoomLevel != 0.0) handle.setZoomLevel(Browser.this.zoomLevel);
                                    navigationReady = true;
                                    handle.loadURL(pendingUrl);
                                });
                            });
                }
                @Override
                public boolean onBeforePopup(CefBrowser source, CefFrame frame, String targetUrl, String targetFrameName) {
                    return openInCurrentPage(source, targetUrl);
                }
            });
            client.addRequestHandler(new CefRequestHandlerAdapter() {
                @Override
                public boolean onBeforeBrowse(CefBrowser source, CefFrame frame, CefRequest request,
                                              boolean userGesture, boolean isRedirect) {
                    if (source != handle || closed || request == null) return false;
                    return interceptNavigation(request.getURL());
                }
                @Override
                public boolean onOpenURLFromTab(CefBrowser source, CefFrame frame, String targetUrl, boolean userGesture) {
                    return openInCurrentPage(source, targetUrl);
                }
            });
        }

        private boolean interceptNavigation(String targetUrl) {
            if (targetUrl == null || targetUrl.isBlank()) return false;
            String lower = targetUrl.toLowerCase(Locale.ROOT);
            if ("about:blank".equals(lower) || lower.startsWith("data:text/html")) return false;
            Predicate<String> interceptor = this.navigationInterceptor;
            if (interceptor == null) return false;
            try {
                return interceptor.test(targetUrl);
            } catch (RuntimeException e) {
                BrowserAddon.LOGGER.warn("Navigation interceptor failed for {}", targetUrl, e);
                return false;
            }
        }

        private boolean openInCurrentPage(CefBrowser source, String targetUrl) {
            if (source != handle) return false;
            if (interceptNavigation(targetUrl)) return true;
            // This is a single-page UI: cancel the invisible native popup and
            // defer navigation until after the CEF callback. Closed screens must
            // not receive an already queued navigation.
            if (!closed && targetUrl != null && !targetUrl.isBlank()) {
                Minecraft.getInstance().execute(() -> {
                    if (!closed) handle.loadURL(targetUrl);
                });
            }
            return true;
        }

        private void publishNavigation(String url, boolean loaded) {
            Minecraft.getInstance().execute(() -> {
                if (closed || url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
                Navigation previous = navigation;
                if (loaded || previous == null || !url.equals(previous.url()))
                    navigation = new Navigation(++navigationSequence, url, title);
            });
        }

        @Override public String pageTitle() { return title; }
        @Override public String sessionUrl() { return pendingUrl; }
        @Override public Identifier favicon() { return favicon.texture(); }
        @Override public Navigation navigation() { return navigation; }

        @Override public int textureId() { return handle.getRenderer().getTextureID(); }

        @Override
        public void render(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
            Identifier texture = handle.getTextureIdentifier();
            if (texture == null || width <= 0 || height <= 0) return;

            int textureWidth = handle.getRenderer().getTextureWidth();
            int textureHeight = handle.getRenderer().getTextureHeight();
            if (textureWidth <= 0 || textureHeight <= 0) return;
            graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0, width, height,
                    textureWidth, textureHeight, textureWidth, textureHeight, -1);
        }

        @Override public void resize(int width, int height) { handle.resize(width, height); }
        @Override public void mouseMove(int x, int y) { handle.sendMouseMove(x, y); }
        @Override public void mousePress(int x, int y, int button) { handle.sendMousePress(x, y, button); }
        @Override public void mouseRelease(int x, int y, int button) { handle.sendMouseRelease(x, y, button); }
        @Override public void mouseWheel(int x, int y, double amount, int modifiers) {
            // BrowserScreen builds a GLFW-style wheel mask; Rinku 26.3 expects SDL bits.
            int sdlModifiers = 0;
            if ((modifiers & 1) != 0) sdlModifiers |= SDLKeycode.SDL_KMOD_LSHIFT;
            if ((modifiers & 2) != 0) sdlModifiers |= SDLKeycode.SDL_KMOD_LCTRL;
            if ((modifiers & 4) != 0) sdlModifiers |= SDLKeycode.SDL_KMOD_LALT;
            handle.sendMouseWheel(x, y, amount, sdlModifiers);
        }
        // The screen passes the native SDL physical key in the first slot.
        @Override public void keyPress(int keyCode, long scanCode, int modifiers) {
            handle.sendKeyPress(keyCode, scanCode, modifiers);
        }
        @Override public void keyRelease(int keyCode, long scanCode, int modifiers) {
            handle.sendKeyRelease(keyCode, scanCode, modifiers);
        }
        @Override public void charTyped(char c, int modifiers) { handle.sendKeyTyped(c, modifiers); }
        @Override public void setFocus(boolean focus) { handle.setFocus(focus); }
        @Override public void loadUrl(String url) {
            pendingUrl = url;
            if (navigationReady && !closed) handle.loadURL(url);
        }
        @Override public void executeJavaScript(String script) {
            if (nativeCreated && !closed && script != null && !script.isBlank()) {
                handle.executeJavaScript(script, currentUrl(), 0);
            }
        }
        @Override public void setZoomLevel(double zoomLevel) {
            this.zoomLevel = zoomLevel;
            if (nativeCreated && !closed) handle.setZoomLevel(zoomLevel);
        }
        @Override public void stopLoad() {
            if (nativeCreated && !closed) handle.stopLoad();
        }
        @Override public boolean isReady() {
            return nativeCreated && !closed
                    && handle.getTextureIdentifier() != null
                    && handle.getRenderer().getTextureWidth() > 0
                    && handle.getRenderer().getTextureHeight() > 0;
        }
        @Override public void setNavigationInterceptor(Predicate<String> interceptor) {
            this.navigationInterceptor = interceptor;
        }
        @Override public String currentUrl() {
            String url = handle.getURL();
            return url == null ? "" : url;
        }
        @Override public boolean canGoBack() { return handle.canGoBack(); }
        @Override public void goBack() { handle.goBack(); }
        @Override public boolean canGoForward() { return handle.canGoForward(); }
        @Override public void goForward() { handle.goForward(); }
        @Override public void reload() { handle.reload(); }
        @Override public boolean isLoading() { return handle.isLoading(); }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            favicon.close();
            // Native close is asynchronous. Disposing the client here issues a
            // second close while creation/teardown may still be in flight.
            // Release it after onBeforeClose has returned to CEF instead.
            if (nativeCreated) handle.close();
        }
    }
}

