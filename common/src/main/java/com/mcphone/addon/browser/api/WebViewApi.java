package com.mcphone.addon.browser.api;

import com.mcphone.addon.browser.BrowserAddon;
import com.mcphone.addon.browser.client.BrowserBackendHolder;
import com.mcphone.addon.browser.client.BrowserScreen;
import com.mcphone.addon.browser.client.IBrowser;
import com.mcphone.addon.browser.client.IBrowserBackend;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.function.Predicate;

/**
 * Public entry point for embedding Chromium WebViews inside MCphone apps or custom GUI regions.
 *
 * <p>Downstream addons may either compile against {@code mcphone-browser} or invoke these static
 * methods reflectively so {@code mcphone-browser} remains an optional runtime enhancement.</p>
 */
public final class WebViewApi {
    private WebViewApi() {}

    /** True when the Chromium backend mod (Rinku) is installed in this client. */
    public static boolean isBackendInstalled() {
        return BrowserBackendHolder.isRinkuInstalled();
    }

    /** True when Chromium is initialized and ready to create embedded WebView instances right now. */
    public static boolean isAvailable() {
        return BrowserBackendHolder.get().isAvailable();
    }

    /** True when Chromium is installed and still downloading/initializing asynchronously. */
    public static boolean isStarting() {
        IBrowserBackend backend = BrowserBackendHolder.get();
        return !backend.isAvailable() && backend.isStarting();
    }

    /** Human-readable status or error message when {@link #isAvailable()} is false. */
    public static String statusMessage() {
        return BrowserBackendHolder.get().unavailableReason().getString();
    }

    /**
     * Create an embedded WebView according to {@code options}, or return {@code null} if Chromium
     * is not ready yet. Callers should poll {@link #isAvailable()} / {@link #isStarting()} and
     * retry once ready, and MUST call {@link IEmbeddedWebView#close()} when done.
     */
    public static IEmbeddedWebView create(WebViewOptions options) {
        WebViewOptions opts = options != null ? options : WebViewOptions.ofUrl("about:blank").build();
        IBrowserBackend backend = BrowserBackendHolder.get();
        if (!backend.isAvailable()) return null;

        String target = opts.initialHtml() != null
                ? IBrowser.encodeHtmlDataUrl(opts.initialHtml(), opts.baseUrl())
                : opts.initialUrl();
        try {
            IBrowser raw = backend.createEmbedded(
                    target,
                    opts.pixelWidth(),
                    opts.pixelHeight(),
                    opts.mobileMode(),
                    opts.zoomLevel(),
                    opts.navigationInterceptor()
            );
            if (raw == null) return null;
            return new EmbeddedWebViewAdapter(raw, opts.pixelWidth(), opts.pixelHeight());
        } catch (RuntimeException | LinkageError e) {
            BrowserAddon.LOGGER.error("Could not create embedded WebView", e);
            return null;
        }
    }

    /** Reflection-friendly factory for creating an embedded WebView pointing at a URL. */
    public static IEmbeddedWebView create(String initialUrl, int pixelWidth, int pixelHeight,
                                          boolean mobileMode, Predicate<String> navigationInterceptor) {
        return create(WebViewOptions.ofUrl(initialUrl)
                .size(pixelWidth, pixelHeight)
                .mobileMode(mobileMode)
                .navigationInterceptor(navigationInterceptor)
                .build());
    }

    /** Reflection-friendly factory for creating an embedded WebView displaying raw HTML. */
    public static IEmbeddedWebView createHtml(String html, String baseUrl, int pixelWidth, int pixelHeight,
                                              boolean mobileMode, Predicate<String> navigationInterceptor) {
        return create(WebViewOptions.ofHtml(html, baseUrl)
                .size(pixelWidth, pixelHeight)
                .mobileMode(mobileMode)
                .navigationInterceptor(navigationInterceptor)
                .build());
    }

    /** Convenience helper to pop out a URL into the fullscreen {@link BrowserScreen}. */
    public static void openFullscreen(Screen parent, String url) {
        BrowserScreen.openUrl(parent, url);
    }

    private static final class EmbeddedWebViewAdapter implements IEmbeddedWebView {
        private final IBrowser delegate;
        private int pixelWidth;
        private int pixelHeight;
        private volatile boolean closed;

        EmbeddedWebViewAdapter(IBrowser delegate, int pixelWidth, int pixelHeight) {
            this.delegate = delegate;
            this.pixelWidth = pixelWidth;
            this.pixelHeight = pixelHeight;
        }

        private int clampX(int px) { return Math.max(0, Math.min(Math.max(0, pixelWidth - 1), px)); }
        private int clampY(int py) { return Math.max(0, Math.min(Math.max(0, pixelHeight - 1), py)); }

        /** Convert standard GLFW / MCphone button (0=left, 1=right, 2=middle) to BrowserScreen SDL button (1=left, 2=middle, 3=right). */
        private static int toBackendButton(int button) {
            return switch (button) {
                case 0 -> 1;
                case 1 -> 3;
                case 2 -> 2;
                default -> Math.max(1, button + 1);
            };
        }

        @Override
        public void render(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
            if (closed || graphics == null || width <= 0 || height <= 0) return;
            delegate.render(graphics, x, y, width, height);
        }

        @Override
        public void resize(int width, int height) {
            if (closed) return;
            int w = Math.max(WebViewOptions.MIN_PIXEL_SIZE, Math.min(WebViewOptions.MAX_PIXEL_WIDTH, width));
            int h = Math.max(WebViewOptions.MIN_PIXEL_SIZE, Math.min(WebViewOptions.MAX_PIXEL_HEIGHT, height));
            if (w == this.pixelWidth && h == this.pixelHeight) return;
            this.pixelWidth = w;
            this.pixelHeight = h;
            delegate.resize(w, h);
        }

        @Override public int pixelWidth() { return pixelWidth; }
        @Override public int pixelHeight() { return pixelHeight; }

        @Override
        public void loadUrl(String url) {
            if (!closed && url != null && !url.isBlank()) delegate.loadUrl(url);
        }

        @Override
        public void loadHtml(String html, String baseUrl) {
            if (!closed) delegate.loadHtml(html, baseUrl);
        }

        @Override
        public void executeJavaScript(String script) {
            if (!closed && script != null && !script.isBlank()) delegate.executeJavaScript(script);
        }

        @Override
        public void setZoomLevel(double zoomLevel) {
            if (!closed) delegate.setZoomLevel(zoomLevel);
        }

        @Override
        public void mouseMove(int pixelX, int pixelY) {
            if (!closed) delegate.mouseMove(clampX(pixelX), clampY(pixelY));
        }

        @Override
        public void mousePress(int pixelX, int pixelY, int button) {
            if (!closed) delegate.mousePress(clampX(pixelX), clampY(pixelY), toBackendButton(button));
        }

        @Override
        public void mouseRelease(int pixelX, int pixelY, int button) {
            if (!closed) delegate.mouseRelease(clampX(pixelX), clampY(pixelY), toBackendButton(button));
        }

        @Override
        public void mouseWheel(int pixelX, int pixelY, double amount, int modifiers) {
            if (!closed) delegate.mouseWheel(clampX(pixelX), clampY(pixelY), amount, modifiers);
        }

        @Override
        public void keyPress(int keyCode, long scanCode, int modifiers) {
            if (!closed) delegate.keyPress(keyCode, scanCode, modifiers);
        }

        @Override
        public void keyRelease(int keyCode, long scanCode, int modifiers) {
            if (!closed) delegate.keyRelease(keyCode, scanCode, modifiers);
        }

        @Override
        public void charTyped(char c, int modifiers) {
            if (!closed) delegate.charTyped(c, modifiers);
        }

        @Override
        public void setFocus(boolean focus) {
            if (!closed) delegate.setFocus(focus);
        }

        @Override public boolean canGoBack() { return !closed && delegate.canGoBack(); }
        @Override public void goBack() { if (!closed) delegate.goBack(); }
        @Override public boolean canGoForward() { return !closed && delegate.canGoForward(); }
        @Override public void goForward() { if (!closed) delegate.goForward(); }
        @Override public void reload() { if (!closed) delegate.reload(); }
        @Override public void stopLoad() { if (!closed) delegate.stopLoad(); }
        @Override public boolean isLoading() { return !closed && delegate.isLoading(); }
        @Override public boolean isReady() { return !closed && delegate.isReady(); }
        @Override public String currentUrl() { return closed ? "" : delegate.currentUrl(); }
        @Override public String pageTitle() { return closed ? "" : delegate.pageTitle(); }

        @Override
        public void setNavigationInterceptor(Predicate<String> interceptor) {
            if (!closed) delegate.setNavigationInterceptor(interceptor);
        }

        @Override public boolean isClosed() { return closed; }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            try {
                delegate.close();
            } catch (RuntimeException | LinkageError e) {
                BrowserAddon.LOGGER.error("Could not close embedded WebView", e);
            }
        }
    }
}
