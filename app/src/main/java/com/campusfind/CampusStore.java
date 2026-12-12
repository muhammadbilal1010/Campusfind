//campus store ok
package com.campusfind;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class CampusStore {
    private static final String PREFS = "campusfind_local_v1";
    private static final String ITEMS = "items";
    private static final String CLAIMS = "claims";
    private CampusStore() { }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String profileName(Context context) { return prefs(context).getString("profile_name", ""); }
    public static String profileEmail(Context context) { return prefs(context).getString("profile_email", ""); }
    public static void saveProfile(Context context, String name, String email) {
        prefs(context).edit().putString("profile_name", name).putString("profile_email", email).apply();
    }
    public static void clearProfile(Context context) {
        prefs(context).edit().remove("profile_name").remove("profile_email").apply();
    }

    public static ArrayList<CampusItem> items(Context context) {
        SharedPreferences p = prefs(context);
        String raw = p.getString(ITEMS, null);
        if (raw == null) {
            ArrayList<CampusItem> empty = new ArrayList<>();
            saveItems(context, empty);
            removeDemoReferences(context);
            return empty;
        }
        ArrayList<CampusItem> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            boolean removedDemoItems = false;
            for (int i = 0; i < array.length(); i++) {
                CampusItem item = CampusItem.fromJson(array.getJSONObject(i));
                if (item.id.startsWith("sample-")) removedDemoItems = true;
                else result.add(item);
            }
            if (removedDemoItems) {
                saveItems(context, result);
                removeDemoReferences(context);
            }
        } catch (JSONException ignored) {
            saveItems(context, result);
            removeDemoReferences(context);
            return result;
        }
        return result;
    }

    public static void saveItems(Context context, ArrayList<CampusItem> items) {
        JSONArray array = new JSONArray();
        for (CampusItem item : items) try { array.put(item.toJson()); } catch (JSONException ignored) { }
        prefs(context).edit().putString(ITEMS, array.toString()).apply();
    }

    public static void upsertItem(Context context, CampusItem item) {
        ArrayList<CampusItem> items = items(context);
        boolean replaced = false;
        for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(item.id)) { items.set(i, item); replaced = true; break; }
        if (!replaced) items.add(0, item);
        saveItems(context, items);
    }

    public static boolean deleteItem(Context context, String id, String requesterEmail) {
        ArrayList<CampusItem> items = items(context);
        boolean canDelete = false;
        for (int i = 0; i < items.size(); i++) {
            CampusItem item = items.get(i);
            if (item.id.equals(id) && item.ownerEmail.equalsIgnoreCase(requesterEmail)) {
                items.remove(i);
                canDelete = true;
                break;
            }
        }
        if (!canDelete) return false;

        saveItems(context, items);
        Set<String> saved = savedIds(context);
        saved.remove(id);
        prefs(context).edit().putStringSet("saved_ids", saved).apply();

        ArrayList<CampusClaim> claims = claims(context);
        claims.removeIf(claim -> claim.itemId.equals(id));
        saveClaims(context, claims);
        return true;
    }

    private static void removeDemoReferences(Context context) {
        Set<String> saved = savedIds(context);
        saved.removeIf(id -> id.startsWith("sample-"));
        prefs(context).edit().putStringSet("saved_ids", saved).apply();

        ArrayList<CampusClaim> claims = claims(context);
        claims.removeIf(claim -> claim.itemId.startsWith("sample-"));
        saveClaims(context, claims);
    }

    public static ArrayList<CampusClaim> claims(Context context) {
        ArrayList<CampusClaim> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs(context).getString(CLAIMS, "[]"));
            for (int i = 0; i < array.length(); i++) result.add(CampusClaim.fromJson(array.getJSONObject(i)));
        } catch (JSONException ignored) { }
        return result;
    }

    public static void saveClaims(Context context, ArrayList<CampusClaim> claims) {
        JSONArray array = new JSONArray();
        for (CampusClaim claim : claims) try { array.put(claim.toJson()); } catch (JSONException ignored) { }
        prefs(context).edit().putString(CLAIMS, array.toString()).apply();
    }

    public static void addClaim(Context context, CampusClaim claim) {
        ArrayList<CampusClaim> claims = claims(context); claims.add(0, claim); saveClaims(context, claims);
    }

    public static Set<String> savedIds(Context context) {
        return new HashSet<>(prefs(context).getStringSet("saved_ids", new HashSet<>()));
    }
    public static void toggleSaved(Context context, String id) {
        Set<String> saved = savedIds(context);
        if (!saved.add(id)) saved.remove(id);
        prefs(context).edit().putStringSet("saved_ids", saved).apply();
    }

    public static String today() {
        return new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new Date());
    }

}
