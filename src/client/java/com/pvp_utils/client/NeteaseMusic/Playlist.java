package com.pvp_utils.client.NeteaseMusic;

import top.fpsmaster.music.MusicSource;

public record Playlist(long id, String name, String coverUrl, long playCount, int trackCount,
                       String creator, MusicSource source, String externalId) {
    public Playlist(long id, String name, String coverUrl, long playCount) {
        this(id, name, coverUrl, playCount, 0, "", MusicSource.NETEASE, Long.toString(id));
    }

    public Playlist(long id, String name, String coverUrl, long playCount, int trackCount, String creator) {
        this(id, name, coverUrl, playCount, trackCount, creator, MusicSource.NETEASE, Long.toString(id));
    }

    public String key() {
        return source + ":" + externalId;
    }
}
