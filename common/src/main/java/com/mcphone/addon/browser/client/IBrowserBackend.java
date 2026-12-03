package com.mcphone.addon.browser.client;

import net.minecraft.network.chat.Component;

import java.util.function.Predicate;

/** 浏览器后端。只有确认联动模组已安装后才能加载它的适配器。 */
public interface IBrowserBackend {

    /** 此时此刻能不能建浏览器（内核装了也可能还在下载原生库） */
    boolean isAvailable();

    /** 未就绪时，打开的界面是否应继续等待。 */
    default boolean isStarting() { return false; }

    /** 不可用时的原因，界面直接显示 */
    Component unavailableReason();

    /** 宽高是真实像素；后端不可用时返回 null，调用方必须判空 */
    IBrowser create(String url, int width, int height);

    /**
     * Create an embedded browser view with optional mobile User-Agent, zoom level, and URL interceptor.
     */
    default IBrowser createEmbedded(String initialUrl, int width, int height,
                                    boolean mobileMode, double zoomLevel,
                                    Predicate<String> navigationInterceptor) {
        IBrowser browser = create(initialUrl, width, height);
        if (browser != null) {
            if (zoomLevel != 0.0) browser.setZoomLevel(zoomLevel);
            if (navigationInterceptor != null) browser.setNavigationInterceptor(navigationInterceptor);
        }
        return browser;
    }
}

