package com.pvp_utils.client.NeteaseMusic;

import java.net.URI;
import java.util.Collection;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class MusicDiagnostics {
    private static final AtomicInteger IDS = new AtomicInteger();

    private MusicDiagnostics() {
    }

    static int nextId() {
        return IDS.incrementAndGet();
    }

    static long milliseconds(long start) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }

    static String target(String url) {
        if (url.startsWith("data:")) return "inline-image";
        try {
            URI uri = URI.create(url);
            return uri.getHost() == null ? "invalid-url" : uri.getHost() + uri.getPath();
        } catch (IllegalArgumentException error) {
            return "invalid-url";
        }
    }

    static String failure(Throwable error) {
        Throwable root = error;
        for (int i = 0; i < 10 && root.getCause() != null && root.getCause() != root; i++) {
            root = root.getCause();
        }
        return error.getClass().getSimpleName() + "/" + root.getClass().getSimpleName();
    }

    static long missingCovers(Object result) {
        if (!(result instanceof Collection<?> collection)) return -1;
        return collection.stream().filter(item ->
                item instanceof Playlist playlist && (playlist.coverUrl() == null || playlist.coverUrl().isBlank())
                        || item instanceof Song song && (song.image() == null || song.image().isBlank())).count();
    }
}
