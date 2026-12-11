package com.pvp_utils.client.NeteaseMusic;

import com.google.gson.JsonParser;
import com.pvp_utils.PVPUtils;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class QqCoverFallback {
    private static final String HOST = "music-file.y.qq.com";
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final HttpClient DNS = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static volatile long preferUntil;
    private static List<InetAddress> addresses = List.of();
    private static long expiresAt;

    private QqCoverFallback() {
    }

    static boolean supports(URI uri) {
        return "https".equalsIgnoreCase(uri.getScheme()) && HOST.equalsIgnoreCase(uri.getHost())
                && (uri.getPort() == -1 || uri.getPort() == 443);
    }

    static boolean preferred(URI uri) {
        return supports(uri) && System.nanoTime() < preferUntil;
    }

    static byte[] download(URI uri) throws IOException, InterruptedException {
        if (!supports(uri)) throw new IOException("Unsupported cover host");
        preferUntil = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
        long started = System.nanoTime();
        IOException failure = null;
        List<InetAddress> resolved = resolve();
        for (InetAddress address : resolved.subList(0, Math.min(2, resolved.size()))) {
            try (Socket connection = new Socket()) {
                connection.connect(new InetSocketAddress(address, 443), 2000);
                try (SSLSocket tls = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(connection, HOST, 443, true)) {
                    tls.setSoTimeout(3000);
                    SSLParameters parameters = tls.getSSLParameters();
                    parameters.setEndpointIdentificationAlgorithm("HTTPS");
                    parameters.setServerNames(List.of(new SNIHostName(HOST)));
                    tls.setSSLParameters(parameters);
                    tls.startHandshake();
                    String path = uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
                    if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
                    String request = "GET " + path + " HTTP/1.1\r\nHost: " + HOST
                            + "\r\nUser-Agent: Mozilla/5.0\r\nReferer: https://y.qq.com/"
                            + "\r\nAccept: image/jpeg,image/png,image/*\r\nConnection: close\r\n\r\n";
                    tls.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
                    tls.getOutputStream().flush();
                    byte[] bytes = response(new BufferedInputStream(tls.getInputStream()), started);
                    PVPUtils.LOGGER.info("[Music] cover DNS fallback succeeded target={} durationMs={} bytes={}",
                            MusicDiagnostics.target(uri.toString()), MusicDiagnostics.milliseconds(started), bytes.length);
                    return bytes;
                }
            } catch (IOException error) {
                if (failure == null) failure = error;
                else failure.addSuppressed(error);
            }
        }
        throw failure == null ? new IOException("No QQ cover addresses") : failure;
    }

    private static synchronized List<InetAddress> resolve() throws IOException, InterruptedException {
        if (!addresses.isEmpty() && System.nanoTime() < expiresAt) return addresses;
        long started = System.nanoTime();
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://doh.pub/dns-query?name=" + HOST + "&type=A"))
                .timeout(Duration.ofSeconds(3)).header("Accept", "application/dns-json").GET().build();
        HttpResponse<String> response = DNS.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) throw new IOException("QQ DNS HTTP " + response.statusCode());
        List<InetAddress> resolved = new ArrayList<>();
        int ttl = 60;
        try {
            var root = JsonParser.parseString(response.body()).getAsJsonObject();
            if (root.get("Status").getAsInt() != 0 || !root.has("Answer")) throw new IOException("QQ DNS lookup failed");
            for (var element : root.getAsJsonArray("Answer")) {
                var answer = element.getAsJsonObject();
                if (answer.get("type").getAsInt() != 1) continue;
                String[] parts = answer.get("data").getAsString().split("\\.");
                if (parts.length != 4) continue;
                byte[] ip = new byte[4];
                for (int i = 0; i < 4; i++) {
                    int value = Integer.parseInt(parts[i]);
                    if (value < 0 || value > 255) throw new IOException("Invalid QQ DNS address");
                    ip[i] = (byte) value;
                }
                InetAddress address = InetAddress.getByAddress(ip);
                if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                        || address.isSiteLocalAddress() || address.isMulticastAddress()) continue;
                resolved.add(address);
                if (answer.has("TTL")) ttl = Math.min(ttl, answer.get("TTL").getAsInt());
            }
        } catch (RuntimeException error) {
            throw new IOException("Invalid QQ DNS response", error);
        }
        if (resolved.isEmpty()) throw new IOException("No QQ DNS addresses");
        addresses = List.copyOf(resolved);
        expiresAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(Math.clamp(ttl, 1, 60));
        PVPUtils.LOGGER.info("[Music] cover DNS resolved host={} addresses={} durationMs={}",
                HOST, addresses.size(), MusicDiagnostics.milliseconds(started));
        return addresses;
    }

    private static byte[] response(InputStream input, long started) throws IOException {
        String[] fields = line(input).split(" ", 3);
        if (fields.length < 2 || !fields[0].startsWith("HTTP/1.") || !fields[1].equals("200")) {
            throw new IOException("QQ cover fallback HTTP rejected");
        }
        boolean chunked = false;
        long length = -1;
        int headers = 0;
        for (String header; !(header = line(input)).isEmpty();) {
            if (++headers > 100) throw new IOException("Too many image headers");
            String lower = header.toLowerCase(Locale.ROOT);
            if (lower.startsWith("transfer-encoding:")) chunked = lower.contains("chunked");
            if (lower.startsWith("content-length:")) {
                try {
                    length = Long.parseLong(header.substring(header.indexOf(':') + 1).trim());
                } catch (NumberFormatException error) {
                    throw new IOException("Invalid image length", error);
                }
            }
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (chunked) {
            while (true) {
                long chunk;
                try {
                    chunk = Long.parseLong(line(input).split(";", 2)[0].trim(), 16);
                } catch (NumberFormatException error) {
                    throw new IOException("Invalid image chunk", error);
                }
                if (chunk == 0) break;
                if (chunk < 0) throw new IOException("Invalid image chunk");
                copy(input, output, chunk, started);
                if (!line(input).isEmpty()) throw new IOException("Invalid image chunk end");
            }
        } else {
            copy(input, output, length, started);
        }
        if (output.size() == 0) throw new IOException("Empty cover image");
        return output.toByteArray();
    }

    private static void copy(InputStream input, ByteArrayOutputStream output, long length, long started) throws IOException {
        if (length < -1 || length > MAX_BYTES - output.size()) throw new IOException("Cover image is too large");
        byte[] buffer = new byte[8192];
        long remaining = length;
        while (remaining != 0) {
            if (MusicDiagnostics.milliseconds(started) > 8000) throw new IOException("QQ cover fallback timed out");
            int count = input.read(buffer, 0, remaining < 0 ? buffer.length : (int) Math.min(remaining, buffer.length));
            if (count < 0) {
                if (remaining > 0) throw new EOFException("Incomplete cover image");
                return;
            }
            if (output.size() + count > MAX_BYTES) throw new IOException("Cover image is too large");
            output.write(buffer, 0, count);
            if (remaining > 0) remaining -= count;
        }
    }

    private static String line(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int value; (value = input.read()) != -1;) {
            if (value == '\n') return bytes.toString(StandardCharsets.US_ASCII).stripTrailing();
            if (bytes.size() >= 8192) throw new IOException("Image header is too long");
            bytes.write(value);
        }
        throw new EOFException("Incomplete image headers");
    }
}
