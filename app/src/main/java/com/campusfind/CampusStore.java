<<<<<<< HEAD

=======
>>>>>>> bb0205b802dd9361823739d88a48f4156c40a7ed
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
<<<<<<< HEAD
            ArrayList<CampusItem> empty = new ArrayList<>();
            saveItems(context, empty);
            removeDemoReferences(context);
            return empty;
=======
            ArrayList<CampusItem> seeded = sampleItems();
            saveItems(context, seeded);
            return seeded;
>>>>>>> bb0205b802dd9361823739d88a48f4156c40a7ed
        }
        ArrayList<CampusItem> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
<<<<<<< HEAD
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
=======
            for (int i = 0; i < array.length(); i++) result.add(CampusItem.fromJson(array.getJSONObject(i)));
        } catch (JSONException ignored) { return sampleItems(); }
>>>>>>> bb0205b802dd9361823739d88a48f4156c40a7ed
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

<<<<<<< HEAD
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

=======
>>>>>>> bb0205b802dd9361823739d88a48f4156c40a7ed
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

<<<<<<< HEAD
=======
    private static CampusItem seed(String id, String type, String title, String category, String detail, String place, String date, long daysAgo) {
        CampusItem item = new CampusItem();
        item.id = id; item.type = type; item.title = title; item.category = category;
        item.description = detail; item.location = place; item.date = date;
        item.ownerName = "Campus community"; item.ownerEmail = "community@campusfind.test";
        item.status = "OPEN"; item.createdAt = System.currentTimeMillis() - daysAgo * 86400000L;
        return item;
    }

    private static ArrayList<CampusItem> sampleItems() {
        ArrayList<CampusItem> data = new ArrayList<>();
        data.add(seed("sample-1", "FOUND", "Blue student ID card", "Campus ID", "Found near the steps by the central library. Name is kept private so the owner can verify it.", "Central Library", "Today", 0));
        data.add(seed("sample-2", "LOST", "Navy canvas wallet", "Wallets", "Small navy wallet with a stitched edge. It has a brass keyring attached inside.", "Science Block", "Yesterday", 1));
        data.add(seed("sample-3", "FOUND", "Black fold-up umbrella", "Accessories", "Compact umbrella left beside the reading room entrance after the afternoon rain.", "Main Library", "Yesterday", 1));
        data.add(seed("sample-4", "LOST", "Silver laptop charger", "Electronics", "USB-C charger, 65W. I was working in the upstairs study area.", "Central Library", "10 Dec", 1));
        data.add(seed("sample-5", "FOUND", "Olive green water bottle", "Bottles", "Matte bottle with a small mountain sticker on the base.", "Student Centre", "9 Dec", 2));
        data.add(seed("sample-6", "LOST", "Graph paper notebook", "Books & notes", "A5 notebook with a maroon cover and loose engineering sketches inside.", "Engineering Block", "8 Dec", 3));
        data.add(seed("sample-7", "FOUND", "Calculator in grey case", "Electronics", "Scientific calculator picked up after the afternoon lab session.", "Engineering Lab 2", "7 Dec", 4));
        data.add(seed("sample-8", "FOUND", "Navy canvas wallet", "Wallets", "Found by the science block. A small brass keyring is tucked into the inside pocket.", "Science Block", "Today", 0));
        return data;
    }
>>>>>>> bb0205b802dd9361823739d88a48f4156c40a7ed
}
