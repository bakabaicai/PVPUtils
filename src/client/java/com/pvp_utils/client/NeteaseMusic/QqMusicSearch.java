package com.pvp_utils.client.NeteaseMusic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.pvp_utils.PVPUtils;
import top.fpsmaster.music.MusicSource;
import top.fpsmaster.music.Track;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class QqMusicSearch {
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final AtomicLong SEARCH_NONCE = new AtomicLong();

    private QqMusicSearch() {
    }

    public static List<Track> search(String keyword, int limit, int page) throws IOException, InterruptedException {
        JsonObject comm = new JsonObject();
        comm.addProperty("uin", "0");
        comm.addProperty("format", "json");
        comm.addProperty("inCharset", "utf-8");
        comm.addProperty("outCharset", "utf-8");
        comm.addProperty("notice", 0);
        comm.addProperty("platform", "h5");
        comm.addProperty("needNewCode", 1);
        comm.addProperty("ct", 23);
        comm.addProperty("cv", 0);
        JsonObject param = new JsonObject();
        param.addProperty("remoteplace", "txt.mqq.all");
        param.addProperty("searchid", System.currentTimeMillis() + Long.toString(SEARCH_NONCE.incrementAndGet()));
        param.addProperty("search_type", 0);
        param.addProperty("query", keyword);
        param.addProperty("page_num", page);
        param.addProperty("num_per_page", limit);
        JsonObject request = new JsonObject();
        request.addProperty("module", "music.search.SearchCgiService");
        request.addProperty("method", "DoSearchForQQMusicDesktop");
        request.add("param", param);
        JsonObject payload = new JsonObject();
        payload.add("comm", comm);
        payload.add("req_0", request);
        CompletableFuture<List<Track>> primary = attempt("u.y.qq.com", payload);
        CompletableFuture<List<Track>> backup = null;
        try {
            try {
                return primary.get(1500, TimeUnit.MILLISECONDS);
            } catch (TimeoutException | ExecutionException error) {
                PVPUtils.LOGGER.info("[Music] QQ search using backup reason={}",
                        error instanceof TimeoutException ? "slow-primary" : "failed-primary");
            }
            backup = attempt("u6.y.qq.com", payload);
            CompletableFuture<List<Track>> firstSuccess = new CompletableFuture<>();
            AtomicInteger remaining = new AtomicInteger(2);
            for (CompletableFuture<List<Track>> attempt : List.of(primary, backup)) {
                attempt.whenComplete((tracks, error) -> {
                    if (error == null) firstSuccess.complete(tracks);
                    else if (remaining.decrementAndGet() == 0) firstSuccess.completeExceptionally(error);
                });
            }
            return firstSuccess.get(8, TimeUnit.SECONDS);
        } catch (TimeoutException error) {
            throw new java.net.http.HttpTimeoutException("QQ search timed out");
        } catch (ExecutionException error) {
            throw new IOException("QQ search failed", error.getCause());
        } finally {
            primary.cancel(true);
            if (backup != null) backup.cancel(true);
        }
    }

    private static CompletableFuture<List<Track>> attempt(String host, JsonObject payload) {
        long started = System.nanoTime();
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://" + host + "/cgi-bin/musicu.fcg"))
                .timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json")
                .header("Referer", "https://y.qq.com/")
                .header("User-Agent", "Mozilla/5.0")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                .build();
        CompletableFuture<HttpResponse<String>> network = HTTP_CLIENT.sendAsync(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        CompletableFuture<List<Track>> parsed = network.thenApply(response -> {
            PVPUtils.LOGGER.info("[Music] QQ search HTTP host={} status={} durationMs={}",
                    host, response.statusCode(), MusicDiagnostics.milliseconds(started));
            try {
                return parse(response);
            } catch (IOException | RuntimeException error) {
                throw new CompletionException(error);
            }
        });
        parsed.whenComplete((tracks, error) -> {
            if (parsed.isCancelled()) network.cancel(true);
            else if (error != null) PVPUtils.LOGGER.warn("[Music] QQ search failed host={} durationMs={} error={}",
                    host, MusicDiagnostics.milliseconds(started), MusicDiagnostics.failure(error));
        });
        return parsed;
    }

    private static List<Track> parse(HttpResponse<String> response) throws IOException {
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("QQ search HTTP " + response.statusCode());
        }
        JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
        JsonObject req = root.has("req_0") ? root.getAsJsonObject("req_0") : null;
        int code = req != null && req.has("code") ? req.get("code").getAsInt() : -1;
        if (code != 0) {
            PVPUtils.LOGGER.warn("[Music] QQ search API rejected code={}", code);
            throw new IOException("QQ search code=" + code);
        }
        List<Track> result = new ArrayList<>();
        JsonObject data = req.has("data") ? req.getAsJsonObject("data") : null;
        JsonObject body = data != null && data.has("body") ? data.getAsJsonObject("body") : null;
        JsonObject song = body != null && body.has("song") ? body.getAsJsonObject("song") : null;
        JsonArray list = song != null && song.has("list") ? song.getAsJsonArray("list") : null;
        if (list == null) return result;
        for (var element : list) {
            if (!element.isJsonObject()) continue;
            result.add(track(element.getAsJsonObject()));
        }
        return result;
    }

    private static Track track(JsonObject object) {
        String mid = text(object, "mid", "songmid");
        String id = text(object, "id", "songid");
        if (id.isBlank()) id = mid;
        String name = text(object, "name", "title", "songname");
        StringBuilder artists = new StringBuilder();
        if (object.has("singer") && object.get("singer").isJsonArray()) {
            for (var singer : object.getAsJsonArray("singer")) {
                if (!singer.isJsonObject()) continue;
                String artist = text(singer.getAsJsonObject(), "name");
                if (artist.isBlank()) continue;
                if (!artists.isEmpty()) artists.append(" / ");
                artists.append(artist);
            }
        }
        String album = "";
        String cover = null;
        if (object.has("album") && object.get("album").isJsonObject()) {
            JsonObject albumObject = object.getAsJsonObject("album");
            album = text(albumObject, "name");
            String pmid = text(albumObject, "pmid", "mid");
            if (!pmid.isBlank()) cover = "https://y.gtimg.cn/music/photo_new/T002R300x300M000" + pmid + ".jpg";
        }
        if (cover == null) {
            String pmid = text(object, "albummid");
            if (!pmid.isBlank()) cover = "https://y.gtimg.cn/music/photo_new/T002R300x300M000" + pmid + ".jpg";
        }
        long duration = 0L;
        if (object.has("interval") && !object.get("interval").isJsonNull()) {
            try {
                duration = object.get("interval").getAsLong() * 1000L;
            } catch (RuntimeException ignored) {
            }
        }
        boolean vip = false;
        if (object.has("pay") && object.get("pay").isJsonObject()) {
            JsonObject pay = object.getAsJsonObject("pay");
            if (pay.has("pay_play") && !pay.get("pay_play").isJsonNull()) {
                try {
                    vip = pay.get("pay_play").getAsInt() == 1;
                } catch (RuntimeException ignored) {
                }
            }
        }
        return new Track(MusicSource.QQ, id, mid, name, artists.toString(), album, duration, cover, vip);
    }

    private static String text(JsonObject object, String... names) {
        for (String name : names) {
            if (object.has(name) && !object.get(name).isJsonNull()) {
                try {
                    String value = object.get(name).getAsString();
                    if (!value.isBlank()) return value;
                } catch (RuntimeException ignored) {
                }
            }
        }
        return "";
    }

}
