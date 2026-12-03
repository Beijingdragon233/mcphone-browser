package com.mcphone.addon.browser.api;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.function.Predicate;

/**
 * Public embedded Chromium WebView handle for rendering web content inside an arbitrary
 * rectangular region of any MCphone app or Minecraft GUI screen.
 *
 * <p>No JCEF or Rinku types appear in this API. Callers MUST invoke {@link #close()} when
 * leaving the page or closing the phone UI so the underlying Chromium render view is freed.</p>
 */
public interface IEmbeddedWebView extends AutoCloseable {

    /**
     * Draw the current offscreen Chromium texture into the given GUI-coordinate rectangle.
     * The framebuffer ({@link #pixelWidth()} x {@link #pixelHeight()}) scales smoothly to fit.
     */
    void render(GuiGraphicsExtractor graphics, int x, int y, int width, int height);

    /** Resize the Chromium offscreen framebuffer in real/virtual pixels (clamped to valid range). */
    void resize(int pixelWidth, int pixelHeight);

    /** Current framebuffer width in pixels. */
    int pixelWidth();

    /** Current framebuffer height in pixels. */
    int pixelHeight();

    /** Navigate to a URL (http/https/data/about). */
    void loadUrl(String url);

    /** Render an HTML document or fragment, optionally resolving relative URLs against {@code baseUrl}. */
    void loadHtml(String html, String baseUrl);

    /** Evaluate a JavaScript snippet in the main frame. */
    void executeJavaScript(String script);

    /** Set Chromium zoom level (0.0 = 100%). */
    void setZoomLevel(double zoomLevel);

    // Input coordinates are relative to the top-left of the Chromium framebuffer (0..pixelWidth/Height).
    // Mouse buttons follow standard GLFW / MCphone ModernWidget convention: 0 = left, 1 = right, 2 = middle.

    void mouseMove(int pixelX, int pixelY);

    void mousePress(int pixelX, int pixelY, int button);

    void mouseRelease(int pixelX, int pixelY, int button);

    /** Scroll wheel at the given pixel coordinate. {@code modifiers}: 1 = Shift, 2 = Ctrl, 4 = Alt. */
    void mouseWheel(int pixelX, int pixelY, double amount, int modifiers);

    void keyPress(int keyCode, long scanCode, int modifiers);

    void keyRelease(int keyCode, long scanCode, int modifiers);

    void charTyped(char c, int modifiers);

    void setFocus(boolean focus);

    boolean canGoBack();

    void goBack();

    boolean canGoForward();

    void goForward();

    void reload();

    void stopLoad();

    boolean isLoading();

    /** True once the native browser is created and its texture is ready to draw. */
    boolean isReady();

    String currentUrl();

    String pageTitle();

    /**
     * Register or replace the URL navigation interceptor. Return {@code true} from the predicate
     * to cancel Chromium navigation (e.g., to handle custom schemes such as {@code legado://}).
     */
    void setNavigationInterceptor(Predicate<String> interceptor);

    boolean isClosed();

    @Override
    void close();
}
