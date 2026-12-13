package com.campusfind;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

public class CampusClaim {
    public String id = "";
    public String itemId = "";
    public String claimantName = "";
    public String claimantEmail = "";
    public String claimantUid = "";
    public String ownerUid = "";
    public String message = "";
    public String status = "PENDING";
    public long createdAt;

    public JSONObject toJson() throws JSONException {
        JSONObject out = new JSONObject();
        out.put("id", id); out.put("itemId", itemId); out.put("claimantName", claimantName);
        out.put("claimantEmail", claimantEmail); out.put("claimantUid", claimantUid);
        out.put("ownerUid", ownerUid); out.put("message", message); out.put("status", status);
        out.put("createdAt", createdAt);
        return out;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new HashMap<>();
        out.put("id", id); out.put("itemId", itemId); out.put("claimantName", claimantName);
        out.put("claimantEmail", claimantEmail); out.put("claimantUid", claimantUid);
        out.put("ownerUid", ownerUid); out.put("message", message); out.put("status", status);
        out.put("createdAt", createdAt);
        return out;
    }

    public static CampusClaim fromMap(String documentId, Map<String, Object> data) {
        CampusClaim claim = new CampusClaim();
        claim.id = value(data, "id", documentId); claim.itemId = value(data, "itemId", "");
        claim.claimantName = value(data, "claimantName", "");
        claim.claimantEmail = value(data, "claimantEmail", "");
        claim.claimantUid = value(data, "claimantUid", ""); claim.ownerUid = value(data, "ownerUid", "");
        claim.message = value(data, "message", ""); claim.status = value(data, "status", "PENDING");
        Object time = data.get("createdAt");
        if (time instanceof Number) claim.createdAt = ((Number) time).longValue();
        return claim;
    }

    private static String value(Map<String, Object> data, String key, String fallback) {
        Object value = data.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    public static CampusClaim fromJson(JSONObject in) {
        CampusClaim claim = new CampusClaim();
        claim.id = in.optString("id"); claim.itemId = in.optString("itemId");
        claim.claimantName = in.optString("claimantName"); claim.claimantEmail = in.optString("claimantEmail");
        claim.claimantUid = in.optString("claimantUid"); claim.ownerUid = in.optString("ownerUid");
        claim.message = in.optString("message", in.optString("proof")); claim.status = in.optString("status", "PENDING");
        claim.createdAt = in.optLong("createdAt");
        return claim;
    }
}
