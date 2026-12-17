package com.campusfind;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Small account-scoped cache for offline display; Firestore remains the shared source of truth. */
public final class CampusStore {
    private static final String LEGACY_PREFS = "campusfind_local_v1";
    private static final String REMOVED_ITEMS_PREFS = "campusfind_removed_items_v1";
    private static final String REMOVED_ITEM_IDS = "removed_item_ids";
    private static final String ITEMS = "items";
    private static final String CLAIMS = "claims";
    private static String activeUid = "";

    private CampusStore() { }

    public static void useAccount(String uid) {
        activeUid = uid == null ? "" : uid;
    }

    private static SharedPreferences prefs(Context context) {
        String name = activeUid.isEmpty() ? LEGACY_PREFS : "campusfind_account_" + activeUid;
        return context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    public static String profileName(Context context) { return prefs(context).getString("profile_name", ""); }
    public static String profileEmail(Context context) { return prefs(context).getString("profile_email", ""); }

    public static void saveProfile(Context context, String name, String email) {
        prefs(context).edit().putString("profile_name", name).putString("profile_email", email).apply();
    }

    public static void clearProfile(Context context) {
        prefs(context).edit().remove("profile_name").remove("profile_email").apply();
    }

    /** Imports only reports authored by the account that just authenticated. */
    public static void migrateLegacyReports(Context context, String uid, String email) {
        SharedPreferences legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE);
        String raw = legacy.getString(ITEMS, "[]");
        ArrayList<CampusItem> current = items(context);
        Map<String, CampusItem> existing = new HashMap<>();
        for (CampusItem item : current) existing.put(item.id, item);
        ArrayList<CampusItem> toUpload = new ArrayList<>();
        try {
            JSONArray oldItems = new JSONArray(raw);
            for (int i = 0; i < oldItems.length(); i++) {
                CampusItem item = CampusItem.fromJson(oldItems.getJSONObject(i));
                if (item.id.startsWith("demo-") || item.id.startsWith("sample-")) continue;
                if (removedItemIds(context).contains(item.id)) continue;
                if (!item.ownerEmail.equalsIgnoreCase(email)) continue;
                item.ownerUid = uid;
                if (existing.containsKey(item.id)) {
                    current.set(current.indexOf(existing.get(item.id)), item);
                } else {
                    current.add(0, item);
                }
                toUpload.add(item);
            }
        } catch (JSONException ignored) { }

        saveItems(context, current);
        for (CampusItem item : toUpload) FirebaseCloud.saveItem(context, item,
                () -> removeLegacyReport(context, item.id));
    }

    private static void removeLegacyReport(Context context, String id) {
        SharedPreferences legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE);
        JSONArray retained = new JSONArray();
        try {
            JSONArray oldItems = new JSONArray(legacy.getString(ITEMS, "[]"));
            for (int i = 0; i < oldItems.length(); i++) {
                JSONObject item = oldItems.getJSONObject(i);
                if (!id.equals(item.optString("id"))) retained.put(item);
            }
        } catch (JSONException ignored) { }
        legacy.edit().putString(ITEMS, retained.toString()).apply();
    }

    public static ArrayList<CampusItem> items(Context context) {
        SharedPreferences p = prefs(context);
        ArrayList<CampusItem> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(p.getString(ITEMS, "[]"));
            for (int i = 0; i < array.length(); i++) result.add(CampusItem.fromJson(array.getJSONObject(i)));
        } catch (JSONException ignored) { }

        Set<String> removed = removedItemIds(context);
        boolean removedStaleItems = result.removeIf(item -> item.id.startsWith("sample-")
                || item.id.startsWith("demo-found-") || item.id.startsWith("demo-lost-")
                || removed.contains(item.id));
        if (removedStaleItems) saveItems(context, result);
        return result;
    }

    public static void saveItems(Context context, ArrayList<CampusItem> items) {
        JSONArray array = new JSONArray();
        for (CampusItem item : items) try { array.put(item.toJson()); } catch (JSONException ignored) { }
        prefs(context).edit().putString(ITEMS, array.toString()).apply();
    }

    public static void markItemRemovedLocally(Context context, String itemId) {
        if (itemId == null || itemId.isEmpty()) return;
        SharedPreferences removedPrefs = context.getSharedPreferences(REMOVED_ITEMS_PREFS, Context.MODE_PRIVATE);
        Set<String> removed = new HashSet<>(removedPrefs.getStringSet(REMOVED_ITEM_IDS, new HashSet<>()));
        removed.add(itemId);
        removedPrefs.edit().putStringSet(REMOVED_ITEM_IDS, removed).apply();
        ArrayList<CampusItem> current = items(context);
        current.removeIf(item -> item.id.equals(itemId));
        saveItems(context, current);
    }

    private static Set<String> removedItemIds(Context context) {
        SharedPreferences removedPrefs = context.getSharedPreferences(REMOVED_ITEMS_PREFS, Context.MODE_PRIVATE);
        return new HashSet<>(removedPrefs.getStringSet(REMOVED_ITEM_IDS, new HashSet<>()));
    }

    public static void replaceRemoteItems(Context context, ArrayList<CampusItem> remote) {
        Set<String> removed = removedItemIds(context);
        remote.removeIf(item -> removed.contains(item.id));
        ArrayList<CampusItem> previous = items(context);
        Map<String, String> localPhotos = new HashMap<>();
        for (CampusItem item : previous) {
            if (!item.imageUri.isEmpty()) localPhotos.put(item.id, item.imageUri);
        }
        for (CampusItem item : remote) {
            if (item.imageUri.isEmpty() && localPhotos.containsKey(item.id)) item.imageUri = localPhotos.get(item.id);
        }
        saveItems(context, remote);
    }

    public static void updateItemImageReference(Context context, String itemId, String imageReference) {
        ArrayList<CampusItem> items = items(context);
        for (CampusItem item : items) {
            if (item.id.equals(itemId)) {
                item.imageUri = imageReference;
                saveItems(context, items);
                return;
            }
        }
    }

    public static void upsertItem(Context context, CampusItem item) {
        upsertItem(context, item, null);
    }

    public static void upsertItem(Context context, CampusItem item, Runnable onSaved) {
        if (item.ownerUid.isEmpty()) item.ownerUid = FirebaseCloud.currentUid();
        ArrayList<CampusItem> items = items(context);
        boolean replaced = false;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id.equals(item.id)) { items.set(i, item); replaced = true; break; }
        }
        if (!replaced) items.add(0, item);
        saveItems(context, items);
        FirebaseCloud.saveItem(context, item, onSaved);
    }

    public static boolean deleteItem(Context context, String id, String requesterUid) {
        ArrayList<CampusItem> items = items(context);
        boolean canDelete = false;
        for (int i = 0; i < items.size(); i++) {
            CampusItem item = items.get(i);
            if (item.id.equals(id) && !requesterUid.isEmpty() && item.ownerUid.equals(requesterUid)) {
                items.remove(i);
                canDelete = true;
                break;
            }
        }
        if (!canDelete) return false;

        markItemRemovedLocally(context, id);
        saveItems(context, items);
        Set<String> saved = savedIds(context);
        saved.remove(id);
        prefs(context).edit().putStringSet("saved_ids", saved).apply();
        FirebaseCloud.saveSavedIds(context, saved);

        ArrayList<CampusClaim> claims = claims(context);
        claims.removeIf(claim -> claim.itemId.equals(id));
        saveClaims(context, claims);
        FirebaseCloud.deleteItem(context, id);
        return true;
    }

    public static ArrayList<CampusClaim> claims(Context context) {
        ArrayList<CampusClaim> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs(context).getString(CLAIMS, "[]"));
            for (int i = 0; i < array.length(); i++) result.add(CampusClaim.fromJson(array.getJSONObject(i)));
        } catch (JSONException ignored) { }
        return result;
    }

    /** Local cache write; call upsertClaim when this change should be sent to Firestore. */
    public static void saveClaims(Context context, ArrayList<CampusClaim> claims) {
        JSONArray array = new JSONArray();
        for (CampusClaim claim : claims) try { array.put(claim.toJson()); } catch (JSONException ignored) { }
        prefs(context).edit().putString(CLAIMS, array.toString()).apply();
    }

    public static void replaceRemoteClaims(Context context, ArrayList<CampusClaim> claims) {
        saveClaims(context, claims);
    }

    public static void upsertClaim(Context context, CampusClaim claim) {
        upsertClaim(context, claim, null);
    }

    public static void upsertClaim(Context context, CampusClaim claim, Runnable onSynced) {
        if (claim.claimantUid.isEmpty()) claim.claimantUid = FirebaseCloud.currentUid();
        ArrayList<CampusClaim> claims = claims(context);
        boolean replaced = false;
        for (int i = 0; i < claims.size(); i++) {
            if (claims.get(i).id.equals(claim.id)) { claims.set(i, claim); replaced = true; break; }
        }
        if (!replaced) claims.add(0, claim);
        saveClaims(context, claims);
        FirebaseCloud.saveClaim(context, claim, onSynced);
    }

    public static void addClaim(Context context, CampusClaim claim) {
        upsertClaim(context, claim);
    }

    public static void addClaim(Context context, CampusClaim claim, Runnable onSent) {
        upsertClaim(context, claim, onSent);
    }

    public static Set<String> savedIds(Context context) {
        return new HashSet<>(prefs(context).getStringSet("saved_ids", new HashSet<>()));
    }

    public static void replaceRemoteSavedIds(Context context, Set<String> ids) {
        prefs(context).edit().putStringSet("saved_ids", new HashSet<>(ids)).apply();
    }

    public static void toggleSaved(Context context, String id) {
        Set<String> saved = savedIds(context);
        if (!saved.add(id)) saved.remove(id);
        prefs(context).edit().putStringSet("saved_ids", saved).apply();
        FirebaseCloud.saveSavedIds(context, saved);
    }

    public static String today() {
        return new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new Date());
    }
}
