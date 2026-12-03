package com.mcphone.addon.browser.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * 一个已经打开的浏览器。方法签名里不许出现 MCEF / JCEF 类型，换后端时只改 {@link RinkuBackend}。
 * 页面绘制由后端负责：GL 纹理 id 与四边形的版本差异都关在 {@link RinkuBackend} 里。
 */
public interface IBrowser {

    /** 每帧都可能变，每次绘制前重新取，别缓存 */
    int textureId();

    /** 把当前页面画到界面画布上。坐标是 GUI 缩放后的坐标 */
    void render(GuiGraphicsExtractor g, int x, int y, int width, int height);

    /** 单位是真实像素，不是 GUI 缩放后的坐标，传错画面会糊 */
    void resize(int width, int height);

    // 以下输入坐标同样是相对浏览器左上角的真实像素

    void mouseMove(int x, int y);

    void mousePress(int x, int y, int button);

    void mouseRelease(int x, int y, int button);

    /** modifiers 用 GLFW 掩码（SHIFT=1 / CTRL=2 / ALT=4），必须传真值，写死 0 会让 Ctrl+滚轮缩放静默失效 */
    void mouseWheel(int x, int y, double amount, int modifiers);

    void keyPress(int keyCode, long scanCode, int modifiers);

    void keyRelease(int keyCode, long scanCode, int modifiers);

    /** 与 keyPress 分开：字符输入要经过输入法与键盘布局 */
    void charTyped(char c, int modifiers);

    /** 没有焦点时网页里的输入框不会闪光标 */
    void setFocus(boolean focus);

    void loadUrl(String url);

    default void loadHtml(String html, String baseUrl) {
        loadUrl(encodeHtmlDataUrl(html, baseUrl));
    }

    default void executeJavaScript(String script) {}

    default void setZoomLevel(double zoomLevel) {}

    default void stopLoad() {}

    default boolean isReady() { return textureId() > 0; }

    default void setNavigationInterceptor(Predicate<String> interceptor) {}

    /** Convert an HTML document or fragment into a UTF-8 base64 data URL with optional base href. */
    static String encodeHtmlDataUrl(String html, String baseUrl) {
        String raw = html == null ? "" : html;
        String lower = raw.toLowerCase(Locale.ROOT);
        String baseTag = "";
        if (baseUrl != null) {
            String trimmed = baseUrl.trim();
            String bl = trimmed.toLowerCase(Locale.ROOT);
            if ((bl.startsWith("http://") || bl.startsWith("https://")) && !lower.contains("<base ")) {
                baseTag = "<base href=\"" + trimmed.replace("\"", "&quot;") + "\">";
            }
        }
        String charsetTag = lower.contains("charset") ? "" : "<meta charset=\"utf-8\">";
        String inject = charsetTag + baseTag;

        String doc;
        if (lower.contains("<html")) {
            if (!inject.isEmpty()) {
                int headIdx = lower.indexOf("<head");
                if (headIdx >= 0) {
                    int headEnd = raw.indexOf('>', headIdx);
                    doc = headEnd >= 0
                            ? raw.substring(0, headEnd + 1) + inject + raw.substring(headEnd + 1)
                            : raw;
                } else {
                    int htmlIdx = lower.indexOf("<html");
                    int htmlEnd = raw.indexOf('>', htmlIdx);
                    doc = htmlEnd >= 0
                            ? raw.substring(0, htmlEnd + 1) + "<head>" + inject + "</head>" + raw.substring(htmlEnd + 1)
                            : raw;
                }
            } else {
                doc = raw;
            }
        } else {
            doc = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                    + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1.0\">"
                    + baseTag
                    + "</head><body>" + raw + "</body></html>";
        }
        String b64 = Base64.getEncoder().encodeToString(doc.getBytes(StandardCharsets.UTF_8));
        return "data:text/html;charset=utf-8;base64," + b64;
    }

    /** 刚建好还没加载时可能是空串 */
    String currentUrl();

    /** Address to reopen, including navigation requested before native creation completes. */
    default String sessionUrl() { return currentUrl(); }

    default String pageTitle() { return currentUrl(); }

    default net.minecraft.resources.Identifier favicon() { return null; }

    /** Last committed top-level navigation; subframes and failed loads are excluded. */
    default Navigation navigation() { return null; }

    record Navigation(long sequence, String url, String title) {}

    boolean canGoBack();

    void goBack();

    boolean canGoForward();

    void goForward();

    void reload();

    boolean isLoading();

    /** 必须调用：背后是真的 Chromium 渲染进程，不关会一直在后台活着 */
    void close();
}

