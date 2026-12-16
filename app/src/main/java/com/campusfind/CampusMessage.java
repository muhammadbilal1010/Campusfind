package com.campusfind;

import java.util.HashMap;
import java.util.Map;

public class CampusMessage {
    public String id = "";
    public String senderUid = "";
    public String senderName = "";
    public String body = "";
    public String kind = "TEXT";
    public long createdAt;

    public Map<String, Object> toMap() {
        Map<String, Object> data = new HashMap<>();
        data.put("senderUid", senderUid);
        data.put("senderName", senderName);
        data.put("body", body);
        data.put("kind", kind);
        data.put("createdAt", createdAt);
        return data;
    }

    public static CampusMessage fromMap(String id, Map<String, Object> data) {
        CampusMessage message = new CampusMessage();
        message.id = id;
        message.senderUid = string(data, "senderUid");
        message.senderName = string(data, "senderName");
        message.body = string(data, "body");
        message.kind = string(data, "kind");
        Object timestamp = data.get("createdAt");
        if (timestamp instanceof Number) message.createdAt = ((Number) timestamp).longValue();
        return message;
    }

    private static String string(Map<String, Object> data, String key) {
        Object value = data.get(key);
        return value == null ? "" : String.valueOf(value);
    }
}
