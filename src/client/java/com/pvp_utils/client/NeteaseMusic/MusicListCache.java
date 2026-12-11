package com.pvp_utils.client.NeteaseMusic;

import com.pvp_utils.PVPUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class MusicListCache<K, T> {
    private final String name;
    private final long lifetimeNanos;
    private final int capacity;
    private final Map<K, Entry<T>> entries = new LinkedHashMap<>(16, 0.75f, true);

    MusicListCache(String name, long lifetimeSeconds, int capacity) {
        this.name = name;
        this.lifetimeNanos = TimeUnit.SECONDS.toNanos(lifetimeSeconds);
        this.capacity = capacity;
    }

    List<T> get(K key, boolean force, Consumer<List<T>> update, Loader<T> loader)
            throws IOException, InterruptedException {
        Entry<T> entry;
        CompletableFuture<List<T>> pending;
        Subscription<T> subscription = new Subscription<>(update);
        List<T> snapshot;
        long version;
        boolean load;
        synchronized (this) {
            entry = entries.computeIfAbsent(key, ignored -> new Entry<>());
            snapshot = entry.partial != null ? entry.partial : entry.cached;
            version = entry.version;
            if (!force && entry.pending == null && entry.cached != null && System.nanoTime() < entry.expiresAt) {
                pending = null;
                load = false;
                PVPUtils.LOGGER.info("[Music] playlist cache hit kind={} count={}", name, entry.cached.size());
            } else {
                load = entry.pending == null;
                if (load) {
                    entry.pending = new CompletableFuture<>();
                    entry.partial = null;
                }
                pending = entry.pending;
                entry.listeners.add(subscription);
                PVPUtils.LOGGER.info("[Music] playlist request kind={} action={} force={}",
                        name, load ? "load" : "join", force);
                trim();
            }
        }
        if (snapshot != null) notify(entry, subscription, version, snapshot);
        if (pending == null) {
            if (entry.invalidated) throw new IOException("Music playlist cache invalidated");
            return snapshot;
        }
        if (load) {
            try {
                Entry<T> current = entry;
                List<T> result = List.copyOf(loader.load(partial -> publish(key, current, List.copyOf(partial))));
                synchronized (this) {
                    if (entries.get(key) == entry) {
                        entry.cached = result;
                        entry.expiresAt = System.nanoTime() + lifetimeNanos;
                        entry.partial = null;
                        entry.pending = null;
                        entry.listeners.clear();
                        trim();
                    }
                }
                pending.complete(result);
            } catch (Exception | Error error) {
                synchronized (this) {
                    if (entries.get(key) == entry) {
                        entry.pending = null;
                        entry.partial = null;
                        entry.listeners.clear();
                        trim();
                    }
                }
                pending.completeExceptionally(error);
            }
        }
        try {
            List<T> result = pending.get();
            if (entry.invalidated) throw new IOException("Music playlist cache invalidated");
            return result;
        } catch (ExecutionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof InterruptedException interrupted) throw interrupted;
            if (cause instanceof IOException io) throw io;
            if (cause instanceof Error fatal) throw fatal;
            throw new IOException("Music playlist request failed", cause);
        } finally {
            synchronized (subscription) {
                subscription.active = false;
            }
            synchronized (this) {
                entry.listeners.remove(subscription);
            }
        }
    }

    void clear() {
        List<CompletableFuture<List<T>>> pending = new ArrayList<>();
        synchronized (this) {
            for (Entry<T> entry : entries.values()) {
                entry.invalidated = true;
                entry.listeners.clear();
                if (entry.pending != null) pending.add(entry.pending);
            }
            entries.clear();
        }
        for (CompletableFuture<List<T>> request : pending) {
            request.completeExceptionally(new IOException("Music playlist cache invalidated"));
        }
    }

    private void publish(K key, Entry<T> entry, List<T> partial) {
        List<Subscription<T>> listeners;
        long version;
        synchronized (this) {
            if (entries.get(key) != entry) return;
            entry.partial = partial;
            version = ++entry.version;
            listeners = List.copyOf(entry.listeners);
        }
        for (Subscription<T> listener : listeners) notify(entry, listener, version, partial);
    }

    private void notify(Entry<T> entry, Subscription<T> subscription, long version, List<T> snapshot) {
        synchronized (subscription) {
            if (entry.invalidated || !subscription.active || version <= subscription.delivered) return;
            subscription.delivered = version;
            try {
                subscription.update.accept(snapshot);
            } catch (RuntimeException error) {
                PVPUtils.LOGGER.warn("[Music] playlist update failed kind={} error={}", name, MusicDiagnostics.failure(error));
            }
        }
    }

    private void trim() {
        var iterator = entries.entrySet().iterator();
        while (entries.size() > capacity && iterator.hasNext()) {
            if (iterator.next().getValue().pending == null) iterator.remove();
        }
    }

    interface Loader<T> {
        List<T> load(Consumer<List<T>> update) throws Exception;
    }

    private static final class Subscription<T> {
        private final Consumer<List<T>> update;
        private long delivered = -1;
        private volatile boolean active = true;

        private Subscription(Consumer<List<T>> update) {
            this.update = update;
        }
    }

    private static final class Entry<T> {
        private List<T> cached;
        private List<T> partial;
        private long expiresAt;
        private CompletableFuture<List<T>> pending;
        private long version;
        private volatile boolean invalidated;
        private final List<Subscription<T>> listeners = new ArrayList<>();
    }
}
