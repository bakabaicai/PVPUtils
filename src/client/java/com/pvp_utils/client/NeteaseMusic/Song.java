package com.pvp_utils.client.NeteaseMusic;

import com.pvp_utils.client.gui.clickgui.UiText;
import top.fpsmaster.music.MusicSource;

public record Song(String image, String name, String artist, long id, long durationMs,
                   MusicSource source, String mid) {
    public Song(String image, String name, String artist, long id, long durationMs) {
        this(image, name, artist, id, durationMs, MusicSource.NETEASE, null);
    }

    public String key() {
        return source + ":" + (mid == null || mid.isBlank() ? Long.toString(id) : mid);
    }

    public String displayArtist() {
        return artist == null || artist.isBlank() ? UiText.t("未知歌手", "Unknown artist") : artist;
    }
}
