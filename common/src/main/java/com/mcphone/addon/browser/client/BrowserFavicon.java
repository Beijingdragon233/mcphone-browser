package com.mcphone.addon.browser.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;

/** Small, bounded background icon downloads; GPU changes stay on the client thread. */
final class BrowserFavicon implements AutoCloseable {
    private static final int MAX_BYTES = 256 * 1024;
    private static final AtomicInteger IDS = new AtomicInteger();
    private static final ExecutorService WORKER = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "MCphone-favicon"); t.setDaemon(true); return t;
    });
    private final Identifier id = Identifier.fromNamespaceAndPath("mcphonebrowser", "favicon/" + IDS.incrementAndGet());
    private volatile boolean closed;
    private long generation;
    private String page = "", requested = "";
    private boolean registered, explicit;
    private Future<?> pending;

    Identifier texture() { return registered ? id : null; }

    void page(String url) { Minecraft.getInstance().execute(() -> {
        if (closed || Objects.equals(page, url)) return;
        page = url; requested = ""; explicit = false; generation++;
        if (pending != null) pending.cancel(true);
        release();
    }); }

    void candidates(String url, List<String> candidates) {
        List<String> copy = candidates == null ? List.of() : List.copyOf(candidates);
        Minecraft.getInstance().execute(() -> {
            if (closed || !Objects.equals(page, url)) return;
            for (String candidate : copy) {
                if (supported(candidate)) { explicit = true; request(candidate); return; }
            }
        });
    }

    void fallback(String url) { Minecraft.getInstance().execute(() -> {
        if (closed || explicit || !Objects.equals(page, url) || !BrowserHistory.validUrl(url)) return;
        try { request(URI.create(url).resolve("/favicon.ico").toString()); }
        catch (IllegalArgumentException ignored) {}
    }); }

    private static boolean supported(String url) {
        return url != null && (BrowserHistory.validUrl(url) || (url.startsWith("data:image/") && url.length() <= MAX_BYTES * 2));
    }

    private void request(String url) {
        if (!supported(url) || requested.equals(url)) return;
        requested = url;
        long token = ++generation;
        if (pending != null) pending.cancel(true);
        pending = WORKER.submit(() -> {
            try {
                BufferedImage decoded = decode(download(url));
                if (decoded == null) return;
                // Only a 16x16 ARGB buffer crosses into the render thread.
                BufferedImage icon = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
                var graphics = icon.createGraphics();
                graphics.drawImage(decoded, 0, 0, 16, 16, null); graphics.dispose();
                int[] pixels = icon.getRGB(0, 0, 16, 16, null, 0, 16);
                Minecraft.getInstance().execute(() -> {
                    if (closed || token != generation) return;
                    NativeImage image = new NativeImage(16, 16, false);
                    for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) image.setPixel(x, y, pixels[y * 16 + x]);
                    DynamicTexture texture = new DynamicTexture(() -> "MCphone favicon", image);
                    Minecraft.getInstance().getTextureManager().register(id, texture);
                    registered = true;
                });
            } catch (IOException | RuntimeException ignored) { /* The tab draws a letter fallback. */ }
        });
    }

    private static byte[] download(String url) throws IOException {
        if (url.startsWith("data:")) {
            int comma = url.indexOf(',');
            if (comma < 0 || !url.substring(0, comma).endsWith(";base64")) throw new IOException("Unsupported icon data");
            byte[] data = Base64.getDecoder().decode(url.substring(comma + 1));
            if (data.length > MAX_BYTES) throw new IOException("Icon too large");
            return data;
        }
        for (int redirects = 0; redirects < 4; redirects++) {
            if (!BrowserHistory.validUrl(url)) throw new IOException("Invalid icon URL");
            HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
            c.setConnectTimeout(4000); c.setReadTimeout(4000); c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "MCphoneBrowser/1.1");
            try {
                int status = c.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = c.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing redirect");
                    url = URI.create(url).resolve(location).toString(); continue;
                }
                if (status != 200 || c.getContentLengthLong() > MAX_BYTES) throw new IOException("Icon unavailable");
                try (InputStream in = c.getInputStream()) {
                    byte[] data = in.readNBytes(MAX_BYTES + 1);
                    if (data.length > MAX_BYTES) throw new IOException("Icon too large");
                    return data;
                }
            } finally { c.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }

    private static BufferedImage decode(byte[] data) throws IOException {
        // ICO entries may contain PNG or classic 24/32-bit DIB pixels.
        if (data.length >= 22 && data[0] == 0 && data[1] == 0 && data[2] == 1 && data[3] == 0) {
            ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            int count = Short.toUnsignedInt(b.getShort(4));
            for (int i = 0; i < count && 6 + (i + 1) * 16 <= data.length; i++) {
                int entry = 6 + i * 16, length = b.getInt(entry + 8), offset = b.getInt(entry + 12);
                if (offset < 0 || length <= 0 || offset > data.length - length) continue;
                BufferedImage png = raster(Arrays.copyOfRange(data, offset, offset + length));
                if (png != null) return png;
                if (length < 40 || b.getInt(offset) != 40) continue;
                int w = b.getInt(offset + 4), h = b.getInt(offset + 8) / 2;
                int bits = Short.toUnsignedInt(b.getShort(offset + 14));
                if (w <= 0 || h <= 0 || w > 256 || h > 256 || (bits != 24 && bits != 32) || b.getInt(offset + 16) != 0) continue;
                int stride = ((w * bits + 31) / 32) * 4, start = offset + 40;
                if (40 + stride * h > length) continue;
                BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                boolean alpha = false;
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int p = start + (h - 1 - y) * stride + x * bits / 8;
                    int a = bits == 32 ? Byte.toUnsignedInt(data[p + 3]) : 255; alpha |= a != 0;
                    image.setRGB(x, y, a << 24 | Byte.toUnsignedInt(data[p + 2]) << 16 | Byte.toUnsignedInt(data[p + 1]) << 8 | Byte.toUnsignedInt(data[p]));
                }
                int mask = start + stride * h, maskStride = ((w + 31) / 32) * 4;
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int rgb = image.getRGB(x, y);
                    if (!alpha) rgb |= 0xFF000000;
                    if (mask + maskStride * h <= offset + length && (data[mask + (h - 1 - y) * maskStride + x / 8] & (128 >> (x % 8))) != 0) rgb &= 0xFFFFFF;
                    image.setRGB(x, y, rgb);
                }
                return image;
            }
            return null;
        }
        return raster(data);
    }

    private static BufferedImage raster(byte[] data) throws IOException {
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return null;
            var reader = readers.next();
            try {
                reader.setInput(input);
                if (reader.getWidth(0) > 512 || reader.getHeight(0) > 512) return null;
                return reader.read(0);
            } finally { reader.dispose(); }
        }
    }

    private void release() {
        if (registered) Minecraft.getInstance().getTextureManager().release(id);
        registered = false;
    }
    @Override public void close() {
        closed = true; generation++;
        if (pending != null) pending.cancel(true);
        release();
    }
}
