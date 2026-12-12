package com.campusfind;

import org.json.JSONException;
import org.json.JSONObject;

public class CampusItem {
    public String id = "";
    public String type = "FOUND";
    public String title = "";
    public String category = "Other";
    public String description = "";
    public String location = "";
    public String date = "";
    public String ownerName = "";
    public String ownerEmail = "";
    public String status = "OPEN";
    public String imageUri = "";
    public long createdAt;

    public JSONObject toJson() throws JSONException {
        JSONObject out = new JSONObject();
        out.put("id", id); out.put("type", type); out.put("title", title);
        out.put("category", category); out.put("description", description);
        out.put("location", location); out.put("date", date); out.put("ownerName", ownerName);
        out.put("ownerEmail", ownerEmail); out.put("status", status); out.put("imageUri", imageUri);
        out.put("createdAt", createdAt);
        return out;
    }

    public static CampusItem fromJson(JSONObject in) {
        CampusItem item = new CampusItem();
        item.id = in.optString("id"); item.type = in.optString("type", "FOUND");
        item.title = in.optString("title"); item.category = in.optString("category", "Other");
        item.description = in.optString("description"); item.location = in.optString("location");
        item.date = in.optString("date"); item.ownerName = in.optString("ownerName");
        item.ownerEmail = in.optString("ownerEmail"); item.status = in.optString("status", "OPEN");
        item.imageUri = in.optString("imageUri"); item.createdAt = in.optLong("createdAt");
        return item;
    }
}
