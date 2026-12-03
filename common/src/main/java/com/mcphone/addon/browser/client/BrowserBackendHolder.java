package com.mcphone.addon.browser.client;

import com.mcphone.addon.browser.BrowserAddon;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;

/**
 * Shared lazy holder for the Chromium backend so fullscreen {@link BrowserScreen}
 * and embedded {@link com.mcphone.addon.browser.api.WebViewApi} reuse one backend instance.
 */
public final class BrowserBackendHolder {
    private static final IBrowserBackend INSTANCE = create();

    private BrowserBackendHolder() {}

    public static boolean isRinkuInstalled() {
        return ModList.get().isLoaded("rinku");
    }

    public static IBrowserBackend get() {
        return INSTANCE;
    }

    private static IBrowserBackend create() {
        if (ModList.get().isLoaded("rinku")) {
            try {
                return new RinkuBackend();
            } catch (RuntimeException | LinkageError e) {
                BrowserAddon.LOGGER.error("Could not load Rinku", e);
            }
        }
        return new IBrowserBackend() {
            @Override public boolean isAvailable() { return false; }
            @Override public Component unavailableReason() {
                return Component.translatable("mcphonebrowser.browser.no_backend");
            }
            @Override public IBrowser create(String url, int width, int height) { return null; }
        };
    }
}
