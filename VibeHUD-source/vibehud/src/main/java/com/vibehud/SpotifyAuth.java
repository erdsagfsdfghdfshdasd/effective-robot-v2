package com.vibehud;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Spotify Authorization Code + PKCE flow (no client secret needed). */
public class SpotifyAuth {
    public static final String REDIRECT = "http://127.0.0.1:8888/callback";
    private static final String SCOPE =
            "user-read-playback-state user-modify-playback-state user-read-currently-playing";

    private final Config cfg;
    private final HttpClient http = HttpClient.newHttpClient();
    private String accessToken;
    private long expiresAt;
    private HttpServer server;

    public SpotifyAuth(Config cfg) {
        this.cfg = cfg;
    }

    public boolean isLoggedIn() {
        return cfg.refreshToken != null && !cfg.refreshToken.isEmpty();
    }

    public synchronized String token() throws Exception {
        if (!isLoggedIn()) throw new IllegalStateException("Not logged in");
        if (accessToken == null || System.currentTimeMillis() > expiresAt - 30_000) {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("grant_type", "refresh_token");
            f.put("refresh_token", cfg.refreshToken);
            f.put("client_id", cfg.clientId);
            store(tokenRequest(f));
        }
        return accessToken;
    }

    public synchronized void invalidate() {
        accessToken = null;
    }

    public synchronized void logout() {
        accessToken = null;
        cfg.refreshToken = "";
        cfg.save();
    }

    private synchronized void store(JsonObject j) {
        accessToken = j.get("access_token").getAsString();
        expiresAt = System.currentTimeMillis() + j.get("expires_in").getAsLong() * 1000L;
        if (j.has("refresh_token") && !j.get("refresh_token").isJsonNull()) {
            cfg.refreshToken = j.get("refresh_token").getAsString();
            cfg.save();
        }
    }

    /** Starts the local callback server and returns the URL the user must open. */
    public synchronized String beginLogin(Consumer<String> done) throws Exception {
        if (server != null) server.stop(0);

        String verifier = randomString(64);
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));

        HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 8888), 0);
        server = s;
        s.createContext("/callback", ex -> {
            Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
            String code = q.get("code");
            String resultMsg;
            boolean ok = false;
            if (code == null) {
                resultMsg = "Login cancelled or failed: " + q.getOrDefault("error", "unknown");
            } else {
                try {
                    Map<String, String> f = new LinkedHashMap<>();
                    f.put("grant_type", "authorization_code");
                    f.put("code", code);
                    f.put("redirect_uri", REDIRECT);
                    f.put("client_id", cfg.clientId);
                    f.put("code_verifier", verifier);
                    store(tokenRequest(f));
                    ok = true;
                    resultMsg = "Connected to Spotify!";
                } catch (Exception e) {
                    resultMsg = "Login failed: " + e.getMessage();
                }
            }
            String html = "<html><body style='font-family:sans-serif;background:#121212;color:#fff;"
                    + "text-align:center;padding-top:80px'><h1>" + (ok ? "Connected!" : "Oops")
                    + "</h1><p>" + (ok ? "You can close this tab and go back to Minecraft." : resultMsg)
                    + "</p></body></html>";
            byte[] body = html.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(200, body.length);
            try (var os = ex.getResponseBody()) {
                os.write(body);
            }
            new Thread(() -> s.stop(0)).start();
            done.accept(resultMsg);
        });
        s.start();

        return "https://accounts.spotify.com/authorize?client_id=" + enc(cfg.clientId)
                + "&response_type=code&redirect_uri=" + enc(REDIRECT)
                + "&code_challenge_method=S256&code_challenge=" + challenge
                + "&scope=" + enc(SCOPE);
    }

    private JsonObject tokenRequest(Map<String, String> form) throws Exception {
        String body = form.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
        HttpRequest r = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> res = http.send(r, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) {
            throw new RuntimeException("Spotify auth error " + res.statusCode() + ": " + res.body());
        }
        return JsonParser.parseString(res.body()).getAsJsonObject();
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null) return m;
        for (String p : raw.split("&")) {
            int i = p.indexOf('=');
            if (i > 0) {
                m.put(URLDecoder.decode(p.substring(0, i), StandardCharsets.UTF_8),
                        URLDecoder.decode(p.substring(i + 1), StandardCharsets.UTF_8));
            }
        }
        return m;
    }

    private static String enc(String v) {
        return URLEncoder.encode(v, StandardCharsets.UTF_8);
    }

    private static String randomString(int n) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(chars.charAt(r.nextInt(chars.length())));
        return sb.toString();
    }
}
