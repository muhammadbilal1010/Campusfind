package com.campusfind;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

public class CampusItem {
    public static final String FIRESTORE_PHOTO_MARKER = "firestore://photo";
    public String id = "";
    public String type = "FOUND";
    public String title = "";
    public String category = "Other";
    public String description = "";
    public String location = "";
    public String date = "";
    public String ownerName = "";
    public String ownerEmail = "";
    public String ownerUid = "";
    public String status = "OPEN";
    public String imageUri = "";
    public long createdAt;

    public JSONObject toJson() throws JSONException {
        JSONObject out = new JSONObject();
        out.put("id", id); out.put("type", type); out.put("title", title);
        out.put("category", category); out.put("description", description);
        out.put("location", location); out.put("date", date); out.put("ownerName", ownerName);
        out.put("ownerEmail", ownerEmail); out.put("ownerUid", ownerUid);
        out.put("status", status); out.put("imageUri", imageUri);
        out.put("createdAt", createdAt);
        return out;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new HashMap<>();
        out.put("id", id); out.put("type", type); out.put("title", title);
        out.put("category", category); out.put("description", description);
        out.put("location", location); out.put("date", date); out.put("ownerName", ownerName);
        // The poster's email stays private; ownership checks use the Firebase UID.
        out.put("ownerUid", ownerUid);
        // Only shared photo references belong in Firestore; device-only content URIs stay local.
        out.put("status", status);
        out.put("imageUri", imageUri.startsWith("https://") || imageUri.startsWith("firestore://") ? imageUri : "");
        out.put("createdAt", createdAt);
        return out;
    }

    public static CampusItem fromMap(String documentId, Map<String, Object> data) {
        CampusItem item = new CampusItem();
        item.id = value(data, "id", documentId); item.type = value(data, "type", "FOUND");
        item.title = value(data, "title", ""); item.category = value(data, "category", "Other");
        item.description = value(data, "description", ""); item.location = value(data, "location", "");
        item.date = value(data, "date", ""); item.ownerName = value(data, "ownerName", "");
        item.ownerEmail = value(data, "ownerEmail", ""); item.ownerUid = value(data, "ownerUid", "");
        item.status = value(data, "status", "OPEN"); item.imageUri = value(data, "imageUri", "");
        Object time = data.get("createdAt");
        if (time instanceof Number) item.createdAt = ((Number) time).longValue();
        return item;
    }

    private static String value(Map<String, Object> data, String key, String fallback) {
        Object value = data.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    public static CampusItem fromJson(JSONObject in) {
        CampusItem item = new CampusItem();
        item.id = in.optString("id"); item.type = in.optString("type", "FOUND");
        item.title = in.optString("title"); item.category = in.optString("category", "Other");
        item.description = in.optString("description"); item.location = in.optString("location");
        item.date = in.optString("date"); item.ownerName = in.optString("ownerName");
        item.ownerEmail = in.optString("ownerEmail"); item.status = in.optString("status", "OPEN");
        item.ownerUid = in.optString("ownerUid");
        item.imageUri = in.optString("imageUri"); item.createdAt = in.optLong("createdAt");
        return item;
    }
}
