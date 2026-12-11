package com.pvp_utils.client.NeteaseMusic;

import com.pvp_utils.PVPUtils;
import top.fpsmaster.music.AudioQuality;
import top.fpsmaster.music.QQMusicApi;
import top.fpsmaster.music.SongUrl;
import top.fpsmaster.music.Track;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class QqPlaybackResolver {
    private static final ThreadPoolExecutor IO = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), task -> {
                Thread thread = new Thread(task, "PVPUtils-QQPlaybackURL");
                thread.setDaemon(true);
                return thread;
            });
    private static final ConcurrentHashMap<Request, CompletableFuture<SongUrl>> PENDING = new ConcurrentHashMap<>();

    private QqPlaybackResolver() {
    }

    static SongUrl resolve(QQMusicApi client, Track track) throws IOException, InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException("QQ playback URL cancelled");
        Request key = new Request(client, track.getId(), track.getMid());
        CompletableFuture<SongUrl> created = new CompletableFuture<>();
        CompletableFuture<SongUrl> pending = PENDING.putIfAbsent(key, created);
        if (pending == null) {
            pending = created;
            try {
                created.complete(resolveQualities(client, track));
            } catch (Exception | Error error) {
                created.completeExceptionally(error);
            } finally {
                PENDING.remove(key, created);
            }
        } else {
            PVPUtils.LOGGER.info("[Music] QQ playback URL request joined id={}", track.getId());
        }
        try {
            return pending.get();
        } catch (ExecutionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof InterruptedException interrupted) throw interrupted;
            if (cause instanceof IOException io) throw io;
            if (cause instanceof Error fatal) throw fatal;
            throw new IOException("QQ playback URL failed", cause);
        }
    }

    private static SongUrl resolveQualities(QQMusicApi client, Track track) throws IOException, InterruptedException {
        SongUrl preferred = null;
        IOException firstFailure = null;
        try {
            preferred = attempt(client, track, AudioQuality.HIGH);
            if (preferred.getAvailable()) return preferred;
        } catch (IOException error) {
            firstFailure = error;
        }
        PVPUtils.LOGGER.info("[Music] QQ playback URL falling back id={} quality=STANDARD reason={}",
                track.getId(), firstFailure == null ? preferred.getReason() : MusicDiagnostics.failure(firstFailure));
        try {
            SongUrl standard = attempt(client, track, AudioQuality.STANDARD);
            if (standard.getAvailable() || preferred == null) return standard;
            return standard.getReason() == null || standard.getReason().isBlank() ? preferred : standard;
        } catch (IOException error) {
            if (preferred != null) return preferred;
            if (firstFailure != null) error.addSuppressed(firstFailure);
            throw error;
        }
    }

    private static SongUrl attempt(QQMusicApi client, Track track, AudioQuality quality)
            throws IOException, InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException("QQ playback URL cancelled");
        long started = System.nanoTime();
        Future<SongUrl> pending;
        try {
            pending = IO.submit(() -> client.getSongUrl(track, quality));
        } catch (RejectedExecutionException error) {
            throw new IOException("QQ playback URL requests are busy", error);
        }
        try {
            SongUrl result = pending.get(8, TimeUnit.SECONDS);
            if (result == null) throw new IOException("Empty QQ playback URL response");
            PVPUtils.LOGGER.info("[Music] QQ playback URL attempt id={} quality={} durationMs={} available={} reason={}",
                    track.getId(), quality, MusicDiagnostics.milliseconds(started), result.getAvailable(), result.getReason());
            return result;
        } catch (TimeoutException error) {
            PVPUtils.LOGGER.warn("[Music] QQ playback URL timed out id={} quality={} durationMs={}",
                    track.getId(), quality, MusicDiagnostics.milliseconds(started));
            throw new HttpTimeoutException("QQ playback URL timed out");
        } catch (ExecutionException error) {
            PVPUtils.LOGGER.warn("[Music] QQ playback URL failed id={} quality={} durationMs={} error={}",
                    track.getId(), quality, MusicDiagnostics.milliseconds(started), MusicDiagnostics.failure(error));
            if (error.getCause() instanceof InterruptedException interrupted) throw interrupted;
            if (error.getCause() instanceof Error fatal) throw fatal;
            throw new IOException("QQ playback URL request failed", error.getCause());
        } finally {
            if (!pending.isDone()) pending.cancel(true);
            IO.purge();
        }
    }

    private record Request(QQMusicApi client, String id, String mid) {
    }
}
