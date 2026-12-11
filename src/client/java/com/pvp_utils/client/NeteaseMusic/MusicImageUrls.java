package com.pvp_utils.client.NeteaseMusic;

import java.net.URI;

final class MusicImageUrls {
    private MusicImageUrls() {
    }

    static String normalize(String value) {
        if (value == null || value.isBlank()) return "";
        String url = value.strip();
        if (url.startsWith("data:image/")) return url;
        if (url.startsWith("//")) url = "https:" + url;
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (host == null || uri.getUserInfo() != null
                    || !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) return "";
            if (host.equalsIgnoreCase("y.gtimg.cn")
                    && uri.getPath().matches("/music/photo_new/T002R[0-9]+x[0-9]+M000\\.jpg")) return "";
            if (host.endsWith(".qq.com") || host.endsWith(".gtimg.cn") || host.endsWith(".qlogo.cn")) {
                if ("http".equalsIgnoreCase(scheme)) url = "https" + url.substring(url.indexOf(':'));
                if (host.equals("music-file.y.qq.com")) {
                    url = url.replace("imageView2/4/w/600/h/600", "imageView2/4/w/300/h/300");
                }
            }
            return url;
        } catch (IllegalArgumentException error) {
            return "";
        }
    }
}
