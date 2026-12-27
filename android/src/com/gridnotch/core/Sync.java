package com.gridnotch.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The same sync rules and Firestore layout as Core/Sync.cs in the Windows app. */
public final class Sync {
    /** Set to a local server by the tests. */
    public static String testBase;

    public static final class Item {
        public String kind, id, data, device;
        public long updated, stamp;
        public boolean deleted;

        Item(String kind, String id, String data, long updated, String device, boolean deleted) {
            this.kind = kind; this.id = id; this.data = data; this.updated = updated; this.device = device; this.deleted = deleted;
        }

        String key() { return kind + "_" + id; }
    }

    public static final class Result {
        public int received, sent;
        /** Ids of clipboard items that were new on this device. */
        public final List<String> newClips = new ArrayList<String>();
    }

    private static String hash(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(String.format(Locale.US, "%02X", h[i] & 0xff));
            return b.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** The same city gets the same id on every device (see PlaceData in Core/Sync.cs). */
    public static String placeId(String list, String name, String zone, double lat, double lon) {
        return hash(list.equals("weather") ? String.format(Locale.US, "%s|%s|%.2f|%.2f", list, name, lat, lon) : list + "|" + name + "|" + zone);
    }

    private static long updatedOf(String kind, JSONObject o) {
        return o.optLong(kind.equals("clip") ? "copied" : "updated");
    }

    private static void mark(JSONObject seen, String key, String data, long updated) throws JSONException {
        seen.put(key, new JSONObject().put("h", hash(data)).put("u", updated));
    }

    private static boolean blankNote(JSONObject o) {
        return o.optString("title").length() == 0 && o.optString("body").length() == 0;
    }

    /** state is {"cursor":n,"user":"","seen":{}} and is updated in place. */
    public static Result run(Cloud cloud, JSONObject state, Store store, String device, long now) throws Exception {
        JSONObject seen = state.optJSONObject("seen");
        if (seen == null) state.put("seen", seen = new JSONObject());

        for (String kind : Store.KINDS) {
            List<String> known = new ArrayList<String>();
            for (Iterator<String> i = seen.keys(); i.hasNext(); ) {
                String k = i.next();
                if (k.startsWith(kind + "_")) known.add(k);
            }
            if (known.size() > 3 && store.ids(kind).isEmpty()) {
                for (String k : known) seen.remove(k);
                state.put("cursor", 0);
            }
        }

        // After an update that syncs something new, look at everything once: the older version skipped it.
        String kinds = java.util.Arrays.toString(Store.KINDS);
        if (!state.optString("kinds").equals(kinds)) state.put("cursor", 0).put("kinds", kinds);

        List<Item> remote = cloud.pull(Math.max(0, state.optLong("cursor") - 5000));

        Map<String, Item> dirty = new LinkedHashMap<String, Item>();
        for (String kind : Store.KINDS) {
            Set<String> present = new HashSet<String>();
            for (String id : store.ids(kind)) {
                JSONObject o = store.get(kind, id);
                if (o == null || kind.equals("note") && blankNote(o)) continue;
                String data = store.raw(kind, id), key = kind + "_" + id;
                present.add(key);
                // Places carry no edit time: a newly added one counts from now, so it beats an older removal.
                long when = updatedOf(kind, o);
                if (when == 0) when = now;
                JSONObject m = seen.optJSONObject(key);
                if (m != null) {
                    if (m.optString("h").equals(hash(data))) continue;
                    if (when <= m.optLong("u")) when = Math.max(now, m.optLong("u") + 1);
                }
                dirty.put(key, new Item(kind, id, data, when, device, false));
            }
            for (Iterator<String> i = seen.keys(); i.hasNext(); ) {
                String key = i.next();
                if (key.startsWith(kind + "_") && !present.contains(key))
                    dirty.put(key, new Item(kind, key.substring(kind.length() + 1), "", Math.max(now, seen.getJSONObject(key).optLong("u") + 1), device, true));
            }
        }

        Result result = new Result();
        long cursor = state.optLong("cursor");
        for (Item r : remote) {
            cursor = Math.max(cursor, r.stamp);
            if (!java.util.Arrays.asList(Store.KINDS).contains(r.kind)) continue;
            JSONObject m = seen.optJSONObject(r.key());
            if (m != null && m.optLong("u") == r.updated && !r.deleted) continue; // our own echo
            Item mine = dirty.get(r.key());
            if (mine != null && mine.updated > r.updated) continue;
            dirty.remove(r.key());
            boolean had = store.raw(r.kind, r.id) != null;
            if (r.deleted) {
                if (had) { store.remove(r.kind, r.id); result.received++; }
                seen.remove(r.key());
            } else {
                JSONObject value;
                try { value = new JSONObject(r.data); } catch (JSONException e) { continue; }
                store.put(r.kind, r.id, value);
                String local = store.raw(r.kind, r.id);
                if (local == null) continue;
                mark(seen, r.key(), local, r.updated);
                result.received++;
                if (!had && r.kind.equals("clip")) result.newClips.add(r.id);
            }
        }
        state.put("cursor", cursor);

        List<Item> send = new ArrayList<Item>(dirty.values());
        if (!send.isEmpty()) cloud.push(send);
        for (Item i : send)
            if (i.deleted) seen.remove(i.key());
            else mark(seen, i.key(), i.data, i.updated);
        result.sent = send.size();
        return result;
    }

    /** Firebase sign-in and Firestore over plain HTTPS. account is {project, apiKey, email, uid, refreshToken}. */
    public static final class Cloud {
        private final JSONObject account;
        private String token = "";
        private long expires;

        public Cloud(JSONObject account) { this.account = account; }

        private static String url(String host, String path) {
            return (testBase != null ? testBase : "https://" + host) + path;
        }

        private String docs() {
            return "projects/" + account.optString("project") + "/databases/(default)/documents";
        }

        private static String send(String url, String type, String body, String bearer) throws Exception {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", type);
                if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
                OutputStream out = c.getOutputStream();
                try { out.write(body.getBytes("UTF-8")); } finally { out.close(); }
                int code = c.getResponseCode();
                InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
                ByteArrayOutputStream all = new ByteArrayOutputStream();
                if (in != null) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
                    in.close();
                }
                String text = all.toString("UTF-8");
                if (code >= 400) {
                    String message = "Server error " + code;
                    try {
                        JSONObject error = text.startsWith("[") ? new JSONArray(text).getJSONObject(0) : new JSONObject(text);
                        message = error.getJSONObject("error").optString("message", message);
                    } catch (JSONException ignored) { }
                    throw new IOException(message);
                }
                return text;
            } finally { c.disconnect(); }
        }

        public void signIn(String email, String password, boolean create) throws Exception {
            JSONObject r = new JSONObject(send(url("identitytoolkit.googleapis.com", "/v1/accounts:" + (create ? "signUp" : "signInWithPassword") + "?key=" + account.optString("apiKey")),
                    "application/json", new JSONObject().put("email", email).put("password", password).put("returnSecureToken", true).toString(), null));
            account.put("email", email).put("uid", r.getString("localId")).put("refreshToken", r.getString("refreshToken"));
            token = r.getString("idToken");
            expires = System.currentTimeMillis() + 50 * 60000;
        }

        private String token() throws Exception {
            if (token.length() > 0 && System.currentTimeMillis() < expires) return token;
            JSONObject r = new JSONObject(send(url("securetoken.googleapis.com", "/v1/token?key=" + account.optString("apiKey")),
                    "application/x-www-form-urlencoded", "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(account.optString("refreshToken"), "UTF-8"), null));
            account.put("refreshToken", r.getString("refresh_token"));
            token = r.getString("id_token");
            expires = System.currentTimeMillis() + 50 * 60000;
            return token;
        }

        private String authorised(String path, JSONObject body) throws Exception {
            return send(url("firestore.googleapis.com", "/v1/" + path), "application/json", body.toString(), token());
        }

        private static SimpleDateFormat iso() {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f;
        }

        /** "2026-01-02T03:04:05.123456Z" to milliseconds. */
        private static long millis(String s) {
            if (s.length() < 19) return 0;
            try {
                long t = iso().parse(s.substring(0, 19)).getTime();
                if (s.length() > 20 && s.charAt(19) == '.') {
                    String digits = s.substring(20).replaceAll("[^0-9].*$", "") + "000";
                    t += Integer.parseInt(digits.substring(0, 3));
                }
                return t;
            } catch (ParseException e) { return 0; }
        }

        private static String value(JSONObject fields, String name, String type) {
            JSONObject v = fields.optJSONObject(name);
            return v == null ? "" : v.optString(type);
        }

        public List<Item> pull(long since) throws Exception {
            final int page = 1000;
            Map<String, Item> found = new LinkedHashMap<String, Item>();
            while (true) {
                String stamp = iso().format(new Date(since)) + String.format(Locale.US, ".%03dZ", since % 1000);
                JSONObject query = new JSONObject()
                        .put("from", new JSONArray().put(new JSONObject().put("collectionId", "items")))
                        .put("where", new JSONObject().put("fieldFilter", new JSONObject()
                                .put("field", new JSONObject().put("fieldPath", "stamp"))
                                .put("op", "GREATER_THAN_OR_EQUAL")
                                .put("value", new JSONObject().put("timestampValue", stamp))))
                        .put("orderBy", new JSONArray().put(new JSONObject().put("field", new JSONObject().put("fieldPath", "stamp")).put("direction", "ASCENDING")))
                        .put("limit", page);
                JSONArray rows = new JSONArray(authorised(docs() + "/users/" + account.optString("uid") + ":runQuery", new JSONObject().put("structuredQuery", query)));
                int count = 0;
                long last = since;
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject doc = rows.getJSONObject(i).optJSONObject("document");
                    if (doc == null) continue;
                    count++;
                    JSONObject f = doc.getJSONObject("fields");
                    JSONObject deleted = f.optJSONObject("deleted");
                    long u = 0;
                    try { u = Long.parseLong(value(f, "updated", "integerValue")); } catch (NumberFormatException ignored) { }
                    Item item = new Item(value(f, "kind", "stringValue"), value(f, "id", "stringValue"), value(f, "data", "stringValue"), u,
                            value(f, "device", "stringValue"), deleted != null && deleted.optBoolean("booleanValue"));
                    item.stamp = millis(value(f, "stamp", "timestampValue"));
                    found.put(item.key(), item);
                    last = Math.max(last, item.stamp);
                }
                if (count < page || last == since) break;
                since = last;
            }
            return new ArrayList<Item>(found.values());
        }

        private static JSONObject s(String v) throws JSONException { return new JSONObject().put("stringValue", v); }

        public void push(List<Item> items) throws Exception {
            for (int from = 0; from < items.size(); from += 100) {
                JSONArray writes = new JSONArray();
                for (Item i : items.subList(from, Math.min(items.size(), from + 100))) {
                    JSONObject fields = new JSONObject().put("kind", s(i.kind)).put("id", s(i.id)).put("data", s(i.data)).put("device", s(i.device))
                            .put("updated", new JSONObject().put("integerValue", String.valueOf(i.updated)))
                            .put("deleted", new JSONObject().put("booleanValue", i.deleted));
                    writes.put(new JSONObject()
                            .put("update", new JSONObject().put("name", docs() + "/users/" + account.optString("uid") + "/items/" + i.key()).put("fields", fields))
                            .put("updateTransforms", new JSONArray().put(new JSONObject().put("fieldPath", "stamp").put("setToServerValue", "REQUEST_TIME"))));
                }
                authorised(docs() + ":commit", new JSONObject().put("writes", writes));
            }
        }
    }
}
