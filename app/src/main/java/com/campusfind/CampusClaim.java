package com.campusfind;

import org.json.JSONException;
import org.json.JSONObject;

public class CampusClaim {
    public String id = "";
    public String itemId = "";
    public String claimantName = "";
    public String claimantEmail = "";
    public String message = "";
    public String status = "PENDING";
    public long createdAt;

    public JSONObject toJson() throws JSONException {
        JSONObject out = new JSONObject();
        out.put("id", id); out.put("itemId", itemId); out.put("claimantName", claimantName);
        out.put("claimantEmail", claimantEmail); out.put("message", message); out.put("status", status);
        out.put("createdAt", createdAt);
        return out;
    }

    public static CampusClaim fromJson(JSONObject in) {
        CampusClaim claim = new CampusClaim();
        claim.id = in.optString("id"); claim.itemId = in.optString("itemId");
        claim.claimantName = in.optString("claimantName"); claim.claimantEmail = in.optString("claimantEmail");
        claim.message = in.optString("message", in.optString("proof")); claim.status = in.optString("status", "PENDING");
        claim.createdAt = in.optLong("createdAt");
        return claim;
    }
}
