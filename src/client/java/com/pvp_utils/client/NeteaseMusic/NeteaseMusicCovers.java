package com.pvp_utils.client.NeteaseMusic;

import com.mojang.blaze3d.platform.NativeImage;
import com.pvp_utils.PVPUtils;
import io.github.humbleui.skija.Image;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class NeteaseMusicCovers {
    public static final int TEXTURE_SIZE = 256;
    private static final int MAX_CACHED_COVERS = 200;
    private static final CoverTexture INVALID = new CoverTexture();
    private static final java.util.concurrent.atomic.AtomicBoolean INVALID_REPORTED = new java.util.concurrent.atomic.AtomicBoolean();

    private static final ExecutorService IO = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "PVPUtils-NeteaseCover");
        thread.setDaemon(true);
        return thread;
    });
    private static final AtomicInteger IDS = new AtomicInteger();
    private static final Map<String, CoverTexture> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, CoverTexture>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CoverTexture> eldest) {
                    if (size() <= MAX_CACHED_COVERS) {
                        return false;
                    }
                    CoverTexture victim = eldest.getValue();
                    if (victim.skiaImage == null && !victim.failed) {
                        return false;
                    }
                    releaseCover(victim);
                    return true;
                }
            });

    private NeteaseMusicCovers() {
    }

    public static Identifier texture(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        CoverTexture cover = cached(url);
        requestMinecraftTexture(cover);
        return cover.location;
    }

    public static Image skiaImage(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        return cached(url).skiaImage;
    }

    public static int accentColor(String url, int fallback) {
        if (url == null || url.isBlank()) {
            return fallback | 0xFF000000;
        }
        CoverTexture cover = cached(url);
        if (!cover.accentResolved && !cover.failed) {
            requestAccentColor(cover);
        }
        int color = cover.accentColor;
        return color == 0 ? fallback | 0xFF000000 : color;
    }

    public static void preload(String url) {
        if (url == null || url.isBlank()) {
            return;
        }
        cached(url);
    }

    public static void clear() {
        synchronized (CACHE) {
            for (CoverTexture cover : CACHE.values()) {
                releaseCover(cover);
            }
            CACHE.clear();
        }
    }

    private static void releaseCover(CoverTexture cover) {
        if (cover.skiaImage != null) {
            try {
                cover.skiaImage.close();
            } catch (Exception ignored) {
            }
            cover.skiaImage = null;
        }
        if (cover.location != null) {
            try {
                Minecraft client = Minecraft.getInstance();
                if (client.getTextureManager() != null) {
                    client.getTextureManager().release(cover.location);
                }
            } catch (Exception ignored) {
            }
            cover.location = null;
        }
    }

    private static CoverTexture cached(String url) {
        String normalized = MusicImageUrls.normalize(url);
        if (normalized.isEmpty()) {
            if (INVALID_REPORTED.compareAndSet(false, true)) {
                PVPUtils.LOGGER.warn("[Music] invalid image URL ignored");
            }
            return INVALID;
        }
        return CACHE.compute(normalized, (key, previous) -> {
            if (previous == null) return request(key, 1);
            if (previous.failed && previous.attempt < 3
                    && MusicDiagnostics.milliseconds(previous.failedAt) >= previous.attempt * 3000L) {
                return request(key, previous.attempt + 1);
            }
            return previous;
        });
    }

    private static CoverTexture request(String url, int attempt) {
        CoverTexture cover = new CoverTexture();
        cover.attempt = attempt;
        PVPUtils.LOGGER.info("[Music] cover queued target={} attempt={}", MusicDiagnostics.target(url), attempt);
        CompletableFuture.supplyAsync(() -> load(url), IO).whenComplete((loaded, throwable) -> {
            if (throwable != null || loaded == null) {
                if (throwable != null) {
                    PVPUtils.LOGGER.warn("[Music] cover task failed target={} attempt={} error={}",
                            MusicDiagnostics.target(url), attempt, MusicDiagnostics.failure(throwable));
                }
                cover.failedAt = System.nanoTime();
                cover.failed = true;
                return;
            }
            cover.encoded = loaded.encoded();
            cover.skiaImage = loaded.skiaImage();
            if (cover.accentRequested) {
                requestAccentColor(cover);
            }
            if (cover.minecraftTextureRequested) {
                requestMinecraftTexture(cover);
            }
        });
        return cover;
    }

    private static LoadedCover load(String url) {
        long started = System.nanoTime();
        long downloaded = started;
        try {
            byte[] bytes = url.startsWith("data:image/") ? decodeDataImage(url) : NeteaseMusicApi.getBytes(url);
            downloaded = System.nanoTime();
            Image image = Image.makeFromEncoded(bytes);
            if (image == null) throw new IllegalArgumentException("Unsupported image");
            PVPUtils.LOGGER.info("[Music] cover ready target={} downloadMs={} decodeMs={} width={} height={}",
                    MusicDiagnostics.target(url), (downloaded - started) / 1_000_000L,
                    MusicDiagnostics.milliseconds(downloaded), image.getWidth(), image.getHeight());
            return new LoadedCover(bytes, image);
        } catch (Exception error) {
            PVPUtils.LOGGER.warn("[Music] cover failed target={} phase={} durationMs={} error={}",
                    MusicDiagnostics.target(url), downloaded == started ? "download" : "decode",
                    MusicDiagnostics.milliseconds(started), MusicDiagnostics.failure(error));
            return null;
        }
    }

    private static void requestAccentColor(CoverTexture cover) {
        byte[] encoded;
        synchronized (cover) {
            cover.accentRequested = true;
            if (cover.accentResolved || cover.accentLoading || cover.encoded == null) {
                return;
            }
            cover.accentLoading = true;
            encoded = cover.encoded;
        }
        CompletableFuture.supplyAsync(() -> MusicCoverColors.extract(encoded), IO).whenComplete((color, throwable) -> {
            synchronized (cover) {
                cover.accentColor = throwable == null && color != null ? color : 0;
                cover.accentResolved = true;
                cover.accentLoading = false;
            }
        });
    }

    private static void requestMinecraftTexture(CoverTexture cover) {
        byte[] encoded;
        synchronized (cover) {
            cover.minecraftTextureRequested = true;
            if (cover.location != null || cover.minecraftTextureLoading || cover.encoded == null) {
                return;
            }
            cover.minecraftTextureLoading = true;
            encoded = cover.encoded;
        }
        CompletableFuture.supplyAsync(() -> makeNativeImage(encoded), IO).whenComplete((image, throwable) -> {
            if (throwable != null || image == null) {
                synchronized (cover) {
                    cover.minecraftTextureLoading = false;
                }
                return;
            }
            Minecraft.getInstance().execute(() -> {
                Identifier id = Identifier.fromNamespaceAndPath("pvp_utils", "netease_music/cover_" + IDS.incrementAndGet());
                DynamicTexture texture = new DynamicTexture(() -> id.toString(), image);
                Minecraft.getInstance().getTextureManager().register(id, texture);
                synchronized (cover) {
                    cover.location = id;
                    cover.minecraftTextureLoading = false;
                }
            });
        });
    }

    private static NativeImage makeNativeImage(byte[] bytes) {
        try {
            BufferedImage source = ImageIO.read(new ByteArrayInputStream(bytes));
            if (source == null) {
                return null;
            }
            BufferedImage scaled = new BufferedImage(TEXTURE_SIZE, TEXTURE_SIZE, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = scaled.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                graphics.drawImage(source, 0, 0, TEXTURE_SIZE, TEXTURE_SIZE, null);
            } finally {
                graphics.dispose();
            }
            NativeImage image = new NativeImage(TEXTURE_SIZE, TEXTURE_SIZE, true);
            int[] row = new int[TEXTURE_SIZE];
            for (int y = 0; y < TEXTURE_SIZE; y++) {
                scaled.getRGB(0, y, TEXTURE_SIZE, 1, row, 0, TEXTURE_SIZE);
                for (int x = 0; x < TEXTURE_SIZE; x++) {
                    image.setPixel(x, y, row[x]);
                }
            }
            return image;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static byte[] decodeDataImage(String url) {
        int comma = url.indexOf(',');
        if (comma < 0) {
            return new byte[0];
        }
        return Base64.getDecoder().decode(url.substring(comma + 1));
    }

    private static final class CoverTexture {
        private volatile Identifier location;
        private volatile Image skiaImage;
        private volatile byte[] encoded;
        private volatile boolean failed;
        private volatile long failedAt;
        private int attempt;
        private volatile int accentColor;
        private volatile boolean accentRequested;
        private volatile boolean accentResolved;
        private boolean accentLoading;
        private boolean minecraftTextureRequested;
        private boolean minecraftTextureLoading;
    }

    private record LoadedCover(byte[] encoded, Image skiaImage) {
    }
}
