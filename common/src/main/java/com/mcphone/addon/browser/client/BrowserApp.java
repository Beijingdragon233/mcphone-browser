package com.mcphone.addon.browser.client;

import com.mcphone.addon.browser.BrowserAddon;
import com.november.mcphone.api.client.app.IPhoneApp;
import com.november.mcphone.api.client.app.RequiredMod;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.util.List;

/** Discovered by MCphone through its public application SPI. */
public final class BrowserApp implements IPhoneApp {
    @Override public Identifier getId() {
        return Identifier.fromNamespaceAndPath(BrowserAddon.MODID, "browser");
    }
    @Override public Component getDisplayName() {
        return Component.translatable("mcphonebrowser.app.browser");
    }
    @Override public Identifier getIconTexture() {
        return Identifier.fromNamespaceAndPath(BrowserAddon.MODID, "textures/app/browser.png");
    }
    @Override public List<RequiredMod> requiredMods() {
        return List.of(new RequiredMod("rinku", "Rinku"));
    }
    @Override public void onPress() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreenAndShow(new BrowserScreen(mc.gui.screen()));
    }
    @Override public boolean opensInsidePhone() { return false; }
    @Override public String getVersion() { return "1.2.0"; }
    @Override public String getAuthor() { return "Beijingdragon233"; }
    @Override public String getDescription() {
        return Component.translatable("mcphonebrowser.app.browser.desc").getString();
    }
}
