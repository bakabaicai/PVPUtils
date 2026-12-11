package com.pvp_utils.client.NeteaseMusic;

public record SongFile(String url, long size, String reason) {
    public SongFile(String url, long size) {
        this(url, size, "");
    }

    public String unavailableReason() {
        return reason == null || reason.isBlank() ? "Song is unavailable" : reason;
    }

    public boolean isPlayable() {
        return url != null && !url.isBlank();
    }
}
