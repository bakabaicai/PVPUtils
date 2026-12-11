package com.pvp_utils.client.NeteaseMusic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.pvp_utils.PVPUtils;
import top.fpsmaster.music.MusicSource;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

final class QqMusicPlaylists {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private QqMusicPlaylists() {
    }

    static List<Playlist> userPlaylists(String musicid, String musicKey, Consumer<List<Playlist>> update)
            throws IOException, InterruptedException {
        if (musicid == null || musicid.isBlank() || musicKey == null || musicKey.isBlank()) return List.of();
        LinkedHashMap<String, Playlist> result = new LinkedHashMap<>();
        IOException failure;
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<IOException> created = executor.submit(() -> loadPages(musicid, musicKey, false, result, update));
            Future<IOException> collected = executor.submit(() -> loadPages(musicid, musicKey, true, result, update));
            try {
                failure = created.get();
                IOException other = collected.get();
                if (failure == null) failure = other;
                else if (other != null) failure.addSuppressed(other);
            } catch (ExecutionException error) {
                throw new IOException("QQ playlist loading failed", error.getCause());
            } catch (InterruptedException error) {
                created.cancel(true);
                collected.cancel(true);
                throw error;
            }
        }
        if (result.isEmpty() && failure != null) throw failure;
        return new ArrayList<>(result.values());
    }

    private static IOException loadPages(String musicid, String musicKey, boolean collected,
                                         LinkedHashMap<String, Playlist> result, Consumer<List<Playlist>> update)
            throws InterruptedException {
        String user = URLEncoder.encode(musicid, StandardCharsets.UTF_8);
        String category = collected ? "collected" : "created";
        try {
            for (int offset = 0; offset < 2000; offset += 100) {
                String url = collected
                        ? "https://c.y.qq.com/fav/fcgi-bin/fcg_get_profile_order_asset.fcg?ct=20&cid=205360956&userid="
                        + user + "&reqtype=3&sin=" + offset + "&ein=" + (offset + 99) + "&format=json"
                        : "https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostuin=" + user
                        + "&sin=" + offset + "&size=100&g_tk=5381&loginUin=" + user
                        + "&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0";
                JsonObject root = request(url, musicid, musicKey);
                JsonObject data = object(root, "data");
                JsonArray list = array(data, collected ? "cdlist" : "disslist");
                synchronized (result) {
                    add(result, list, collected ? "" : text(data, "hostname"));
                    PVPUtils.LOGGER.info("[Music] QQ playlists page category={} offset={} received={} total={}",
                            category, offset, list.size(), result.size());
                    update.accept(List.copyOf(result.values()));
                }
                if (list.size() < 100) break;
            }
            return null;
        } catch (IOException error) {
            PVPUtils.LOGGER.warn("[Music] QQ playlists failed category={} error={}", category, MusicDiagnostics.failure(error));
            return error;
        }
    }

    private static JsonObject request(String url, String musicid, String musicKey) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(8))
                .header("Referer", "https://y.qq.com/portal/profile.html")
                .header("User-Agent", "Mozilla/5.0")
                .header("Cookie", "uin=" + musicid + "; qqmusic_uin=" + musicid
                        + "; qm_keyst=" + musicKey + "; qqmusic_key=" + musicKey)
                .GET().build();
        long started = System.nanoTime();
        HttpResponse<String> response;
        try {
            response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException | InterruptedException error) {
            PVPUtils.LOGGER.warn("[Music] QQ HTTP failed target={} durationMs={} error={}",
                    MusicDiagnostics.target(url), MusicDiagnostics.milliseconds(started), MusicDiagnostics.failure(error));
            throw error;
        }
        PVPUtils.LOGGER.info("[Music] QQ HTTP target={} status={} durationMs={}",
                MusicDiagnostics.target(url), response.statusCode(), MusicDiagnostics.milliseconds(started));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("QQ playlists HTTP " + response.statusCode());
        }
        try {
            String body = response.body().strip();
            if (!body.startsWith("{")) {
                int start = body.indexOf('(');
                int end = body.lastIndexOf(')');
                if (start < 0 || end <= start) throw new IOException("Invalid QQ playlist response");
                body = body.substring(start + 1, end);
            }
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            String code = text(root, "code");
            if (!code.equals("0")) {
                PVPUtils.LOGGER.warn("[Music] QQ API rejected target={} code={}", MusicDiagnostics.target(url), code);
                throw new IOException("QQ playlists code=" + code);
            }
            return root;
        } catch (RuntimeException error) {
            throw new IOException("Invalid QQ playlist response", error);
        }
    }

    private static void add(LinkedHashMap<String, Playlist> target, JsonArray list, String creator) {
        for (var element : list) {
            if (!element.isJsonObject()) continue;
            JsonObject item = element.getAsJsonObject();
            String id = text(item, "tid", "dissid");
            if (id.isBlank() || id.equals("0")) continue;
            String name = text(item, "diss_name", "dissname", "title");
            String cover = MusicImageUrls.normalize(text(item, "diss_cover", "logo", "picurl"));
            Playlist playlist = new Playlist(0L, name, cover, number(item, "listen_num", "visitnum"),
                    (int) Math.clamp(number(item, "song_cnt", "songnum"), 0L, Integer.MAX_VALUE),
                    creator, MusicSource.QQ, id);
            target.putIfAbsent(playlist.key(), playlist);
        }
    }

    private static JsonObject object(JsonObject parent, String key) throws IOException {
        if (parent != null && parent.has(key) && parent.get(key).isJsonObject()) return parent.getAsJsonObject(key);
        throw new IOException("QQ playlist response is missing " + key);
    }

    private static JsonArray array(JsonObject parent, String key) throws IOException {
        if (parent.has(key) && parent.get(key).isJsonArray()) return parent.getAsJsonArray(key);
        throw new IOException("QQ playlist response is missing " + key);
    }

    private static String text(JsonObject object, String... names) {
        for (String name : names) {
            var value = object.get(name);
            if (value != null && value.isJsonPrimitive()) {
                String text = value.getAsString();
                if (!text.isBlank()) return text;
            }
        }
        return "";
    }

    private static long number(JsonObject object, String... names) {
        try {
            return Long.parseLong(text(object, names));
        } catch (NumberFormatException error) {
            return 0L;
        }
    }
}
