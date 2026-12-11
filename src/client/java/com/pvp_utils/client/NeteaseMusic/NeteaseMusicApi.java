package com.pvp_utils.client.NeteaseMusic;

import net.fabricmc.loader.api.FabricLoader;
import com.pvp_utils.PVPUtils;
import com.pvp_utils.client.util.CredentialProtection;
import top.fpsmaster.music.AudioQuality;
import top.fpsmaster.music.Lyric;
import top.fpsmaster.music.MusicService;
import top.fpsmaster.music.MusicSource;
import top.fpsmaster.music.PlaylistBrief;
import top.fpsmaster.music.QrCode;
import top.fpsmaster.music.QrLoginState;
import top.fpsmaster.music.SongUrl;
import top.fpsmaster.music.Track;
import top.fpsmaster.music.UserProfile;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class NeteaseMusicApi {
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static final MusicService musicService = new MusicService();
    private static final Object SESSION_LOCK = new Object();
    private static volatile LoginSession loginSession;
    private static boolean profileRefreshInFlight;
    private static long profileRefreshLastAttempt;
    private static long profileRefreshGeneration;
    private static long sessionGeneration;
    private static String pendingQrKey;

    private NeteaseMusicApi() {
    }

    public static List<Song> search(String query) throws IOException, InterruptedException {
        return search(query, 30, 0);
    }

    public static List<Song> search(String query, int limit, int offset) throws IOException, InterruptedException {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        try {
            List<Track> tracks = musicService.getNetease().search(query, Math.max(1, limit), Math.max(0, offset));
            List<Song> result = new ArrayList<>();
            for (Track track : tracks) {
                result.add(trackToSong(track));
            }
            return result;
        } catch (Exception e) {
            throw new IOException("Search failed", e);
        }
    }

    public static List<Song> getDailyRecommendSongs() throws IOException, InterruptedException {
        if (!isLoggedIn()) return List.of();
        try {
            List<Song> result = new ArrayList<>();
            for (Track track : musicService.getNetease().getDailyRecommendSongs()) {
                result.add(trackToSong(track));
            }
            return result;
        } catch (Exception exception) {
            throw new IOException("Failed to get daily recommendations", exception);
        }
    }

    public static List<Playlist> getRecommendedPlaylists() throws IOException, InterruptedException {
        try {
            if (isLoggedIn()) {
                List<PlaylistBrief> playlists = musicService.getNetease().getRecommendPlaylists();
                List<Playlist> result = new ArrayList<>();
                for (PlaylistBrief p : playlists) {
                    String coverUrl = p.getCoverUrl() != null ? p.getCoverUrl() : "";
                    if (!coverUrl.isBlank() && !coverUrl.contains("param=")) {
                        coverUrl = coverUrl + (coverUrl.contains("?") ? "&" : "?") + "param=512y512";
                    }
                    result.add(new Playlist(Long.parseLong(p.getId()), p.getName(), coverUrl, p.getPlayCount(), p.getTrackCount(), p.getCreator()));
                }
                return result;
            }
            return new ArrayList<>();
        } catch (Exception e) {
            throw new IOException("Failed to get recommended playlists", e);
        }
    }

    public static SongFile getSongFile(long id) throws IOException, InterruptedException {
        try {
            Track track = trackFromId(id);
            SongUrl songUrl = musicService.getSongUrl(track, AudioQuality.HIGH);
            if (!songUrl.getAvailable()) {
                return new SongFile("", 0L);
            }
            return new SongFile(songUrl.getUrl(), songUrl.getSizeBytes());
        } catch (Exception e) {
            throw new IOException("Failed to get song file", e);
        }
    }

    public static List<LyricLine> getLyric(long id) throws IOException, InterruptedException {
        try {
            Track track = trackFromId(id);
            Lyric lyric = musicService.getLyric(track);
            List<LyricLine> result = new ArrayList<>();
            for (top.fpsmaster.music.LyricLine line : lyric.getLines()) {
                String text = line.getText() != null ? line.getText() : "";
                String trans = line.getTranslation() != null ? line.getTranslation() : "";
                if (line.isMetadata() || isInstrumentalPlaceholder(text)) {
                    continue;
                }
                List<LyricWord> words = new ArrayList<>();
                for (top.fpsmaster.music.LyricWord word : line.getWords()) {
                    words.add(new LyricWord(word.getStartMs(), word.getDurationMs(), word.getText()));
                }
                result.add(new LyricLine(text, trans, line.getStartMs(), words));
            }
            return result;
        } catch (Exception e) {
            throw new IOException("Failed to get lyric", e);
        }
    }

    public static QrLogin createQrLogin() throws IOException, InterruptedException {
        SessionRequest request = sessionRequest();
        try {
            QrCode qr = authClient(request.previous() == null ? "" : request.previous().cookie()).createQrCode();
            String qrUrl = qr.getQrContent();
            if (qrUrl == null || qrUrl.isBlank()) {
                throw new IOException("QR content is empty");
            }
            String qrImage = generateQrDataUrl(qrUrl);
            synchronized (SESSION_LOCK) {
                if (!currentSessionRequest(request)) throw new IOException("QR login cancelled");
                pendingQrKey = qr.getKey();
            }
            return new QrLogin(qr.getKey(), qrUrl, qrImage);
        } catch (Exception e) {
            throw new IOException("Failed to create QR login", e);
        }
    }

    private static String generateQrDataUrl(String content) throws Exception {
        io.nayuki.qrcodegen.QrCode qr = io.nayuki.qrcodegen.QrCode.encodeText(content, io.nayuki.qrcodegen.QrCode.Ecc.MEDIUM);
        int scale = 8;
        int size = qr.size * scale;
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, size, size);
        g.setColor(java.awt.Color.BLACK);
        for (int y = 0; y < qr.size; y++) {
            for (int x = 0; x < qr.size; x++) {
                if (qr.getModule(x, y)) {
                    g.fillRect(x * scale, y * scale, scale, scale);
                }
            }
        }
        g.dispose();
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "PNG", baos);
        return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(baos.toByteArray());
    }

    public static QrLoginStatus checkQrLogin(String key) throws IOException, InterruptedException {
        if (key == null || key.isBlank()) {
            throw new IOException("QR key is empty");
        }
        SessionRequest request;
        synchronized (SESSION_LOCK) {
            if (!key.equals(pendingQrKey)) return new QrLoginStatus(-1, "QR login cancelled", null);
            request = new SessionRequest(sessionGeneration, loginSession);
        }
        try {
            top.fpsmaster.music.NeteaseMusicApi client = authClient(request.previous() == null ? "" : request.previous().cookie());
            QrCode qr = new QrCode(key, "https://music.163.com/login?codekey=" + key);
            QrLoginState state = client.checkQrCode(qr);
            return switch (state) {
                case CONFIRMED -> {
                    String cookie = client.getCookie();
                    LoginSession session = refreshSessionFromCookie(cookie);
                    if (session == null) {
                        session = new LoginSession(0, "", "", cookie);
                    }
                    synchronized (SESSION_LOCK) {
                        if (!key.equals(pendingQrKey) || !commitSession(request, session)) {
                            yield new QrLoginStatus(-1, "QR login cancelled", null);
                        }
                        pendingQrKey = null;
                    }
                    yield new QrLoginStatus(803, "QR login confirmed", session);
                }
                case SCANNED -> new QrLoginStatus(802, "Waiting for confirmation", null);
                case WAITING -> new QrLoginStatus(801, "Waiting for scan", null);
                case EXPIRED -> new QrLoginStatus(800, "QR code expired", null);
                default -> new QrLoginStatus(-1, "QR login failed", null);
            };
        } catch (Exception e) {
            throw new IOException("Failed to check QR login", e);
        }
    }

    public static LoginSession loginCellphone(String phone, String password) throws IOException, InterruptedException {
        throw new IOException("Cellphone login is not supported. Please use QR code login.");
    }

    public static List<Playlist> getUserPlaylists() throws IOException, InterruptedException {
        LoginSession session = loginSession;
        if (session == null) {
            return List.of();
        }
        try {
            List<PlaylistBrief> playlists = musicService.getNetease().getUserPlaylists(session.uid(), 100, 0);
            List<Playlist> result = new ArrayList<>();
            for (PlaylistBrief p : playlists) {
                String coverUrl = p.getCoverUrl() != null ? p.getCoverUrl() : "";
                if (!coverUrl.isBlank() && !coverUrl.contains("param=")) {
                    coverUrl = coverUrl + (coverUrl.contains("?") ? "&" : "?") + "param=512y512";
                }
                result.add(new Playlist(Long.parseLong(p.getId()), p.getName(), coverUrl, p.getPlayCount(), p.getTrackCount(), p.getCreator()));
            }
            return result;
        } catch (Exception e) {
            throw new IOException("Failed to get user playlists", e);
        }
    }

    public static List<Song> getPlaylistDetail(long id) throws IOException, InterruptedException {
        return getPlaylistDetail(id, 80, 0);
    }

    public static List<Song> getPlaylistDetail(long id, int limit, int offset) throws IOException, InterruptedException {
        try {
            int start = Math.max(0, offset);
            int count = Math.max(1, limit);
            int requested = (int) Math.min(Integer.MAX_VALUE, (long) start + count);
            List<Track> tracks = musicService.getNetease().getPlaylistTracks(String.valueOf(id), requested);
            List<Song> result = new ArrayList<>();
            int end = Math.min(requested, tracks.size());
            for (int i = start; i < end; i++) {
                result.add(trackToSong(tracks.get(i)));
            }
            return result;
        } catch (Exception e) {
            throw new IOException("Failed to get playlist detail", e);
        }
    }

    public static boolean isLoggedIn() {
        return loginSession != null;
    }

    public static boolean restoreSession() {
        SessionRequest request = sessionRequest();
        if (request.previous() != null) return true;
        Path path = sessionPath();
        if (!Files.isRegularFile(path)) {
            return false;
        }
        try {
            com.google.gson.JsonElement element = com.google.gson.JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
            com.google.gson.JsonObject object = element.getAsJsonObject();
            String cookie = getString(object, "cookie");
            if (cookie.isBlank()) {
                return false;
            }
            if (!CredentialProtection.isProtected(cookie)) {
                if (cookie.startsWith("enc:")) throw new IOException("Unsupported music credential format");
                String protectedCookie = CredentialProtection.protect(cookie);
                object.addProperty("cookie", protectedCookie);
                synchronized (SESSION_LOCK) {
                    if (!currentSessionRequest(request)) return false;
                    CredentialProtection.writeAtomically(path, object.toString());
                }
                cookie = protectedCookie;
            }
            cookie = CredentialProtection.unprotect(cookie);
            LoginSession session = refreshSessionFromCookie(cookie);
            if (session == null) {
                return false;
            }
            return commitSession(request, session);
        } catch (Exception error) {
            PVPUtils.LOGGER.error("Cannot restore or migrate music credentials; stored file preserved", error);
            return false;
        }
    }

    public static LoginSession currentSession() {
        LoginSession session = loginSession;
        if (session != null && (session.avatarUrl().isBlank() || session.nickname().isBlank())) {
            requestSessionProfileRefresh(session);
        }
        return session;
    }

    public static void cancelPendingLogin() {
        synchronized (SESSION_LOCK) {
            sessionGeneration++;
            pendingQrKey = null;
            profileRefreshInFlight = false;
            profileRefreshLastAttempt = 0L;
            applySessionCookie();
        }
    }

    public static void logout() {
        synchronized (SESSION_LOCK) {
            cancelPendingLogin();
            loginSession = null;
            applySessionCookie();
            try {
                Files.deleteIfExists(sessionPath());
            } catch (IOException ignored) {
            }
        }
    }

    public static byte[] getBytes(String url) throws IOException, InterruptedException {
        long started = System.nanoTime();
        String target = MusicDiagnostics.target(url);
        URI uri = URI.create(url.startsWith("//") ? "https:" + url : url);
        String host = uri.getHost();
        boolean qqImage = host != null && (host.equals("qq.com") || host.endsWith(".qq.com")
                || host.equals("gtimg.cn") || host.endsWith(".gtimg.cn")
                || host.equals("qlogo.cn") || host.endsWith(".qlogo.cn"));
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(10))
                .GET()
                .header("Accept", "image/png,image/jpeg,image/*;q=0.8,*/*;q=0.5")
                .header("User-Agent", "Mozilla/5.0");
        if (qqImage) builder.header("Referer", "https://y.qq.com/");
        boolean useFallback = QqCoverFallback.preferred(uri);
        try {
            if (useFallback) return QqCoverFallback.download(uri);
            CompletableFuture<HttpResponse<byte[]>> pending = HTTP_CLIENT.sendAsync(
                    builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            HttpResponse<byte[]> response;
            try {
                response = pending.get(QqCoverFallback.supports(uri) ? 3 : 10, TimeUnit.SECONDS);
            } catch (TimeoutException error) {
                pending.cancel(true);
                throw new java.net.http.HttpTimeoutException("Image request timed out");
            } catch (ExecutionException error) {
                if (error.getCause() instanceof IOException io) throw io;
                throw new IOException("Image request failed", error.getCause());
            } catch (InterruptedException error) {
                pending.cancel(true);
                throw error;
            }
            PVPUtils.LOGGER.info("[Music] image HTTP target={} status={} durationMs={} bytes={} contentType={}",
                    target, response.statusCode(), MusicDiagnostics.milliseconds(started), response.body().length,
                    response.headers().firstValue("Content-Type").orElse("unknown"));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("HTTP " + response.statusCode());
            }
            return response.body();
        } catch (IOException error) {
            PVPUtils.LOGGER.warn("[Music] image HTTP failed target={} durationMs={} error={}",
                    target, MusicDiagnostics.milliseconds(started), MusicDiagnostics.failure(error));
            if (QqCoverFallback.supports(uri) && !useFallback) {
                PVPUtils.LOGGER.info("[Music] cover switching to HTTPS DNS target={}", target);
                return QqCoverFallback.download(uri);
            }
            throw error;
        }
    }

    private static LoginSession refreshSessionFromCookie(String cookie) {
        try {
            top.fpsmaster.music.NeteaseMusicApi client = authClient(cookie);
            Long uid = client.getLoginUid();
            if (uid == null || uid <= 0) {
                return null;
            }
            String nickname = "";
            String avatarUrl = "";
            try {
                UserProfile profile = client.getUserProfile(uid);
                if (profile != null) {
                    nickname = profile.getNickname() != null ? profile.getNickname() : "";
                    avatarUrl = profile.getAvatarUrl() != null ? profile.getAvatarUrl() : "";
                }
            } catch (Exception ignored) {
            }
            if (!avatarUrl.isBlank() && !avatarUrl.contains("param=")) {
                avatarUrl = avatarUrl + (avatarUrl.contains("?") ? "&" : "?") + "param=512y512";
            }
            return new LoginSession(uid, nickname, avatarUrl, cookie);
        } catch (Exception e) {
            return null;
        }
    }

    private static void requestSessionProfileRefresh(LoginSession session) {
        long now = System.currentTimeMillis();
        SessionRequest request;
        synchronized (SESSION_LOCK) {
            if (loginSession != session || profileRefreshInFlight || now - profileRefreshLastAttempt < 5000L) return;
            request = new SessionRequest(sessionGeneration, session);
            profileRefreshInFlight = true;
            profileRefreshGeneration = request.generation();
            profileRefreshLastAttempt = now;
        }
        CompletableFuture.runAsync(() -> {
            try {
                LoginSession refreshed = refreshSessionFromCookie(session.cookie());
                if (refreshed != null && refreshed.uid() > 0 && !refreshed.cookie().isBlank()) {
                    commitSession(request, refreshed);
                }
            } finally {
                synchronized (SESSION_LOCK) {
                    if (profileRefreshGeneration == request.generation()) profileRefreshInFlight = false;
                }
            }
        });
    }

    private static top.fpsmaster.music.NeteaseMusicApi authClient(String cookie) {
        top.fpsmaster.music.NeteaseMusicApi client = new top.fpsmaster.music.NeteaseMusicApi();
        client.setCookie(cookie);
        return client;
    }

    private static SessionRequest sessionRequest() {
        synchronized (SESSION_LOCK) {
            return new SessionRequest(sessionGeneration, loginSession);
        }
    }

    private static boolean currentSessionRequest(SessionRequest request) {
        return request.generation() == sessionGeneration && request.previous() == loginSession;
    }

    private static boolean commitSession(SessionRequest request, LoginSession session) {
        synchronized (SESSION_LOCK) {
            if (!currentSessionRequest(request)) {
                applySessionCookie();
                return false;
            }
            loginSession = session;
            applySessionCookie();
            saveSession(session);
            return true;
        }
    }

    private static void applySessionCookie() {
        if (loginSession == null) musicService.getNetease().clearLogin();
        else musicService.getNetease().setCookie(loginSession.cookie());
    }

    private record SessionRequest(long generation, LoginSession previous) {
    }

    private static void saveSession(LoginSession session) {
        if (session == null || session.cookie().isBlank()) {
            return;
        }
        try {
            Files.createDirectories(sessionPath().getParent());
            com.google.gson.JsonObject object = new com.google.gson.JsonObject();
            object.addProperty("uid", session.uid());
            object.addProperty("nickname", session.nickname());
            object.addProperty("avatarUrl", session.avatarUrl());
            object.addProperty("cookie", CredentialProtection.protect(session.cookie()));
            CredentialProtection.writeAtomically(sessionPath(), object.toString());
        } catch (IOException error) {
            PVPUtils.LOGGER.error("Cannot securely save music credentials", error);
        }
    }

    private static Path sessionPath() {
        return FabricLoader.getInstance().getGameDir().resolve("PVPUtils").resolve("netease-session.json");
    }

    private static Track trackFromId(long id) {
        return new Track(MusicSource.NETEASE, String.valueOf(id), null, "", "", "", 0, null, false);
    }

    private static Song trackToSong(Track track) {
        return new Song(
                track.getCoverUrl() != null ? track.getCoverUrl() : "",
                track.getName(),
                track.getArtists(),
                Long.parseLong(track.getId()),
                track.getDurationMs(),
                track.getSource(),
                track.getMid()
        );
    }

    private static boolean isInstrumentalPlaceholder(String text) {
        if (text == null) return true;
        String t = text.strip();
        return t.isEmpty() || t.equals("纯音乐，请欣赏") || t.equals("纯音乐，请欣赏。") || t.equals("Instrumental") || t.equals("No lyrics");
    }

    private static String getString(com.google.gson.JsonObject object, String name) {
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) {
            return "";
        }
        try {
            return object.get(name).getAsString();
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    public record LoginSession(long uid, String nickname, String avatarUrl, String cookie) {
    }

    public record QrLogin(String key, String qrUrl, String qrImage) {
        public String data() {
            return qrUrl;
        }
    }

    public record QrLoginStatus(int code, String message, LoginSession session) {
    }

    public static io.github.humbleui.skija.Image qrImage(String dataUrl) {
        if (dataUrl == null || dataUrl.isBlank()) return null;
        try {
            byte[] bytes = getBytes(dataUrl);
            return io.github.humbleui.skija.Image.makeFromEncoded(bytes);
        } catch (Exception e) {
            return null;
        }
    }
}
