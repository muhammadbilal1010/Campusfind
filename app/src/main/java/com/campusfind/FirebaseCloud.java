package com.campusfind;

import android.content.Context;
import android.util.Log;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Firebase authentication helpers and live Firestore synchronization for the campus board. */
public final class FirebaseCloud {
    public interface ProfileCallback {
        void onLoaded(String displayName);
    }

    public interface ErrorCallback {
        void onError(String message);
    }

    public interface MessagesCallback {
        void onMessages(ArrayList<CampusMessage> messages);
    }

    private static final String TAG = "CampusFindFirebase";
    private static final Map<String, ListenerRegistration> ownerClaimListeners = new HashMap<>();
    private static final Map<String, Map<String, CampusClaim>> claimSources = new HashMap<>();
    private static ListenerRegistration itemListener;
    private static ListenerRegistration myClaimListener;
    private static ListenerRegistration allClaimListener;
    private static ListenerRegistration userListener;
    private static ListenerRegistration conversationListener;
    private static Context appContext;
    private static String syncedUid = "";
    private static boolean syncedAdmin;
    private static Runnable changeCallback;
    private static ErrorCallback errorCallback;

    private FirebaseCloud() { }

    public static boolean isConfigured(Context context) {
        try {
            return !FirebaseApp.getApps(context).isEmpty()
                    && FirebaseApp.getInstance().getOptions().getApplicationId() != null;
        } catch (IllegalStateException exception) {
            return false;
        }
    }

    public static FirebaseAuth auth() {
        return FirebaseAuth.getInstance();
    }

    public static String currentUid() {
        try {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            return user == null ? "" : user.getUid();
        } catch (IllegalStateException exception) {
            return "";
        }
    }

    public static void loadProfile(Context context, String uid, ProfileCallback callback) {
        FirebaseFirestore.getInstance().collection("users").document(uid).get()
                .addOnSuccessListener(document -> {
                    String name = document.getString("displayName");
                    callback.onLoaded(name == null ? "" : name);
                })
                .addOnFailureListener(error -> {
                    Log.w(TAG, "Unable to load the user's profile", error);
                    callback.onLoaded("");
                });
    }

    public static void saveProfile(Context context, String uid, String name, String email) {
        if (uid == null || uid.isEmpty()) return;
        Map<String, Object> profile = new HashMap<>();
        profile.put("uid", uid);
        profile.put("displayName", name == null ? "" : name.trim());
        profile.put("email", email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT));
        profile.put("updatedAt", com.google.firebase.firestore.FieldValue.serverTimestamp());
        FirebaseFirestore.getInstance().collection("users").document(uid).set(profile, SetOptions.merge())
                .addOnFailureListener(error -> reportFailure("Profile could not be saved", error));
    }

    public static void saveSavedIds(Context context, Set<String> ids) {
        String uid = currentUid();
        if (uid.isEmpty()) return;
        Map<String, Object> update = new HashMap<>();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        update.put("uid", uid);
        update.put("email", user == null ? "" : user.getEmail());
        update.put("savedItemIds", new ArrayList<>(ids));
        FirebaseFirestore.getInstance().collection("users").document(uid).set(update, SetOptions.merge())
                .addOnFailureListener(error -> reportFailure("Saved items could not be synced", error));
    }

    public static void saveItem(Context context, CampusItem item) {
        saveItem(context, item, null);
    }

    public static void saveItem(Context context, CampusItem item, Runnable onSaved) {
        String uid = currentUid();
        if (uid.isEmpty() || item.id.isEmpty() || (!uid.equals(item.ownerUid) && !syncedAdmin)) return;
        FirebaseFirestore.getInstance().collection("items").document(item.id).set(item.toMap())
                .addOnSuccessListener(ignored -> { if (onSaved != null) onSaved.run(); })
                .addOnFailureListener(error -> reportFailure("Report could not be synced", error));
    }

    public static void saveClaim(Context context, CampusClaim claim) {
        saveClaim(context, claim, null);
    }

    public static void saveClaim(Context context, CampusClaim claim, Runnable onSent) {
        if (currentUid().isEmpty() || claim.id.isEmpty()) return;
        FirebaseFirestore.getInstance().collection("claims").document(claim.id).set(claim.toMap())
                .addOnSuccessListener(ignored -> { if (onSent != null) onSent.run(); })
                .addOnFailureListener(error -> reportFailure("Claim message could not be sent", error));
    }

    public static void listenConversation(String claimId, MessagesCallback callback) {
        stopConversation();
        conversationListener = FirebaseFirestore.getInstance().collection("claims").document(claimId)
                .collection("messages").orderBy("createdAt", Query.Direction.ASCENDING)
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) { reportFailure("Conversation could not be loaded", error); return; }
                    if (snapshot == null) return;
                    ArrayList<CampusMessage> messages = new ArrayList<>();
                    for (DocumentSnapshot document : snapshot.getDocuments()) {
                        Map<String, Object> data = document.getData();
                        if (data != null) messages.add(CampusMessage.fromMap(document.getId(), data));
                    }
                    callback.onMessages(messages);
                });
    }

    public static void stopConversation() {
        if (conversationListener != null) conversationListener.remove();
        conversationListener = null;
    }

    public static void sendConversationMessage(Context context, CampusClaim claim,
                                               String body, String kind, Runnable onSent) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || claim == null || body == null || body.trim().isEmpty()) return;
        String uid = user.getUid();
        if (!uid.equals(claim.ownerUid) && !uid.equals(claim.claimantUid)) return;

        Map<String, Object> data = new HashMap<>();
        data.put("senderUid", uid);
        data.put("senderName", CampusStore.profileName(context));
        data.put("body", body.trim());
        data.put("kind", kind);
        data.put("createdAt", System.currentTimeMillis());
        FirebaseFirestore.getInstance().collection("claims").document(claim.id).collection("messages")
                .document().set(data)
                .addOnSuccessListener(ignored -> { if (onSent != null) onSent.run(); })
                .addOnFailureListener(error -> reportFailure("Message could not be sent", error));
    }

    public static void startSync(Context context, String uid, boolean admin,
                                 Runnable changed, ErrorCallback errors) {
        stopSync();
        appContext = context.getApplicationContext();
        syncedUid = uid;
        syncedAdmin = admin;
        changeCallback = changed;
        errorCallback = errors;
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        userListener = db.collection("users").document(uid).addSnapshotListener((document, error) -> {
            if (error != null) { reportFailure("Your account data could not be loaded", error); return; }
            if (document == null || !document.exists() || appContext == null) return;
            Object savedValue = document.get("savedItemIds");
            if (savedValue instanceof List) {
                Set<String> saved = new HashSet<>();
                for (Object id : (List<?>) savedValue) if (id instanceof String) saved.add((String) id);
                CampusStore.replaceRemoteSavedIds(appContext, saved);
            }
            String name = document.getString("displayName");
            if (name != null && !name.trim().isEmpty()) {
                String email = document.getString("email");
                if (email == null) email = CampusStore.profileEmail(appContext);
                CampusStore.saveProfile(appContext, name, email);
            }
            notifyChanged();
        });

        itemListener = db.collection("items").addSnapshotListener((snapshot, error) -> {
            if (error != null) { reportFailure("Reports could not be loaded", error); return; }
            if (snapshot == null || appContext == null) return;
            ArrayList<CampusItem> items = new ArrayList<>();
            for (DocumentSnapshot document : snapshot.getDocuments()) {
                Map<String, Object> data = document.getData();
                if (data != null) items.add(CampusItem.fromMap(document.getId(), data));
            }
            CampusStore.replaceRemoteItems(appContext, items);
            updateOwnerClaimListeners(db, items);
            notifyChanged();
        });

        listenForClaims("claimant", db.collection("claims").whereEqualTo("claimantUid", uid));
        if (admin) listenForClaims("admin", db.collection("claims"));
    }

    public static void stopSync() {
        stopConversation();
        if (itemListener != null) itemListener.remove();
        if (myClaimListener != null) myClaimListener.remove();
        if (allClaimListener != null) allClaimListener.remove();
        if (userListener != null) userListener.remove();
        itemListener = null;
        myClaimListener = null;
        allClaimListener = null;
        userListener = null;
        for (ListenerRegistration listener : ownerClaimListeners.values()) listener.remove();
        ownerClaimListeners.clear();
        claimSources.clear();
        appContext = null;
        syncedUid = "";
        syncedAdmin = false;
        changeCallback = null;
        errorCallback = null;
    }

    public static void deleteItem(Context context, String itemId) {
        String uid = currentUid();
        if (uid.isEmpty()) return;
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        db.collection("claims").whereEqualTo("itemId", itemId).whereEqualTo("ownerUid", uid)
                .get().addOnSuccessListener(snapshot -> deleteClaimPage(db, itemId, snapshot.getDocuments(), 0))
                .addOnFailureListener(error -> reportFailure("The post could not be removed from the server", error));
    }

    private static void deleteClaimPage(FirebaseFirestore db, String itemId,
                                        List<DocumentSnapshot> documents, int offset) {
        WriteBatch batch = db.batch();
        int end = Math.min(offset + 450, documents.size());
        for (int i = offset; i < end; i++) batch.delete(documents.get(i).getReference());
        boolean finalPage = end >= documents.size();
        if (finalPage) batch.delete(db.collection("items").document(itemId));
        batch.commit().addOnSuccessListener(ignored -> {
            if (!finalPage) deleteClaimPage(db, itemId, documents, end);
        }).addOnFailureListener(error -> reportFailure("The post could not be removed from the server", error));
    }

    private static void updateOwnerClaimListeners(FirebaseFirestore db, ArrayList<CampusItem> items) {
        Set<String> wanted = new HashSet<>();
        for (CampusItem item : items) {
            if (!syncedUid.equals(item.ownerUid)) continue;
            String key = "owner:" + item.id;
            wanted.add(key);
            if (!ownerClaimListeners.containsKey(key)) {
                ownerClaimListeners.put(key, listenForClaims(key, db.collection("claims")
                        .whereEqualTo("itemId", item.id).whereEqualTo("ownerUid", syncedUid)));
            }
        }
        ArrayList<String> noLongerOwned = new ArrayList<>();
        for (String key : ownerClaimListeners.keySet()) if (!wanted.contains(key)) noLongerOwned.add(key);
        for (String key : noLongerOwned) {
            ownerClaimListeners.remove(key).remove();
            claimSources.remove(key);
        }
        publishClaims();
    }

    private static ListenerRegistration listenForClaims(String source,
                                                         Query query) {
        ListenerRegistration registration = query.addSnapshotListener((snapshot, error) -> {
            if (error != null) { reportFailure("Claim messages could not be loaded", error); return; }
            if (snapshot == null) return;
            Map<String, CampusClaim> result = new HashMap<>();
            for (DocumentSnapshot document : snapshot.getDocuments()) {
                Map<String, Object> data = document.getData();
                if (data != null) result.put(document.getId(), CampusClaim.fromMap(document.getId(), data));
            }
            claimSources.put(source, result);
            publishClaims();
            notifyChanged();
        });
        if ("claimant".equals(source)) myClaimListener = registration;
        if ("admin".equals(source)) allClaimListener = registration;
        return registration;
    }

    private static void publishClaims() {
        if (appContext == null) return;
        Map<String, CampusClaim> merged = new HashMap<>();
        for (Map<String, CampusClaim> source : claimSources.values()) merged.putAll(source);
        ArrayList<CampusClaim> claims = new ArrayList<>(merged.values());
        claims.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));
        CampusStore.replaceRemoteClaims(appContext, claims);
    }

    private static void notifyChanged() {
        if (changeCallback != null) changeCallback.run();
    }

    private static void reportFailure(String label, Exception error) {
        Log.w(TAG, label, error);
        if (errorCallback != null) errorCallback.onError(label + ". Check your internet connection and Firebase setup.");
    }
}
