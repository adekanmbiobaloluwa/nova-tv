package com.gathin.tvhome;

import android.net.Uri;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import org.json.*;

/** Finds titles like Cozy's favourites that are listed on Netflix in Nigeria. Call off the main thread. */
class Tmdb {
  private static final String API = "https://api.themoviedb.org/3/";
  private static final String REGION = "NG";
  private static final int[] NETFLIX = {8, 1796}; // standard and with-ads plans

  // type, search words, name shown on screen
  private static final String[][] FAVOURITES = {
      {"tv", "Heroes", "Heroes"},
      {"tv", "The Flash", "The Flash"},
      {"movie", "Mission: Cross 2", "Mission: Cross 2"},
      {"movie", "Mission: Cross", "Mission: Cross"}};

  private static JSONObject get(String path) throws IOException, JSONException {
    HttpURLConnection c = (HttpURLConnection) new URL(API + path).openConnection();
    c.setConnectTimeout(10000);
    c.setReadTimeout(10000);
    c.setRequestProperty("Authorization", "Bearer " + BuildConfig.TMDB_TOKEN);
    c.setRequestProperty("Accept", "application/json");
    try {
      int code = c.getResponseCode();
      if (code != 200) throw new IOException("TMDB answered " + code);
      try (InputStream in = c.getInputStream()) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        return new JSONObject(out.toString("UTF-8"));
      }
    } finally {
      c.disconnect();
    }
  }

  private static String name(JSONObject o) {
    String s = o.optString("title");
    return s.isEmpty() ? o.optString("name") : s;
  }

  /** The best-known result with exactly this name, otherwise the first result. */
  private static JSONObject find(String type, String words) throws IOException, JSONException {
    JSONArray found = get("search/" + type + "?query=" + Uri.encode(words)).getJSONArray("results");
    JSONObject best = null;
    for (int i = 0; i < found.length(); i++) {
      JSONObject o = found.getJSONObject(i);
      if (!name(o).equalsIgnoreCase(words)) continue;
      if (best == null || o.optInt("vote_count") > best.optInt("vote_count")) best = o;
    }
    if (best == null && found.length() > 0) best = found.getJSONObject(0);
    return best;
  }

  private static boolean onNetflix(String type, int id) throws IOException, JSONException {
    JSONObject region = get(type + "/" + id + "/watch/providers").getJSONObject("results").optJSONObject(REGION);
    if (region == null) return false;
    for (String plan : new String[] {"flatrate", "ads"}) {
      JSONArray list = region.optJSONArray(plan);
      if (list == null) continue;
      for (int i = 0; i < list.length(); i++) {
        int provider = list.getJSONObject(i).optInt("provider_id");
        for (int n : NETFLIX) if (provider == n) return true;
      }
    }
    return false;
  }

  /** The film or series' own title artwork (English where there is one), or "" if it has none. */
  static String logo(Pick p) throws IOException, JSONException {
    JSONArray logos = get(p.type + "/" + p.id + "/images?include_image_language=en,null").getJSONArray("logos");
    String other = "";
    for (int i = 0; i < logos.length(); i++) {
      JSONObject o = logos.getJSONObject(i);
      String path = o.optString("file_path");
      if (!path.endsWith(".png")) continue;
      if (o.optString("iso_639_1").equals("en")) return path;
      if (other.isEmpty()) other = path;
    }
    return other;
  }

  /** The title as a pick if it is listed on Netflix here, otherwise null. */
  static Pick lookup(String type, String words, String why) throws IOException, JSONException {
    if (words.isEmpty()) return null;
    JSONObject o = find(type, words);
    if (o == null || !onNetflix(type, o.getInt("id"))) return null;
    return pick(type, o, why);
  }

  private static Pick pick(String type, JSONObject o, String why) {
    String backdrop = o.isNull("backdrop_path") ? "" : o.optString("backdrop_path");
    if (backdrop.isEmpty()) return null;
    Pick p = new Pick();
    p.type = type;
    p.id = o.optInt("id");
    p.title = name(o);
    p.overview = o.optString("overview");
    p.backdrop = backdrop;
    p.poster = o.isNull("poster_path") ? "" : o.optString("poster_path");
    p.why = why;
    return p;
  }

  /** Popular on Netflix here, for the setup wall. */
  static List<Pick> popular(String type) throws IOException, JSONException {
    JSONArray list = get("discover/" + type + "?watch_region=" + REGION
        + "&with_watch_providers=8%7C1796&sort_by=popularity.desc").getJSONArray("results");
    List<Pick> out = new ArrayList<>();
    for (int i = 0; i < list.length(); i++) {
      Pick p = pick(type, list.getJSONObject(i), "");
      if (p != null) out.add(p);
    }
    return out;
  }

  /** The best-known film or series with this name, or null. */
  static Pick search(String words) throws IOException, JSONException {
    Pick best = null;
    int votes = -1;
    for (String type : new String[] {"tv", "movie"}) {
      JSONObject o = find(type, words);
      if (o == null || o.optInt("vote_count") <= votes) continue;
      Pick p = pick(type, o, "");
      if (p != null) {
        best = p;
        votes = o.optInt("vote_count");
      }
    }
    return best;
  }

  /** chosen: type, id, name from setup. liked: keys like "tv:123". skip: keys never to show. */
  static List<Pick> recommend(List<String[]> chosen, boolean useBuiltIn, Map<String, String> liked, Set<String> skip) throws IOException, JSONException {
    List<String[]> seeds = new ArrayList<>(); // type, id, name
    Set<String> watching = new HashSet<>();
    Map<String, Set<Integer>> genres = new HashMap<>();
    for (String[] c : chosen) {
      if (!watching.add(c[0] + ":" + c[1])) continue;
      seeds.add(c);
      JSONArray g = get(c[0] + "/" + c[1]).optJSONArray("genres");
      for (int i = 0; g != null && i < g.length(); i++) {
        genres.computeIfAbsent(c[0], k -> new LinkedHashSet<>()).add(g.getJSONObject(i).getInt("id"));
      }
    }
    for (String[] f : chosen.isEmpty() && useBuiltIn ? FAVOURITES : new String[0][]) {
      JSONObject o = find(f[0], f[1]);
      if (o == null || !watching.add(f[0] + ":" + o.getInt("id"))) continue;
      seeds.add(new String[] {f[0], String.valueOf(o.getInt("id")), f[2]});
      JSONArray g = o.optJSONArray("genre_ids");
      for (int i = 0; g != null && i < g.length(); i++) {
        genres.computeIfAbsent(f[0], k -> new LinkedHashSet<>()).add(g.getInt(i));
      }
    }
    for (Map.Entry<String, String> e : liked.entrySet()) {
      String[] key = e.getKey().split(":");
      seeds.add(0, new String[] {key[0], key[1], e.getValue()});
      watching.add(e.getKey());
    }

    Map<String, Pick> picks = new LinkedHashMap<>();
    int checks = 0;
    for (String[] s : seeds) {
      JSONArray list = get(s[0] + "/" + s[1] + "/recommendations").getJSONArray("results");
      int kept = 0;
      for (int i = 0; i < list.length() && kept < 4 && checks < 60; i++) {
        Pick p = pick(s[0], list.getJSONObject(i), "Because you watch " + s[2]);
        if (p == null || watching.contains(p.key()) || skip.contains(p.key()) || picks.containsKey(p.key())) continue;
        checks++;
        if (onNetflix(p.type, p.id)) {
          picks.put(p.key(), p);
          kept++;
        }
      }
    }
    // Top up with popular Netflix titles in the same kinds of story.
    for (Map.Entry<String, Set<Integer>> e : genres.entrySet()) {
      StringBuilder any = new StringBuilder();
      for (int g : e.getValue()) any.append(any.length() == 0 ? "" : "|").append(g);
      JSONArray list = get("discover/" + e.getKey() + "?watch_region=" + REGION
          + "&with_watch_providers=8%7C1796&sort_by=popularity.desc&with_genres=" + Uri.encode(any.toString()))
          .getJSONArray("results");
      int kept = 0;
      for (int i = 0; i < list.length() && kept < 5; i++) {
        Pick p = pick(e.getKey(), list.getJSONObject(i), "Popular on Netflix, in your kind of story");
        if (p == null || watching.contains(p.key()) || skip.contains(p.key()) || picks.containsKey(p.key())) continue;
        picks.put(p.key(), p);
        kept++;
      }
    }
    // Someone who chose nothing still gets something to look at.
    if (picks.isEmpty()) {
      for (Pick p : popular("movie")) {
        p.why = "Popular on Netflix";
        if (!skip.contains(p.key())) picks.put(p.key(), p);
      }
    }
    return new ArrayList<>(picks.values());
  }
}
