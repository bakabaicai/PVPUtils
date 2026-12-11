package com.pvp_utils.client.NeteaseMusic;

import com.pvp_utils.Config;
import com.pvp_utils.PVPUtils;
import com.pvp_utils.client.util.CredentialProtection;
import net.fabricmc.loader.api.FabricLoader;
import top.fpsmaster.music.Lyric;
import top.fpsmaster.music.MusicPlaylist;
import top.fpsmaster.music.MusicSource;
import top.fpsmaster.music.QQMusicApi;
import top.fpsmaster.music.QQUserInfo;
import top.fpsmaster.music.QrCode;
import top.fpsmaster.music.QrLoginState;
import top.fpsmaster.music.SongUrl;
import top.fpsmaster.music.Track;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class MusicRepository {
    private static volatile QQMusicApi qq = new QQMusicApi();
    private static final Object QQ_LOCK = new Object();
    private static final Object QQ_FILE_LOCK = new Object();
    private static volatile NeteaseMusicApi.LoginSession qqSession;
    private static String qqPendingKey;
    private static QQMusicApi qqPendingClient;
    private static volatile long qqGeneration;
    private static final MusicListCache<QQMusicApi, Playlist> QQ_RECOMMENDATIONS = new MusicListCache<>("qq-recommended", 300, 4);
    private static final MusicListCache<QQMusicApi, Playlist> QQ_LIBRARY = new MusicListCache<>("qq-library", 300, 4);
    private static final MusicListCache<QqPlaylistPage, Song> QQ_PLAYLIST_TRACKS = new MusicListCache<>("qq-playlist-tracks", 300, 64);

    private MusicRepository() {
    }

    public static MusicSource source() {
        return Config.musicSource;
    }

    public static String sourceName() {
        return source() == MusicSource.QQ ? "QQ 音乐" : "网易云音乐";
    }

    public static boolean isLoggedIn() {
        return isLoggedIn(source());
    }

    public static boolean isLoggedIn(MusicSource source) {
        return source == MusicSource.QQ ? qqSession != null : NeteaseMusicApi.isLoggedIn();
    }

    public static boolean restoreSession(MusicSource source) {
        if (source != MusicSource.QQ) return NeteaseMusicApi.restoreSession();
        return restoreQqSession();
    }

    public static NeteaseMusicApi.LoginSession currentSession() {
        return currentSession(source());
    }

    public static NeteaseMusicApi.LoginSession currentSession(MusicSource source) {
        return source == MusicSource.QQ ? qqSession : NeteaseMusicApi.currentSession();
    }

    public static void cancelPendingLogin(MusicSource source) {
        if (source != MusicSource.QQ) {
            NeteaseMusicApi.cancelPendingLogin();
            return;
        }
        synchronized (QQ_LOCK) {
            qqGeneration++;
            qqPendingKey = null;
            qqPendingClient = null;
        }
    }

    public static void logout(MusicSource source) {
        if (source != MusicSource.QQ) {
            NeteaseMusicApi.logout();
            return;
        }
        synchronized (QQ_LOCK) {
            qqGeneration++;
            qqPendingKey = null;
            qqPendingClient = null;
            qqSession = null;
            qq = new QQMusicApi();
            clearQqPlaylistCaches();
        }
        synchronized (QQ_FILE_LOCK) {
            try {
                Files.deleteIfExists(qqSessionPath());
            } catch (IOException ignored) {
            }
        }
    }

    public static List<Song> search(String query, int limit, int offset) throws IOException, InterruptedException {
        if (query == null || query.isBlank()) return List.of();
        int count = Math.max(1, limit);
        int start = Math.max(0, offset);
        if (source() == MusicSource.QQ) {
            try {
                int page = start / count + 1;
                int skip = start % count;
                List<Song> result = new ArrayList<>();
                while (result.size() < count) {
                    List<Track> tracks = QqMusicSearch.search(query, count, page);
                    for (int i = skip; i < tracks.size() && result.size() < count; i++) {
                        result.add(trackToSong(tracks.get(i)));
                    }
                    if (tracks.size() < count) break;
                    page++;
                    skip = 0;
                }
                return result;
            } catch (Exception error) {
                throw new IOException("QQ search failed", error);
            }
        }
        return NeteaseMusicApi.search(query, limit, offset);
    }

    public static List<Song> getDailyRecommendSongs() throws IOException, InterruptedException {
        if (source() == MusicSource.QQ) {
            try {
                List<Song> result = new ArrayList<>();
                for (Track track : qq.getToplist(26, 30)) {
                    result.add(trackToSong(track));
                }
                return result;
            } catch (Exception error) {
                throw new IOException("Failed to get QQ toplist", error);
            }
        }
        if (!isLoggedIn()) return List.of();
        return NeteaseMusicApi.getDailyRecommendSongs();
    }

    public static List<Playlist> getRecommendedPlaylists() throws IOException, InterruptedException {
        return getRecommendedPlaylists(source());
    }

    public static List<Playlist> getRecommendedPlaylists(MusicSource source) throws IOException, InterruptedException {
        return getRecommendedPlaylists(source, false, playlists -> {});
    }

    public static List<Playlist> getRecommendedPlaylists(MusicSource source, boolean force, Consumer<List<Playlist>> update)
            throws IOException, InterruptedException {
        if (source != MusicSource.QQ) return NeteaseMusicApi.getRecommendedPlaylists();
        QQMusicApi client = qq;
        if (force) QQ_PLAYLIST_TRACKS.clear();
        return QQ_RECOMMENDATIONS.get(client, force, update, partial -> {
            try {
                List<Playlist> result = new ArrayList<>();
                for (MusicPlaylist playlist : client.getRecommendPlaylists(12)) {
                    result.add(new Playlist(0L, playlist.getName(),
                            MusicImageUrls.normalize(playlist.getCoverUrl()),
                            0L, playlist.getTrackCount(), "", MusicSource.QQ, playlist.getId()));
                }
                return result;
            } catch (Exception error) {
                if (error instanceof InterruptedException interrupted) throw interrupted;
                throw new IOException("Failed to get QQ playlists", error);
            }
        });
    }

    public static List<Playlist> getUserPlaylists() throws IOException, InterruptedException {
        return getUserPlaylists(source());
    }

    public static List<Playlist> getUserPlaylists(MusicSource source) throws IOException, InterruptedException {
        return getUserPlaylists(source, playlists -> {});
    }

    public static List<Playlist> getUserPlaylists(MusicSource source, Consumer<List<Playlist>> update)
            throws IOException, InterruptedException {
        return getUserPlaylists(source, false, update);
    }

    public static List<Playlist> getUserPlaylists(MusicSource source, boolean force, Consumer<List<Playlist>> update)
            throws IOException, InterruptedException {
        if (source != MusicSource.QQ) return NeteaseMusicApi.getUserPlaylists();
        QQMusicApi client;
        synchronized (QQ_LOCK) {
            if (qqSession == null) return List.of();
            client = qq;
        }
        return QQ_LIBRARY.get(client, force, update,
                partial -> QqMusicPlaylists.userPlaylists(client.getMusicid(), client.getMusicKey(), partial));
    }

    public static List<Song> getPlaylistDetail(Playlist playlist, int limit, int offset)
            throws IOException, InterruptedException {
        if (playlist == null) return List.of();
        int start = Math.max(0, offset);
        int count = Math.max(1, limit);
        int requested = (int) Math.min(Integer.MAX_VALUE, (long) start + count);
        if (playlist.source() == MusicSource.QQ) {
            QQMusicApi client = qq;
            return QQ_PLAYLIST_TRACKS.get(new QqPlaylistPage(client, playlist.externalId(), count, start),
                    false, songs -> {}, partial -> {
                        try {
                            List<Track> tracks = client.getPlaylistTracks(playlist.externalId(), requested);
                            List<Song> result = new ArrayList<>();
                            int end = Math.min(requested, tracks.size());
                            for (int i = start; i < end; i++) result.add(trackToSong(tracks.get(i)));
                            return result;
                        } catch (Exception error) {
                            if (error instanceof InterruptedException interrupted) throw interrupted;
                            throw new IOException("Failed to get QQ playlist", error);
                        }
                    });
        }
        return NeteaseMusicApi.getPlaylistDetail(playlist.id(), limit, offset);
    }

    public static SongFile getSongFile(Song song) throws IOException, InterruptedException {
        if (song == null) return new SongFile("", 0L);
        if (song.source() != MusicSource.QQ) {
            return NeteaseMusicApi.getSongFile(song.id());
        }
        try {
            long started = System.nanoTime();
            SongUrl url = QqPlaybackResolver.resolve(qq, trackFromSong(song));
            PVPUtils.LOGGER.info("[Music] QQ playback URL id={} durationMs={} available={} format={} reason={}",
                    song.id(), MusicDiagnostics.milliseconds(started), url.getAvailable(), url.getFormat(), url.getReason());
            if (!url.getAvailable()) {
                return new SongFile("", 0L, url.getReason());
            }
            return new SongFile(url.getUrl(), url.getSizeBytes());
        } catch (InterruptedException error) {
            throw error;
        } catch (Exception error) {
            throw new IOException("Failed to get QQ song file", error);
        }
    }

    public static List<LyricLine> getLyric(Song song) throws IOException, InterruptedException {
        if (song == null || song.source() != MusicSource.QQ) {
            return NeteaseMusicApi.getLyric(song == null ? -1L : song.id());
        }
        try {
            Lyric lyric = qq.getLyric(trackFromSong(song));
            return lyricToLines(lyric);
        } catch (Exception error) {
            throw new IOException("Failed to get QQ lyric", error);
        }
    }

    public static NeteaseMusicApi.QrLogin createQrLogin(MusicSource source) throws IOException, InterruptedException {
        if (source != MusicSource.QQ) return NeteaseMusicApi.createQrLogin();
        long generation;
        synchronized (QQ_LOCK) {
            generation = qqGeneration;
        }
        QQMusicApi client = new QQMusicApi();
        try {
            QrCode qr = client.createQrCode();
            String content = qr.getQrContent();
            if (content == null || content.isBlank()) throw new IOException("QR content is empty");
            synchronized (QQ_LOCK) {
                if (generation != qqGeneration) throw new IOException("QR login cancelled");
                qqPendingKey = qr.getKey();
                qqPendingClient = client;
            }
            return new NeteaseMusicApi.QrLogin(qr.getKey(), content, content);
        } catch (Exception error) {
            throw new IOException("Failed to create QQ QR login", error);
        }
    }

    public static NeteaseMusicApi.QrLoginStatus checkQrLogin(MusicSource source, String key)
            throws IOException, InterruptedException {
        if (source != MusicSource.QQ) return NeteaseMusicApi.checkQrLogin(key);
        if (key == null || key.isBlank()) throw new IOException("QR key is empty");
        long generation;
        QQMusicApi client;
        synchronized (QQ_LOCK) {
            generation = qqGeneration;
            client = qqPendingClient;
            if (client == null || !key.equals(qqPendingKey)) return new NeteaseMusicApi.QrLoginStatus(-1, "QR login cancelled", null);
        }
        try {
            QrLoginState state = client.checkQrCode(new QrCode(key, ""));
            return switch (state) {
                case CONFIRMED -> {
                    NeteaseMusicApi.LoginSession session = refreshQqSession(client);
                    if (session == null) yield new NeteaseMusicApi.QrLoginStatus(-1, "QQ login failed", null);
                    String musicid = client.getMusicid();
                    String musicKey = client.getMusicKey();
                    boolean committed;
                    synchronized (QQ_LOCK) {
                        committed = generation == qqGeneration && key.equals(qqPendingKey) && client == qqPendingClient;
                        if (committed) {
                            qqPendingKey = null;
                            qqPendingClient = null;
                            qq = client;
                            qqSession = session;
                            clearQqPlaylistCaches();
                        }
                    }
                    if (!committed) yield new NeteaseMusicApi.QrLoginStatus(-1, "QR login cancelled", null);
                    saveQqSession(session, musicid, musicKey, generation);
                    yield new NeteaseMusicApi.QrLoginStatus(803, "QR login confirmed", session);
                }
                case SCANNED -> new NeteaseMusicApi.QrLoginStatus(802, "Waiting for confirmation", null);
                case WAITING -> new NeteaseMusicApi.QrLoginStatus(801, "Waiting for scan", null);
                case EXPIRED -> new NeteaseMusicApi.QrLoginStatus(800, "QR code expired", null);
                default -> new NeteaseMusicApi.QrLoginStatus(-1, "QR login failed", null);
            };
        } catch (Exception error) {
            throw new IOException("Failed to check QQ QR login", error);
        }
    }

    private static boolean restoreQqSession() {
        long generation;
        QQMusicApi previous;
        synchronized (QQ_LOCK) {
            if (qqSession != null) return true;
            generation = qqGeneration;
            previous = qq;
        }
        Path path = qqSessionPath();
        try {
            com.google.gson.JsonObject object;
            synchronized (QQ_FILE_LOCK) {
                if (!Files.isRegularFile(path)) return false;
                object = com.google.gson.JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            }
            String musicid = string(object, "musicid");
            String musicKey = string(object, "musicKey");
            if (musicid.isBlank() || musicKey.isBlank()) return false;
            if (!CredentialProtection.isProtected(musicKey) && musicKey.startsWith("enc:")) return false;
            String rawKey = CredentialProtection.isProtected(musicKey) ? CredentialProtection.unprotect(musicKey) : musicKey;
            QQMusicApi client = new QQMusicApi();
            client.setMusicid(musicid);
            client.setMusicKey(rawKey);
            NeteaseMusicApi.LoginSession session = new NeteaseMusicApi.LoginSession(
                    parseId(musicid), string(object, "nickname"), string(object, "avatarUrl"), "");
            synchronized (QQ_LOCK) {
                if (generation != qqGeneration || qq != previous) return false;
                qq = client;
                qqSession = session;
                clearQqPlaylistCaches();
            }
            saveQqSession(session, musicid, rawKey, generation);
            return true;
        } catch (Exception error) {
            PVPUtils.LOGGER.error("Cannot restore QQ music credentials", error);
            return false;
        }
    }

    private static NeteaseMusicApi.LoginSession refreshQqSession(QQMusicApi client) {
        if (!client.getLoggedIn()) return null;
        QQUserInfo info = client.getUserInfo();
        if (info == null) {
            return new NeteaseMusicApi.LoginSession(parseId(client.getMusicid()), "QQ用户", "", "");
        }
        return new NeteaseMusicApi.LoginSession(parseId(info.getMusicid()),
                info.getNickname() == null ? "" : info.getNickname(),
                info.getAvatarUrl() == null ? "" : info.getAvatarUrl(), "");
    }

    private static void saveQqSession(NeteaseMusicApi.LoginSession session, String musicid, String musicKey, long generation) {
        if (qqGeneration != generation) return;
        try {
            com.google.gson.JsonObject object = new com.google.gson.JsonObject();
            object.addProperty("uid", session.uid());
            object.addProperty("nickname", session.nickname());
            object.addProperty("avatarUrl", session.avatarUrl());
            object.addProperty("musicid", musicid);
            object.addProperty("musicKey", CredentialProtection.protect(musicKey));
            synchronized (QQ_FILE_LOCK) {
                if (qqGeneration != generation) return;
                Files.createDirectories(qqSessionPath().getParent());
                CredentialProtection.writeAtomically(qqSessionPath(), object.toString());
            }
        } catch (IOException error) {
            PVPUtils.LOGGER.error("Cannot securely save QQ music credentials", error);
        }
    }

    private static Path qqSessionPath() {
        return FabricLoader.getInstance().getGameDir().resolve("PVPUtils").resolve("qq-music-session.json");
    }

    private static void clearQqPlaylistCaches() {
        QQ_RECOMMENDATIONS.clear();
        QQ_LIBRARY.clear();
        QQ_PLAYLIST_TRACKS.clear();
    }

    private record QqPlaylistPage(QQMusicApi client, String id, int limit, int offset) {
    }

    private static Song trackToSong(Track track) {
        long id;
        try {
            id = Long.parseLong(track.getId());
        } catch (RuntimeException ignored) {
            id = Math.abs(track.getId().hashCode());
        }
        return new Song(MusicImageUrls.normalize(track.getCoverUrl()), track.getName(),
                track.getArtists(), id, track.getDurationMs(), track.getSource(), track.getMid());
    }

    private static Track trackFromSong(Song song) {
        return new Track(song.source(), Long.toString(song.id()), song.mid(), song.name(), song.artist(),
                "", song.durationMs(), song.image(), false);
    }

    private static List<LyricLine> lyricToLines(Lyric lyric) {
        List<LyricLine> result = new ArrayList<>();
        for (top.fpsmaster.music.LyricLine line : lyric.getLines()) {
            String text = line.getText() != null ? line.getText() : "";
            String trans = line.getTranslation() != null ? line.getTranslation() : "";
            if (line.isMetadata() || isInstrumentalPlaceholder(text)) continue;
            List<LyricWord> words = new ArrayList<>();
            for (top.fpsmaster.music.LyricWord word : line.getWords()) {
                words.add(new LyricWord(word.getStartMs(), word.getDurationMs(), word.getText()));
            }
            result.add(new LyricLine(text, trans, line.getStartMs(), words));
        }
        return result;
    }

    private static boolean isInstrumentalPlaceholder(String text) {
        if (text == null) return true;
        String value = text.strip();
        return value.isEmpty() || value.equals("纯音乐，请欣赏") || value.equals("纯音乐，请欣赏。")
                || value.equals("Instrumental") || value.equals("No lyrics");
    }

    private static long parseId(String value) {
        try {
            return Long.parseLong(value);
        } catch (RuntimeException ignored) {
            return Math.abs(value == null ? 0 : value.hashCode());
        }
    }

    private static String string(com.google.gson.JsonObject object, String name) {
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) return "";
        try {
            return object.get(name).getAsString();
        } catch (RuntimeException ignored) {
            return "";
        }
    }
}
