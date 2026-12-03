package com.mcphone.addon.browser.client;

import com.google.gson.Gson;
import com.mcphone.addon.browser.BrowserAddon;
import net.minecraft.util.Mth;
import java.nio.file.*;
import java.io.IOException;

final class BrowserPreferences {
    int sidebarWidth = 142;
    boolean iconsOnly;

    static BrowserPreferences load(Path path) {
        if (Files.isRegularFile(path)) try (var reader = Files.newBufferedReader(path)) {
            BrowserPreferences prefs = new Gson().fromJson(reader, BrowserPreferences.class);
            if (prefs != null) { prefs.sidebarWidth = Mth.clamp(prefs.sidebarWidth, 76, 320); return prefs; }
        } catch (IOException | RuntimeException e) { BrowserAddon.LOGGER.warn("Could not read browser preferences", e); }
        return new BrowserPreferences();
    }

    void save(Path path) {
        try {
            Files.createDirectories(path.getParent());
            Path temp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temp, new Gson().toJson(this));
            try { Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING); }
        } catch (IOException e) { BrowserAddon.LOGGER.warn("Could not save browser preferences", e); }
    }
}
