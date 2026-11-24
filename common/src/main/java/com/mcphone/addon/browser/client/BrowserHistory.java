package com.mcphone.addon.browser.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mcphone.addon.browser.BrowserAddon;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Client-thread model, bounded storage and ordered atomic writes on a worker. */
final class BrowserHistory {
    static final int LIMIT = 1000;
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MCphone-browser-history");
        t.setDaemon(true);
        return t;
    });
    private static final Map<Path, BrowserHistory> STORES = new HashMap<>();
    private final Path path;
    private final List<Entry> entries = new ArrayList<>();
    private CompletableFuture<Void> pending = CompletableFuture.completedFuture(null);

    record Entry(String url, String title, long visitedAt) {}

    static BrowserHistory at(Path path) {
        return STORES.computeIfAbsent(path.toAbsolutePath().normalize(), BrowserHistory::new);
    }

    private BrowserHistory(Path path) {
        this.path = path;
        if (!Files.isRegularFile(path)) return;
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Entry[] saved = JSON.fromJson(reader, Entry[].class);
            if (saved != null) for (Entry e : saved) {
                if (e != null && validUrl(e.url()) && e.visitedAt() > 0)
                    entries.add(new Entry(e.url(), cleanTitle(e.title(), e.url()), e.visitedAt()));
                if (entries.size() == LIMIT) break;
            }
        } catch (IOException | RuntimeException e) {
            BrowserAddon.LOGGER.warn("Could not read browser history {}", path, e);
        }
    }

    List<Entry> entries() { return List.copyOf(entries); }

    void record(String url, String title) {
        if (!validUrl(url)) return;
        // Consecutive reports of the same page (reload / callbacks) occupy one row.
        if (!entries.isEmpty() && entries.getFirst().url().equals(url)) entries.removeFirst();
        entries.addFirst(new Entry(url, cleanTitle(title, url), System.currentTimeMillis()));
        if (entries.size() > LIMIT) entries.subList(LIMIT, entries.size()).clear();
        save();
    }

    void clear() { entries.clear(); save(); }

    CompletableFuture<Void> pendingWrite() { return pending; }

    private void save() {
        String snapshot = JSON.toJson(entries);
        pending = CompletableFuture.runAsync(() -> {
            Path temp = path.resolveSibling(path.getFileName() + ".tmp");
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(temp, snapshot, StandardCharsets.UTF_8);
                try { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException e) { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING); }
            } catch (IOException e) {
                BrowserAddon.LOGGER.warn("Could not save browser history {}", path, e);
            }
        }, WRITER);
    }

    static boolean validUrl(String url) {
        if (url == null || url.length() > 8192) return false;
        try {
            var uri = java.net.URI.create(url);
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException e) { return false; }
    }

    private static String cleanTitle(String title, String url) {
        if (title == null || title.isBlank()) return url;
        return title.substring(0, Math.min(512, title.length()));
    }
}
