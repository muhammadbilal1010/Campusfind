package com.campusfind;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Log;
import android.util.Base64;
import android.widget.ImageView;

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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
    private static final int MAX_FIRESTORE_PHOTO_BYTES = 450_000;
    private static final int MAX_PHOTO_SIDE = 1280;
    private static final ExecutorService photoExecutor = Executors.newFixedThreadPool(2);
    private static final Set<String> photoUploadsInFlight = Collections.synchronizedSet(new HashSet<>());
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
        if (isDevicePhoto(item.imageUri)) {
            if (!photoUploadsInFlight.add(item.id)) return;
            String localUri = item.imageUri;
            FirebaseFirestore.getInstance().collection("items").document(item.id).set(item.toMap())
                    .addOnSuccessListener(ignored -> uploadItemPhoto(context.getApplicationContext(), item,
                            Uri.parse(localUri), onSaved))
                    .addOnFailureListener(error -> {
                        photoUploadsInFlight.remove(item.id);
                        reportFailure("Report could not be synced", error);
                    });
            return;
        }
        FirebaseFirestore.getInstance().collection("items").document(item.id).set(item.toMap())
                .addOnSuccessListener(ignored -> { if (onSaved != null) onSaved.run(); })
                .addOnFailureListener(error -> reportFailure("Report could not be synced", error));
    }

    private static boolean isDevicePhoto(String value) {
        return value != null && (value.startsWith("content://") || value.startsWith("file://"));
    }

    private static void uploadItemPhoto(Context context, CampusItem item, Uri source, Runnable onSaved) {
        photoExecutor.execute(() -> {
            byte[] jpeg;
            try {
                jpeg = compressPhoto(context, source);
            } catch (IOException | OutOfMemoryError error) {
                photoUploadsInFlight.remove(item.id);
                reportFailure("Photo could not be prepared", error instanceof Exception
                        ? (Exception) error : new IOException("The selected image is too large to process."));
                return;
            }

            Map<String, Object> photo = new HashMap<>();
            photo.put("ownerUid", item.ownerUid);
            photo.put("contentType", "image/jpeg");
            photo.put("imageBase64", Base64.encodeToString(jpeg, Base64.NO_WRAP));
            photo.put("updatedAt", System.currentTimeMillis());
            FirebaseFirestore db = FirebaseFirestore.getInstance();
            db.collection("items").document(item.id).collection("photos").document("main").set(photo)
                    .addOnSuccessListener(ignored -> {
                        item.imageUri = CampusItem.FIRESTORE_PHOTO_MARKER;
                        CampusStore.updateItemImageReference(context, item.id, item.imageUri);
                        db.collection("items").document(item.id).set(item.toMap())
                                .addOnSuccessListener(saved -> {
                                    photoUploadsInFlight.remove(item.id);
                                    if (onSaved != null) onSaved.run();
                                })
                                .addOnFailureListener(error -> {
                                    photoUploadsInFlight.remove(item.id);
                                    reportFailure("Report photo was saved but the report could not be updated", error);
                                });
                    })
                    .addOnFailureListener(error -> {
                        photoUploadsInFlight.remove(item.id);
                        reportFailure("Photo could not be saved to Firestore", error);
                    });
        });
    }

    private static byte[] compressPhoto(Context context, Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("The selected image could not be opened.");
            BitmapFactory.decodeStream(input, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("The selected file is not a readable image.");

        int sample = 1;
        while (bounds.outWidth / sample > MAX_PHOTO_SIDE * 2 || bounds.outHeight / sample > MAX_PHOTO_SIDE * 2) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap bitmap;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("The selected image could not be opened.");
            bitmap = BitmapFactory.decodeStream(input, null, options);
        }
        if (bitmap == null) throw new IOException("The selected file is not a readable image.");

        try {
            while (true) {
                for (int quality = 82; quality >= 52; quality -= 10) {
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output);
                    if (output.size() <= MAX_FIRESTORE_PHOTO_BYTES) return output.toByteArray();
                }
                int width = Math.max(1, (int) (bitmap.getWidth() * 0.75f));
                int height = Math.max(1, (int) (bitmap.getHeight() * 0.75f));
                if (width < 160 || height < 160) throw new IOException("The selected image is too large to store safely.");
                Bitmap smaller = Bitmap.createScaledBitmap(bitmap, width, height, true);
                if (smaller != bitmap) bitmap.recycle();
                bitmap = smaller;
            }
        } finally {
            if (!bitmap.isRecycled()) bitmap.recycle();
        }
    }

    public static void loadItemPhoto(CampusItem item, ImageView target) {
        if (item == null || target == null || item.imageUri == null) return;
        String reference = item.imageUri;
        String tag = item.id + "|" + reference;
        target.setTag(tag);
        if (reference.startsWith("firestore://")) {
            FirebaseFirestore.getInstance().collection("items").document(item.id)
                    .collection("photos").document("main").get()
                    .addOnSuccessListener(document -> {
                        String encoded = document.getString("imageBase64");
                        if (encoded == null || encoded.isEmpty()) return;
                        photoExecutor.execute(() -> {
                            try {
                                byte[] bytes = Base64.decode(encoded, Base64.NO_WRAP);
                                Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                                showLoadedPhoto(target, tag, bitmap);
                            } catch (IllegalArgumentException error) {
                                Log.w(TAG, "Stored photo data was invalid", error);
                            }
                        });
                    })
                    .addOnFailureListener(error -> Log.w(TAG, "Photo could not be loaded", error));
        } else if (reference.startsWith("https://")) {
            photoExecutor.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(reference).openConnection();
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(15000);
                    connection.setInstanceFollowRedirects(true);
                    Bitmap bitmap;
                    try (InputStream input = connection.getInputStream()) {
                        bitmap = BitmapFactory.decodeStream(input);
                    }
                    showLoadedPhoto(target, tag, bitmap);
                } catch (IOException error) {
                    Log.w(TAG, "Remote photo could not be loaded", error);
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }
    }

    private static void showLoadedPhoto(ImageView target, String tag, Bitmap bitmap) {
        if (bitmap == null) return;
        target.post(() -> {
            if (tag.equals(target.getTag())) target.setImageBitmap(bitmap);
            else bitmap.recycle();
        });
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
            if (snapshot.isEmpty() && snapshot.getMetadata().isFromCache()) return;
            ArrayList<CampusItem> items = new ArrayList<>();
            for (DocumentSnapshot document : snapshot.getDocuments()) {
                Map<String, Object> data = document.getData();
                if (data != null) items.add(CampusItem.fromMap(document.getId(), data));
            }
            CampusStore.replaceRemoteItems(appContext, items);
            for (CampusItem cached : CampusStore.items(appContext)) {
                if (syncedUid.equals(cached.ownerUid) && isDevicePhoto(cached.imageUri)) saveItem(appContext, cached);
            }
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
        if (finalPage) {
            com.google.firebase.firestore.DocumentReference item = db.collection("items").document(itemId);
            batch.delete(item.collection("photos").document("main"));
            batch.delete(item);
        }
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
