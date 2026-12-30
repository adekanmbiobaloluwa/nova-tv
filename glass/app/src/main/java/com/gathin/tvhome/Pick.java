package com.gathin.tvhome;

import org.json.JSONException;
import org.json.JSONObject;

/** One recommended movie or series. */
class Pick {
  /** Only filled for the setup wall; not saved. */
  String poster = "";

  String type, title, overview, backdrop, why;
  int id;

  String key() { return type + ":" + id; }

  JSONObject toJson() throws JSONException {
    return new JSONObject().put("type", type).put("id", id).put("title", title)
        .put("overview", overview).put("backdrop", backdrop).put("why", why);
  }

  static Pick fromJson(JSONObject o) throws JSONException {
    Pick p = new Pick();
    p.type = o.getString("type");
    p.id = o.getInt("id");
    p.title = o.getString("title");
    p.overview = o.optString("overview");
    p.backdrop = o.getString("backdrop");
    p.why = o.optString("why");
    return p;
  }
}
