package com.mcphone.addon.browser.client;

import com.google.gson.Gson;
import com.mcphone.addon.browser.BrowserAddon;
import net.minecraft.util.Mth;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

/** A bounded URL-only session. Native browsers are always released on screen close. */
final class BrowserSession {
    static final int MAX_TABS = 12;
    private static final Gson JSON = new Gson();
    private final Path path;
    private State saved;

    record State(List<String> urls, int activeTab) {}

    BrowserSession(Path path) {
        this.path = path;
        saved = new State(List.of(), 0);
        if (!Files.isRegularFile(path)) return;
        try (var reader = Files.newBufferedReader(path)) {
            State input = JSON.fromJson(reader, State.class);
            if (input == null || input.urls() == null) return;
            List<String> urls = new ArrayList<>();
            int active = 0;
            for (int i = 0; i < input.urls().size() && urls.size() < MAX_TABS; i++) {
                String url = input.urls().get(i);
                if (!validUrl(url)) continue;
                if (i <= input.activeTab()) active = urls.size();
                urls.add(url);
            }
            saved = new State(List.copyOf(urls), active);
        } catch (IOException | RuntimeException e) {
            BrowserAddon.LOGGER.warn("Could not read browser session {}", path, e);
        }
    }

    State state() { return saved; }

    static boolean validUrl(String url) {
        return "about:blank".equals(url) || BrowserHistory.validUrl(url);
    }

    void save(List<String> urls, int activeTab) {
        State next = new State(List.copyOf(urls), Mth.clamp(activeTab, 0, Math.max(0, urls.size() - 1)));
        if (next.equals(saved)) return;
        try {
            Files.createDirectories(path.getParent());
            Path temp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temp, JSON.toJson(next));
            try { Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING); }
            saved = next;
        } catch (IOException e) {
            BrowserAddon.LOGGER.warn("Could not save browser session {}", path, e);
        }
    }
}
