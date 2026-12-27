package com.gridnotch.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import org.json.JSONException;
import org.json.JSONObject;

/** Everything on this device: {"reminder":{id:{}}, "note":{id:{}}, "clip":{id:{}}}. */
public final class Store {
    public static final String[] KINDS = {"reminder", "note", "clip", "place"};
    public static final int MAX_CLIPS = 40, MAX_CLIP_LENGTH = 100000;

    private final File file;
    private JSONObject root = new JSONObject();

    public Store(File folder) {
        file = new File(folder, "data.json");
        try {
            if (file.exists()) root = new JSONObject(read(file));
        } catch (Exception e) {
            // Keep the unreadable file rather than overwriting it.
            file.renameTo(new File(folder, "data.json.damaged"));
        }
    }

    public static String newId() { return UUID.randomUUID().toString().replace("-", ""); }

    public static String read(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally { in.close(); }
    }

    public static void write(File f, String text) {
        File tmp = new File(f.getPath() + ".tmp");
        try {
            FileOutputStream out = new FileOutputStream(tmp);
            try { out.write(text.getBytes("UTF-8")); } finally { out.close(); }
            tmp.renameTo(f);
        } catch (IOException ignored) { }
    }

    private JSONObject kind(String kind) {
        JSONObject o = root.optJSONObject(kind);
        if (o == null) {
            o = new JSONObject();
            try { root.put(kind, o); } catch (JSONException ignored) { }
        }
        return o;
    }

    public synchronized List<String> ids(String kind) {
        List<String> ids = new ArrayList<String>();
        for (Iterator<String> i = kind(kind).keys(); i.hasNext(); ) ids.add(i.next());
        return ids;
    }

    /** A copy, so callers can change it freely and then put it back. */
    public synchronized JSONObject get(String kind, String id) {
        JSONObject o = kind(kind).optJSONObject(id);
        try { return o == null ? null : new JSONObject(o.toString()); } catch (JSONException e) { return null; }
    }

    public synchronized String raw(String kind, String id) {
        JSONObject o = kind(kind).optJSONObject(id);
        return o == null ? null : o.toString();
    }

    public synchronized void put(String kind, String id, JSONObject value) {
        try { kind(kind).put(id, new JSONObject(value.toString())); } catch (JSONException ignored) { }
        if (kind.equals("clip")) trimClips();
        write(file, root.toString());
    }

    public synchronized void remove(String kind, String id) {
        kind(kind).remove(id);
        write(file, root.toString());
    }

    /** Adds text to send to the other devices; false if it is empty, too long or already newest. */
    public synchronized boolean sendClip(String text, String device, long now) {
        if (text == null || text.trim().length() == 0 || text.length() > MAX_CLIP_LENGTH) return false;
        String newest = null, same = null;
        long best = -1;
        for (String id : ids("clip")) {
            JSONObject c = kind("clip").optJSONObject(id);
            if (c.optLong("copied") > best) { best = c.optLong("copied"); newest = c.optString("text"); }
            if (c.optString("text").equals(text)) same = id;
        }
        if (text.equals(newest)) return false;
        if (same != null) kind("clip").remove(same);
        try { put("clip", newId(), new JSONObject().put("text", text).put("device", device).put("copied", now)); }
        catch (JSONException e) { return false; }
        return true;
    }

    private void trimClips() {
        while (kind("clip").length() > MAX_CLIPS) {
            String oldest = null;
            long best = Long.MAX_VALUE;
            for (String id : ids("clip")) {
                long t = kind("clip").optJSONObject(id).optLong("copied");
                if (t < best) { best = t; oldest = id; }
            }
            kind("clip").remove(oldest);
        }
    }
}
