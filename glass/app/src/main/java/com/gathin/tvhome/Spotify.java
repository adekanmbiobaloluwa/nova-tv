package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import org.json.*;

/**
 * Cozy's Spotify account: what is playing and the playback buttons. Signs in with PKCE, so no secret is kept in
 * the app. The tokens stay in the app's private storage on the TV. Call everything off the main thread.
 */
final class Spotify {
    private static final String REDIRECT = "http://127.0.0.1:8765/callback";
    private static final String SCOPES =
            "user-read-currently-playing user-read-playback-state user-modify-playback-state";

    static final class Track {
        String title = "", artist = "", art = "";
        boolean playing;
    }

    private final SharedPreferences prefs;

    Spotify(Context c) {
        prefs = c.getSharedPreferences("spotify", Context.MODE_PRIVATE);
    }

    boolean connected() {
        return !prefs.getString("refresh", "").isEmpty();
    }

    /** Step 1 from the phone page: the sign-in address for this Client ID. */
    String start(String clientId) {
        if (!clientId.matches("[0-9a-zA-Z]{32}")) return "That Client ID does not look right. It is 32 characters.";
        byte[] random = new byte[48];
        new SecureRandom().nextBytes(random);
        String verifier = base64(random);
        String state = verifier.substring(0, 12);
        prefs.edit().putString("client", clientId).putString("verifier", verifier).apply();
        try {
            String challenge = base64(MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            return "https://accounts.spotify.com/authorize?response_type=code&client_id=" + clientId
                    + "&redirect_uri=" + Uri.encode(REDIRECT) + "&scope=" + Uri.encode(SCOPES)
                    + "&state=" + state + "&code_challenge_method=S256&code_challenge=" + challenge;
        } catch (NoSuchAlgorithmException e) {
            return "This TV cannot sign in to Spotify.";
        }
    }

    /** Step 2: the address the phone ended up on after signing in. */
    String finish(String address) {
        Uri uri = Uri.parse(address.trim());
        String code = uri.isHierarchical() ? uri.getQueryParameter("code") : null;
        String verifier = prefs.getString("verifier", "");
        if (code == null || verifier.length() < 12
                || !verifier.substring(0, 12).equals(uri.getQueryParameter("state"))) {
            return "That is not the right address. Copy all of it, or start again.";
        }
        try {
            token("grant_type=authorization_code&code=" + Uri.encode(code) + "&redirect_uri=" + Uri.encode(REDIRECT)
                    + "&code_verifier=" + verifier);
            return "Spotify is connected. Play a song and look at the TV.";
        } catch (IOException | JSONException e) {
            return "Spotify said no: " + e.getMessage();
        }
    }

    /** The song on the account right now, or null if there is none. */
    Track now() throws IOException, JSONException {
        String body = call("GET", "currently-playing");
        if (body.isEmpty()) return null;
        JSONObject all = new JSONObject(body);
        JSONObject item = all.optJSONObject("item");
        if (item == null) return null;
        Track t = new Track();
        t.playing = all.optBoolean("is_playing");
        t.title = item.optString("name");
        JSONArray artists = item.optJSONArray("artists");
        for (int i = 0; artists != null && i < artists.length(); i++) {
            t.artist += (i > 0 ? ", " : "") + artists.getJSONObject(i).optString("name");
        }
        JSONObject album = item.optJSONObject("album");
        JSONArray images = album != null ? album.optJSONArray("images") : item.optJSONArray("images");
        if (images != null && images.length() > 0) t.art = images.getJSONObject(0).optString("url");
        return t;
    }

    void play() throws IOException, JSONException {
        call("PUT", "play");
    }

    void pause() throws IOException, JSONException {
        call("PUT", "pause");
    }

    /** What Cozy asked to hear: the id to play and its name, or null if Spotify has nothing like it. */
    String[] find(String words, String kind) throws IOException, JSONException {
        HttpURLConnection c = open("https://api.spotify.com/v1/search?limit=1&type=" + kind + "&q="
                + Uri.encode(words), "GET");
        c.setRequestProperty("Authorization", "Bearer " + access());
        int status = c.getResponseCode();
        if (status != 200) throw new IOException("Spotify answered " + status);
        JSONArray items = new JSONObject(read(c)).getJSONObject(kind + "s").getJSONArray("items");
        JSONObject first = items.optJSONObject(0);
        if (first == null) return null;
        return new String[]{first.getString("uri"), first.optString("name")};
    }

    /** The Spotify device to play on, the TV for preference, or null if none is awake. */
    String device() throws IOException, JSONException {
        JSONArray all = new JSONObject(call("GET", "devices")).getJSONArray("devices");
        String active = null;
        for (int i = 0; i < all.length(); i++) {
            JSONObject d = all.getJSONObject(i);
            if (d.optString("type").equalsIgnoreCase("TV")) return d.optString("id");
            if (d.optBoolean("is_active")) active = d.optString("id");
        }
        return active;
    }

    void start(String uri, String device) throws IOException, JSONException {
        JSONObject what = new JSONObject();
        if (uri.startsWith("spotify:track:")) what.put("uris", new JSONArray().put(uri));
        else what.put("context_uri", uri);
        HttpURLConnection c = open("https://api.spotify.com/v1/me/player/play?device_id=" + Uri.encode(device), "PUT");
        c.setRequestProperty("Authorization", "Bearer " + access());
        c.setRequestProperty("Content-Type", "application/json");
        c.setDoOutput(true);
        try (OutputStream out = c.getOutputStream()) {
            out.write(what.toString().getBytes(StandardCharsets.UTF_8));
        }
        int status = c.getResponseCode();
        if (status < 200 || status >= 300) throw new IOException("Spotify answered " + status);
    }

    void next() throws IOException, JSONException {
        call("POST", "next");
    }

    void previous() throws IOException, JSONException {
        call("POST", "previous");
    }

    private synchronized String access() throws IOException, JSONException {
        if (System.currentTimeMillis() > prefs.getLong("expires", 0)) {
            token("grant_type=refresh_token&refresh_token=" + Uri.encode(prefs.getString("refresh", "")));
        }
        return prefs.getString("access", "");
    }

    private synchronized void token(String form) throws IOException, JSONException {
        HttpURLConnection c = open("https://accounts.spotify.com/api/token", "POST");
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        c.setDoOutput(true);
        try (OutputStream out = c.getOutputStream()) {
            out.write((form + "&client_id=" + prefs.getString("client", "")).getBytes(StandardCharsets.UTF_8));
        }
        int status = c.getResponseCode();
        if (status != 200) {
            // A refused refresh token will never work again, so forget it.
            if (status == 400 && form.startsWith("grant_type=refresh_token")) prefs.edit().remove("refresh").apply();
            throw new IOException("sign-in answered " + status);
        }
        JSONObject got = new JSONObject(read(c));
        SharedPreferences.Editor edit = prefs.edit()
                .putString("access", got.getString("access_token"))
                .putLong("expires", System.currentTimeMillis() + (got.optLong("expires_in", 3600) - 60) * 1000);
        if (got.has("refresh_token")) edit.putString("refresh", got.getString("refresh_token"));
        edit.apply();
    }

    private String call(String method, String what) throws IOException, JSONException {
        HttpURLConnection c = open("https://api.spotify.com/v1/me/player/" + what, method);
        c.setRequestProperty("Authorization", "Bearer " + access());
        if (!method.equals("GET")) {
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(0);
            c.getOutputStream().close();
        }
        int status = c.getResponseCode();
        if (status == 204) return "";
        if (status < 200 || status >= 300) throw new IOException("Spotify answered " + status);
        return read(c);
    }

    private static HttpURLConnection open(String url, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        return c;
    }

    private static String read(HttpURLConnection c) throws IOException {
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) all.write(buf, 0, n);
            return all.toString("UTF-8");
        }
    }

    private static String base64(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
    }
}
