package com.mcphone.addon.browser.api;

import java.util.function.Predicate;

/**
 * Configuration for creating an embedded Chromium WebView inside a phone/tablet UI region.
 * Pure Java data holder with no Chromium/Rinku types exposed.
 */
public final class WebViewOptions {
    public static final int MIN_PIXEL_SIZE = 64;
    public static final int MAX_PIXEL_WIDTH = 3840;
    public static final int MAX_PIXEL_HEIGHT = 2160;

    private final String initialUrl;
    private final String initialHtml;
    private final String baseUrl;
    private final int pixelWidth;
    private final int pixelHeight;
    private final boolean mobileMode;
    private final double zoomLevel;
    private final Predicate<String> navigationInterceptor;

    private WebViewOptions(Builder builder) {
        this.initialUrl = builder.initialUrl == null || builder.initialUrl.isBlank()
                ? "about:blank"
                : builder.initialUrl;
        this.initialHtml = builder.initialHtml;
        this.baseUrl = builder.baseUrl == null ? "" : builder.baseUrl;
        this.pixelWidth = Math.max(MIN_PIXEL_SIZE, Math.min(MAX_PIXEL_WIDTH, builder.pixelWidth));
        this.pixelHeight = Math.max(MIN_PIXEL_SIZE, Math.min(MAX_PIXEL_HEIGHT, builder.pixelHeight));
        this.mobileMode = builder.mobileMode;
        this.zoomLevel = builder.zoomLevel;
        this.navigationInterceptor = builder.navigationInterceptor;
    }

    public static Builder ofUrl(String url) {
        return new Builder().initialUrl(url);
    }

    public static Builder ofHtml(String html, String baseUrl) {
        return new Builder().initialHtml(html, baseUrl);
    }

    public String initialUrl() { return initialUrl; }
    public String initialHtml() { return initialHtml; }
    public String baseUrl() { return baseUrl; }
    public int pixelWidth() { return pixelWidth; }
    public int pixelHeight() { return pixelHeight; }
    public boolean mobileMode() { return mobileMode; }
    public double zoomLevel() { return zoomLevel; }
    public Predicate<String> navigationInterceptor() { return navigationInterceptor; }

    public static final class Builder {
        private String initialUrl = "about:blank";
        private String initialHtml;
        private String baseUrl = "";
        private int pixelWidth = 420;
        private int pixelHeight = 640;
        private boolean mobileMode = true;
        private double zoomLevel = 0.0;
        private Predicate<String> navigationInterceptor;

        public Builder initialUrl(String url) {
            this.initialUrl = url;
            this.initialHtml = null;
            return this;
        }

        public Builder initialHtml(String html, String baseUrl) {
            this.initialHtml = html;
            this.baseUrl = baseUrl;
            return this;
        }

        public Builder size(int pixelWidth, int pixelHeight) {
            this.pixelWidth = pixelWidth;
            this.pixelHeight = pixelHeight;
            return this;
        }

        public Builder mobileMode(boolean mobileMode) {
            this.mobileMode = mobileMode;
            return this;
        }

        public Builder zoomLevel(double zoomLevel) {
            this.zoomLevel = zoomLevel;
            return this;
        }

        public Builder navigationInterceptor(Predicate<String> navigationInterceptor) {
            this.navigationInterceptor = navigationInterceptor;
            return this;
        }

        public WebViewOptions build() {
            return new WebViewOptions(this);
        }
    }
}
