package com.campusfind;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends Activity {
    // Shared CampusFind UI palette: keep colors centralized for consistent styling.
    private static final int C_INK = Color.rgb(23, 32, 28);
    private static final int C_INK_SOFT = Color.rgb(102, 112, 106);
    private static final int C_PAPER = Color.rgb(247, 248, 247);
    private static final int C_SURFACE = Color.WHITE;
    private static final int C_LINE = Color.rgb(227, 232, 229);
    private static final int C_SAGE = Color.rgb(230, 242, 237);
    private static final int C_SAGE_DARK = Color.rgb(11, 107, 79);
    private static final int C_CLAY = Color.rgb(185, 28, 28);
    private static final int C_CLAY_LIGHT = Color.rgb(254, 242, 242);
    private static final int C_GOLD = Color.rgb(180, 83, 9);
    private static final int C_MUTED = Color.rgb(154, 163, 157);
    private static final int C_FOUND = Color.rgb(21, 128, 61);
    private static final int C_FOUND_LIGHT = Color.rgb(240, 253, 244);
    private static final int C_PENDING_LIGHT = Color.rgb(255, 251, 235);
    private static final int C_CLOSED = Color.rgb(71, 85, 105);
    private static final int C_CLOSED_LIGHT = Color.rgb(241, 245, 249);
    private static final int C_WHITE = Color.WHITE;

    private LinearLayout root;
    private LinearLayout page;
    private ScrollView pageScroll;
    private LinearLayout inboxMessageList;
    private String activeTab = "home";
    private String browseQuery = "";
    private String categoryFilter = "Everything";
    private String typeFilter = "All";
    private CampusItem selectedItem;
    private Uri reportPhoto;
    private TextView photoLabel;
    private String reportDate;
    private final ArrayDeque<ScreenState> screenHistory = new ArrayDeque<>();
    private ScreenState currentScreen;
    private boolean restoringScreen;
    private FirebaseAuth firebaseAuth;
    private FirebaseAuth.AuthStateListener authStateListener;
    private String boundUid = "";
    private String pendingRegistrationName = "";
    private String verificationUid = "";
    private String verificationEmail = "";
    private String verificationRefreshUid = "";
    private boolean firebaseAdmin;
    private boolean authModeSignup = true;
    private boolean firebaseErrorToastShown;
    private boolean verificationEmailSent;
    private boolean verificationEmailSending;

    private static final class ScreenState {
        final String route;
        final String argument;

        ScreenState(String route, String argument) {
            this.route = route;
            this.argument = argument == null ? "" : argument;
        }

        boolean samePage(ScreenState other) {
            return route.equals(other.route)
                    && (!(route.equals("detail") || route.equals("conversation") || route.equals("edit_report"))
                    || argument.equals(other.argument));
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBackPressed);
        }
        getWindow().setStatusBarColor(C_PAPER);
        getWindow().setNavigationBarColor(C_PAPER);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (!FirebaseCloud.isConfigured(this)) {
            showWelcome();
            return;
        }
        firebaseAuth = FirebaseCloud.auth();
        authStateListener = auth -> {
            FirebaseUser user = auth.getCurrentUser();
            if (user == null) {
                if (!boundUid.isEmpty()) {
                    FirebaseCloud.stopSync();
                    boundUid = "";
                    firebaseAdmin = false;
                    CampusStore.useAccount("");
                    resetScreenHistory();
                    showWelcome();
                } else if (currentScreen == null) {
                    showWelcome();
                }
            } else if (!user.isEmailVerified()) {
                FirebaseCloud.stopSync();
                boundUid = "";
                firebaseAdmin = false;
                CampusStore.useAccount("");
                requireEmailVerification(user);
            } else if (!user.getUid().equals(verificationRefreshUid)) {
                bindAuthenticatedUser(user);
            }
        };
        firebaseAuth.addAuthStateListener(authStateListener);
    }

    @Override protected void onDestroy() {
        if (firebaseAuth != null && authStateListener != null) firebaseAuth.removeAuthStateListener(authStateListener);
        FirebaseCloud.stopSync();
        super.onDestroy();
    }

    @Override @SuppressWarnings("deprecation") public void onBackPressed() {
        handleBackPressed();
    }

    private void handleBackPressed() {
        if (screenHistory.isEmpty()) {
            super.onBackPressed();
            return;
        }
        ScreenState previous = screenHistory.pop();
        restoringScreen = true;
        try {
            switch (previous.route) {
                case "welcome": showWelcome(); break;
                case "verify": showEmailVerification(); break;
                case "home": showHome(); break;
                case "browse": showBrowse(previous.argument); break;
                case "saved": showSaved(); break;
                case "profile": showProfile(); break;
                case "detail":
                    CampusItem item = findItem(previous.argument);
                    if (item == null) showHome(); else showDetail(item);
                    break;
                case "report": showReport(previous.argument); break;
                case "edit_report": showEditReport(previous.argument); break;
                case "my_reports": showMyReports(); break;
                case "my_claims": showMyClaims(); break;
                case "inbox": showInbox(); break;
                case "conversation": showConversation(previous.argument); break;
                case "owner_claims": showOwnerClaims(previous.argument); break;
                case "admin": showAdmin(); break;
                default: showHome(); break;
            }
        } finally {
            restoringScreen = false;
        }
    }

    private void navigateBack() {
        handleBackPressed();
    }

    private void enterScreen(String route, String argument) {
        ScreenState next = new ScreenState(route, argument);
        if (currentScreen != null && "conversation".equals(currentScreen.route)
                && (!"conversation".equals(next.route) || !currentScreen.argument.equals(next.argument))) {
            FirebaseCloud.stopConversation();
        }
        if (!restoringScreen && currentScreen != null && !currentScreen.samePage(next)) {
            screenHistory.push(currentScreen);
        }
        currentScreen = next;
    }

    private void resetScreenHistory() {
        screenHistory.clear();
        currentScreen = null;
    }

    private void startPage(boolean bottomNav, String navSelection) {
        activeTab = navSelection;
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(C_PAPER);
        root.setFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        ScrollView scroll = new ScrollView(this); pageScroll = scroll; scroll.setFillViewport(false); scroll.setClipToPadding(false);
        page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(12), dp(16), dp(16));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (bottomNav) root.addView(makeBottomNav(navSelection));
        setContentView(R.layout.activity_main);
        FrameLayout host=findViewById(R.id.screen_host);
        host.addView(root,new FrameLayout.LayoutParams(-1,-1));
        root.setAlpha(0f);
        root.animate().alpha(1f).setDuration(180).start();
    }

    private void showWelcome() {
        enterScreen("welcome", "");
        startPage(false, "");
        View spacer = new View(this); page.addView(spacer, new LinearLayout.LayoutParams(1, dp(12)));
        LinearLayout logo = row(); logo.setGravity(Gravity.CENTER_VERTICAL);
        logo.addView(new BrandMark(this), new LinearLayout.LayoutParams(dp(36), dp(36)));
        TextView brand = text("CampusFind", 16, C_INK, true);
        LinearLayout word = column(); word.setPadding(dp(8), 0, 0, 0); word.addView(brand); word.addView(text("Lost & found on campus", 11, C_INK_SOFT, false));
        logo.addView(word); page.addView(logo);
        TextView headline = text("Find what’s lost.\nReturn what’s found.", 20, C_INK, true);
        headline.setLineSpacing(dp(4), 1f);page.addView(headline,top(24));
        TextView intro = text("A simple campus board for reporting items and reconnecting them with their owners.", 14, C_INK_SOFT, false);
        intro.setLineSpacing(dp(4), 1f);page.addView(intro,top(8));

        LinearLayout form = panel(C_SURFACE, 8); form.setPadding(dp(16), dp(16), dp(16), dp(16)); page.addView(form,top(20));
        form.addView(text(authModeSignup ? "Create your account" : "Welcome back", 16, C_INK, true));
        form.addView(text(authModeSignup
                ? "Create an account to post and find items together."
                : "Sign in to see your campus board and messages.", 13, C_MUTED, false), top(4));
        EditText name = field("Your name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        if (authModeSignup) {
            form.addView(formLabel("YOUR NAME"),top(16));
            form.addView(name,top(8));
        }
        EditText email = field("University email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = field("Password (at least 6 characters)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(formLabel("EMAIL"),top(authModeSignup?16:12));
        form.addView(email,top(8));
        form.addView(formLabel("PASSWORD"),top(12));
        form.addView(password,top(8));
        TextView action = button(authModeSignup ? "Create account" : "Sign in", C_INK, C_WHITE);
        form.addView(action, top(15));
        action.setOnClickListener(v -> authenticate(name, email, password));

        if (!authModeSignup) {
            TextView reset = text("Forgot your password? Send a reset email", 12, C_SAGE_DARK, true);
            reset.setGravity(Gravity.CENTER);
            reset.setOnClickListener(v -> sendPasswordReset(email.getText().toString().trim()));
            form.addView(reset, top(13));
        }
        TextView toggle = text(authModeSignup ? "Already registered? Sign in" : "New to CampusFind? Create an account", 12, C_INK_SOFT, true);
        toggle.setGravity(Gravity.CENTER);
        toggle.setOnClickListener(v -> { authModeSignup = !authModeSignup; showWelcome(); });
        form.addView(toggle, top(15));

        String setupNote = FirebaseCloud.isConfigured(this)
                ? "Your account and campus reports sync through Firebase."
                : "Firebase setup needed: add app/google-services.json, enable Email/Password sign-in, and create a Firestore database.";
        TextView note = text(setupNote, 12, FirebaseCloud.isConfigured(this) ? C_INK_SOFT : C_CLAY, false);
        note.setGravity(Gravity.CENTER); note.setLineSpacing(dp(3), 1f); form.addView(note, top(14));
    }

    private void authenticate(EditText nameField, EditText emailField, EditText passwordField) {
        if (!FirebaseCloud.isConfigured(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Connect a Firebase project")
                    .setMessage("Add your Firebase app configuration at app/google-services.json, enable Email/Password in Authentication, and create a Firestore database. Then sync Gradle and try again.")
                    .setPositiveButton("OK", (dialog, which) -> { })
                    .show();
            return;
        }
        String email = emailField.getText().toString().trim().toLowerCase(Locale.ROOT);
        String password = passwordField.getText().toString();
        String name = authModeSignup ? nameField.getText().toString().trim() : "";
        if (!email.contains("@") || !email.contains(".")) {
            emailField.setError("Enter a valid email address."); return;
        }
        if (authModeSignup && name.length() < 2) {
            nameField.setError("Add your name."); return;
        }
        if (password.length() < 6) {
            passwordField.setError("Use at least 6 characters."); return;
        }

        pendingRegistrationName = authModeSignup ? name : "";
        if (authModeSignup) {
            FirebaseCloud.auth().createUserWithEmailAndPassword(email, password)
                    .addOnCompleteListener(this, task -> {
                        if (!task.isSuccessful()) { pendingRegistrationName = ""; showAuthError(task.getException()); return; }
                        FirebaseUser user = task.getResult().getUser();
                        if (user == null) { toast("Account created, but sign-in could not finish. Please sign in."); return; }
                        UserProfileChangeRequest profile = new UserProfileChangeRequest.Builder()
                                .setDisplayName(name).build();
                        user.updateProfile(profile).addOnCompleteListener(this, update -> {
                            CampusStore.useAccount(user.getUid());
                            CampusStore.saveProfile(this, name, email);
                            pendingRegistrationName = "";
                            requireEmailVerification(user);
                        });
                    });
        } else {
            FirebaseCloud.auth().signInWithEmailAndPassword(email, password)
                    .addOnCompleteListener(this, task -> {
                        if (!task.isSuccessful()) { showAuthError(task.getException()); return; }
                        FirebaseUser user = task.getResult().getUser();
                        if (user == null) { toast("Could not load your account. Please try again."); return; }
                        verificationRefreshUid = user.getUid();
                        user.reload().addOnCompleteListener(this, reload -> {
                            FirebaseUser refreshed = FirebaseCloud.auth().getCurrentUser();
                            if (refreshed == null) return;
                            if (reload.isSuccessful() && refreshed.isEmailVerified()) {
                                refreshed.getIdToken(true).addOnCompleteListener(this, token -> {
                                    if (token.isSuccessful()) {
                                        verificationRefreshUid = "";
                                        verificationUid = "";
                                        verificationEmailSent = false;
                                        bindAuthenticatedUser(refreshed);
                                        toast("Signed in successfully.");
                                    } else { verificationRefreshUid = ""; showAuthError(token.getException()); }
                                });
                            } else {
                                verificationRefreshUid = "";
                                requireEmailVerification(refreshed);
                            }
                        });
                    });
        }
    }

    private void sendPasswordReset(String email) {
        if (!FirebaseCloud.isConfigured(this)) {
            toast("Connect the Firebase project before requesting a reset email."); return;
        }
        if (email == null || !email.contains("@")) {
            toast("Enter your account email first."); return;
        }
        FirebaseCloud.auth().sendPasswordResetEmail(email.trim().toLowerCase(Locale.ROOT))
                .addOnSuccessListener(ignored -> toast("Password reset email sent."))
                .addOnFailureListener(this::showAuthError);
    }

    private void requireEmailVerification(FirebaseUser user) {
        if (user == null) return;
        if (!verificationUid.equals(user.getUid())) {
            verificationUid = user.getUid();
            verificationEmailSent = verificationSentRecently(user.getUid());
            verificationEmailSending = false;
        }
        verificationEmail = user.getEmail() == null ? "your email address" : user.getEmail();
        boundUid = "";
        firebaseAdmin = false;
        FirebaseCloud.stopSync();
        CampusStore.useAccount("");
        if (currentScreen == null || !"verify".equals(currentScreen.route)) {
            resetScreenHistory();
            showEmailVerification();
        }
        if (!verificationEmailSent && !verificationEmailSending) sendVerificationEmail(user);
    }

    private void sendVerificationEmail(FirebaseUser user) {
        if (user == null || verificationEmailSending) return;
        verificationEmailSending = true;
        user.sendEmailVerification().addOnCompleteListener(this, task -> {
            verificationEmailSending = false;
            if (task.isSuccessful()) {
                verificationEmailSent = true;
                getSharedPreferences("campusfind_verification_v1", MODE_PRIVATE).edit()
                        .putLong("sent_at_" + user.getUid(), System.currentTimeMillis()).apply();
                toast("Verification link sent to " + verificationEmail + ". Check your inbox and spam folder.");
                if (!isFinishing() && currentScreen != null && "verify".equals(currentScreen.route)) showEmailVerification();
            } else {
                toast("Could not send the verification email. Check your connection, then tap Resend.");
            }
        });
    }

    private boolean verificationSentRecently(String uid) {
        long lastSent = getSharedPreferences("campusfind_verification_v1", MODE_PRIVATE)
                .getLong("sent_at_" + uid, 0L);
        long elapsed = System.currentTimeMillis() - lastSent;
        return lastSent > 0 && elapsed >= 0 && elapsed < 15L * 60L * 1000L;
    }

    private void showEmailVerification() {
        FirebaseUser user = FirebaseCloud.isConfigured(this) ? FirebaseCloud.auth().getCurrentUser() : null;
        if (user == null) { showWelcome(); return; }
        enterScreen("verify", user.getEmail());
        startPage(false, "");
        View spacer = new View(this); page.addView(spacer, new LinearLayout.LayoutParams(1, dp(12)));
        LinearLayout logo = row(); logo.setGravity(Gravity.CENTER_VERTICAL);
        logo.addView(new BrandMark(this), new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout word = column(); word.setPadding(dp(11), 0, 0, 0);
        word.addView(text("CampusFind", 16, C_INK, true));
        word.addView(text("Lost & found on campus", 11, C_INK_SOFT, false));
        logo.addView(word); page.addView(logo);
        TextView headline = text("Check your inbox", 20, C_INK, true);page.addView(headline,top(24));
        TextView explanation = text("Verify " + verificationEmail + " before using CampusFind. Open the email link, then return here to continue.", 14, C_INK_SOFT, false);
        explanation.setLineSpacing(dp(4), 1f); page.addView(explanation, top(8));

        LinearLayout card = panel(C_SURFACE, 8); card.setPadding(dp(16), dp(16), dp(16), dp(16)); page.addView(card, top(20));
        String verificationStatus = verificationEmailSent ? "Link sent — check Inbox or Spam."
                : verificationEmailSending ? "Sending your verification link…" : "Need a link? Tap Resend below.";
        card.addView(text(verificationStatus, 14, C_INK, true));
        TextView check = button("I’ve verified my email", C_INK, C_WHITE); card.addView(check, top(14));
        check.setOnClickListener(v -> checkEmailVerification());
        TextView resend = button("Resend verification email", C_SURFACE, C_INK); card.addView(resend, top(8));
        resend.setOnClickListener(v -> {
            FirebaseUser current = FirebaseCloud.auth().getCurrentUser();
            if (current == null) { toast("Sign in again to resend the verification email."); return; }
            if (verificationEmailSending) { toast("The email is already being sent."); return; }
            verificationEmailSent = false;
            sendVerificationEmail(current);
        });
        TextView other = text("Use another account", 12, C_INK_SOFT, true); other.setGravity(Gravity.CENTER);
        card.addView(other, top(16));
        other.setOnClickListener(v -> {
            verificationUid = ""; verificationRefreshUid = "";
            verificationEmailSent = false; verificationEmailSending = false;
            FirebaseCloud.auth().signOut(); CampusStore.useAccount(""); resetScreenHistory(); showWelcome();
        });
    }

    private void checkEmailVerification() {
        FirebaseUser user = FirebaseCloud.auth().getCurrentUser();
        if (user == null) { toast("Sign in again to verify your account."); showWelcome(); return; }
        verificationRefreshUid = user.getUid();
        user.reload().addOnCompleteListener(this, reload -> {
            FirebaseUser refreshed = FirebaseCloud.auth().getCurrentUser();
            if (refreshed == null) { verificationRefreshUid = ""; showWelcome(); return; }
            if (!reload.isSuccessful() || !refreshed.isEmailVerified()) {
                verificationRefreshUid = "";
                toast("Your email is not verified yet. Open the link in your email, then try again.");
                return;
            }
            refreshed.getIdToken(true).addOnCompleteListener(this, token -> {
                verificationRefreshUid = "";
                if (!token.isSuccessful()) { showAuthError(token.getException()); return; }
                verificationUid = ""; verificationEmailSent = false;
                bindAuthenticatedUser(refreshed);
                toast("Email verified. Welcome to CampusFind.");
            });
        });
    }

    private void showAuthError(Exception exception) {
        String message = "Could not complete sign-in. Please try again.";
        if (exception instanceof FirebaseAuthException) {
            String code = ((FirebaseAuthException) exception).getErrorCode();
            switch (code) {
                case "ERROR_INVALID_EMAIL": message = "That email address is not valid."; break;
                case "ERROR_EMAIL_ALREADY_IN_USE": message = "An account already uses this email. Sign in instead."; break;
                case "ERROR_WEAK_PASSWORD": message = "Choose a stronger password with at least 6 characters."; break;
                case "ERROR_USER_NOT_FOUND": message = "No account was found for that email."; break;
                case "ERROR_WRONG_PASSWORD":
                case "ERROR_INVALID_CREDENTIAL": message = "That email and password do not match."; break;
                case "ERROR_NETWORK_REQUEST_FAILED": message = "Check your internet connection and try again."; break;
                default:
                    if (exception.getLocalizedMessage() != null) message = exception.getLocalizedMessage();
                    break;
            }
        } else if (exception != null && exception.getLocalizedMessage() != null) {
            message = exception.getLocalizedMessage();
        }
        toast(message);
    }

    private void bindAuthenticatedUser(FirebaseUser user) {
        if (user == null || user.getUid().equals(boundUid)) return;
        FirebaseCloud.stopSync();
        boundUid = user.getUid();
        firebaseAdmin = false;
        firebaseErrorToastShown = false;
        CampusStore.useAccount(boundUid);
        String email = user.getEmail() == null ? "" : user.getEmail().toLowerCase(Locale.ROOT);
        String name = !pendingRegistrationName.isEmpty() ? pendingRegistrationName : user.getDisplayName();
        if (name == null) name = "";
        CampusStore.saveProfile(this, name, email);
        CampusStore.migrateLegacyReports(this, boundUid, email);
        if (!name.isEmpty()) FirebaseCloud.saveProfile(this, boundUid, name, email);
        resetScreenHistory();
        showHome();
        startFirebaseSync(boundUid, false);

        final String sessionUid = boundUid;
        FirebaseCloud.loadProfile(this, sessionUid, storedName -> runOnUiThread(() -> {
            if (!sessionUid.equals(boundUid)) return;
            String bestName = storedName;
            if (bestName == null || bestName.trim().isEmpty()) bestName = user.getDisplayName();
            if (bestName == null || bestName.trim().isEmpty()) bestName = email.contains("@") ? email.substring(0, email.indexOf('@')) : "Campus member";
            CampusStore.saveProfile(this, bestName, email);
            FirebaseCloud.saveProfile(this, sessionUid, bestName, email);
            refreshCurrentScreen();
        }));

        user.getIdToken(false).addOnSuccessListener(token -> {
            boolean admin = Boolean.TRUE.equals(token.getClaims().get("admin"));
            if (!sessionUid.equals(boundUid) || firebaseAdmin == admin) return;
            firebaseAdmin = admin;
            startFirebaseSync(sessionUid, admin);
            refreshCurrentScreen();
        });
    }

    private void startFirebaseSync(String uid, boolean admin) {
        FirebaseCloud.startSync(this, uid, admin,
                () -> runOnUiThread(this::refreshCurrentScreen),
                message -> runOnUiThread(() -> {
                    if (!firebaseErrorToastShown && !isFinishing()) {
                        firebaseErrorToastShown = true;
                        toast(message);
                    }
                }));
    }

    private void refreshCurrentScreen() {
        if (currentScreen == null || "welcome".equals(currentScreen.route) || "report".equals(currentScreen.route)
                || "edit_report".equals(currentScreen.route)
                || "conversation".equals(currentScreen.route)) return;
        ScreenState current = currentScreen;
        switch (current.route) {
            case "home": showHome(); break;
            case "browse": showBrowse(current.argument); break;
            case "saved": showSaved(); break;
            case "profile": showProfile(); break;
            case "detail":
                CampusItem item = findItem(current.argument);
                if (item == null) showHome(); else showDetail(item);
                break;
            case "my_reports": showMyReports(); break;
            case "my_claims": showMyClaims(); break;
            case "inbox": showInbox(); break;
            case "owner_claims": showOwnerClaims(current.argument); break;
            case "admin": showAdmin(); break;
            default: showHome(); break;
        }
    }

    private void showHome() {
        enterScreen("home", "");
        startPage(true, "home");
        addMasthead("home");
        LinearLayout search = searchBar("Search items, places, or clues");
        LinearLayout.LayoutParams sp = top(12); page.addView(search, sp);
        search.setOnClickListener(v -> showBrowse(""));

        LinearLayout actionRow = row(); actionRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView reportLost = button("I lost something", C_INK, C_WHITE);
        TextView reportFound = button("I found something", C_SURFACE, C_INK);
        actionRow.addView(reportLost, new LinearLayout.LayoutParams(0, dp(52), 1));
        View gap = new View(this); actionRow.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
        actionRow.addView(reportFound, new LinearLayout.LayoutParams(0, dp(52), 1));
        page.addView(actionRow, top(12));
        reportLost.setOnClickListener(v -> showReport("LOST")); reportFound.setOnClickListener(v -> showReport("FOUND"));

        TextView categoryLabel = text("Browse categories", 16, C_INK, true);
        page.addView(categoryLabel, top(20));
        addCategoryChips();
        ArrayList<CampusItem> items = activeItems(CampusStore.items(this));

        sectionHeader("Recently posted", "See all", () -> showBrowse(""));
        if (items.isEmpty()) {
            emptyState("A fresh campus board", "There are no lost or found reports yet. Add the first post to help someone find their way back to it.");
            TextView firstPost = button("Post an item", C_INK, C_WHITE);
            page.addView(firstPost, top(9));
            firstPost.setOnClickListener(v -> showReport("LOST"));
        } else {
            addItemGrid(page, items, 6);
        }
    }

    private void showBrowse(String query) {
        enterScreen("browse", query);
        browseQuery = query;
        startPage(true, "search"); addMasthead("search");
        TextView heading = text("Find an item", 20, C_INK, true); page.addView(heading, top(12));
        TextView desc = text("Search by the item, the place, or one small detail.", 13, C_INK_SOFT, false); page.addView(desc, top(4));
        LinearLayout inputRow = row(); inputRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText search = field("Try “blue bottle” or “library”", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        search.setText(query); inputRow.addView(search, new LinearLayout.LayoutParams(0, dp(52), 1));
        TextView go = button("Search", C_INK, C_WHITE); LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(80), dp(52)); gp.leftMargin = dp(8); inputRow.addView(go, gp);
        page.addView(inputRow, top(17));
        TextView catLabel = text("Categories", 16, C_INK, true); page.addView(catLabel, top(20));
        addCategoryChips();
        LinearLayout typeRow = row(); typeRow.setGravity(Gravity.CENTER_VERTICAL);
        for (String t : new String[]{"All", "Lost", "Found"}) {
            TextView chip = chip(t, typeFilter.equals(t), false); LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, dp(48)); cp.rightMargin = dp(8); typeRow.addView(chip, cp);
            chip.setOnClickListener(v -> { typeFilter = t; showBrowse(search.getText().toString().trim()); });
        }
        page.addView(typeRow, top(14));
        TextView resultsLabel = text("Open reports", 16, C_INK, true); page.addView(resultsLabel, top(20));
        LinearLayout results = column(); page.addView(results, top(5));
        go.setOnClickListener(v -> { browseQuery = search.getText().toString().trim(); showBrowse(browseQuery); });
        search.setOnEditorActionListener((v, action, event) -> { if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE) { go.performClick(); return true; } return false; });
        showBrowseResults(results, query);
    }

    private void showBrowseResults(LinearLayout results, String query) {
        results.removeAllViews();
        ArrayList<CampusItem> items = sortedItems(CampusStore.items(this));
        String q = query.toLowerCase(Locale.ROOT).trim(); ArrayList<CampusItem> visible = new ArrayList<>();
        for (CampusItem item : items) {
            if (!"OPEN".equals(item.status) && !"CLAIM_PENDING".equals(item.status)) continue;
            if (!typeFilter.equals("All") && !item.type.equalsIgnoreCase(typeFilter)) continue;
            if (!categoryFilter.equals("Everything") && !item.category.equals(categoryFilter)) continue;
            String searchable = (item.title + " " + item.category + " " + item.description + " " + item.location).toLowerCase(Locale.ROOT);
            boolean queryMatches=true;
            if (!q.isEmpty()) for(String token:q.split("\\s+")) if(!searchable.contains(token)){queryMatches=false;break;}
            if(!queryMatches)continue;
            visible.add(item);
        }
        if (visible.isEmpty()) {
            results.addView(emptyStateView("Nothing here yet", "Try a broader search or clear one of the filters."),top(8));
        } else {
            addItemGrid(results, visible, visible.size());
        }
    }

    private void showSaved() {
        enterScreen("saved", "");
        startPage(true, "saved"); addMasthead("saved");
        TextView title = text("Saved reports", 20, C_INK, true); page.addView(title, top(12));
        Set<String> ids = CampusStore.savedIds(this); ArrayList<CampusItem> saved = new ArrayList<>();
        for (CampusItem item : activeItems(CampusStore.items(this))) if (ids.contains(item.id)) saved.add(item);
        if (saved.isEmpty()) emptyState("No saved reports", "Tap the bookmark on a report to keep it here.");
        else addItemGrid(page, saved, saved.size());
    }

    private void showDetail(CampusItem item) {
        enterScreen("detail", item.id);
        selectedItem = item;
        startPage(false, ""); addBackMasthead("Report details", this::navigateBack);
        FrameLayout photoFrame=new FrameLayout(this);
        photoFrame.setBackground(shape(C_CLOSED_LIGHT,8));
        ImageView photo=new ImageView(this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setContentDescription("Photo of "+item.title);
        photoFrame.addView(photo,new FrameLayout.LayoutParams(-1,-1));
        if (!item.imageUri.isEmpty()) {
            if (item.imageUri.startsWith("firestore://") || item.imageUri.startsWith("https://")) FirebaseCloud.loadItemPhoto(item,photo);
            else { try { photo.setImageURI(Uri.parse(item.imageUri)); } catch (Exception ignored) { } }
        } else {
            photoFrame.addView(new IconView(this,iconFor(item.category),C_CLOSED),
                    new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.CENTER));
        }
        TextView typeBadge=statusBadge(item.type);
        FrameLayout.LayoutParams badgeParams=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT);
        badgeParams.setMargins(dp(12),dp(12),dp(12),dp(12));photoFrame.addView(typeBadge,badgeParams);
        LinearLayout.LayoutParams photoParams=top(12);photoParams.height=dp(236);page.addView(photoFrame,photoParams);

        LinearLayout tags=row();tags.setGravity(Gravity.CENTER_VERTICAL);page.addView(tags,top(12));
        tags.addView(text(item.category,12,C_INK_SOFT,true));
        View tagSpacer=new View(this);tags.addView(tagSpacer,new LinearLayout.LayoutParams(0,1,1));
        tags.addView(text(item.date,12,C_INK_SOFT,false));
        if(!"OPEN".equals(item.status))page.addView(statusBadge(statusLabel(item.status)),top(8));
        TextView title=text(item.title,20,C_INK,true);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);page.addView(title,top(8));

        LinearLayout info=panel(C_SURFACE,8);info.setPadding(dp(12),dp(12),dp(12),dp(12));page.addView(info,top(12));
        info.addView(infoLine("pin","Last seen around",item.location));
        View div=new View(this);div.setBackgroundColor(C_LINE);LinearLayout.LayoutParams divp=top(8);divp.height=dp(1);divp.bottomMargin=dp(8);info.addView(div,divp);
        info.addView(infoLine("clock","Posted by",item.ownerName));
        page.addView(text("About this item",16,C_INK,true),top(16));
        TextView description=text(item.description.isEmpty()?"No extra details were added.":item.description,14,C_INK_SOFT,false);
        description.setLineSpacing(dp(4),1f);page.addView(description,top(8));

        if (item.type.equals("LOST")) {
            List<CampusItem> matches = possibleMatches(item);
            if (!matches.isEmpty()) {
                TextView matchTitle = text("Possible matches", 16, C_INK, true); page.addView(matchTitle, top(20));
                page.addView(text("Similar details and campus locations.", 12, C_INK_SOFT, false), top(4));
                int n = Math.min(2, matches.size()); for (int i=0;i<n;i++) page.addView(itemCard(matches.get(i)), top(8));
            }
        }
        LinearLayout actions = row(); actions.setGravity(Gravity.CENTER_VERTICAL);
        boolean owner = isOwner(item);
        if (!owner && "OPEN".equals(item.status)) {
            String action = item.type.equals("FOUND") ? "This might be mine" : "I found this item";
            TextView claim = button(action, C_INK, C_WHITE); actions.addView(claim, new LinearLayout.LayoutParams(0, dp(52), 1)); claim.setOnClickListener(v -> claimItem(item));
        } else if (owner) {
            TextView own = button("Update my report", C_INK, C_WHITE); actions.addView(own, new LinearLayout.LayoutParams(0, dp(52), 1)); own.setOnClickListener(v -> showEditReport(item.id));
        } else {
            TextView state = button(statusLabel(item.status), C_SURFACE, C_INK); actions.addView(state, new LinearLayout.LayoutParams(0, dp(52), 1));
        }
        TextView save = button(CampusStore.savedIds(this).contains(item.id) ? "Saved" : "Save", C_SURFACE, C_INK);
        LinearLayout.LayoutParams sv = new LinearLayout.LayoutParams(dp(88), dp(52)); sv.leftMargin = dp(8); actions.addView(save, sv);
        save.setOnClickListener(v -> { CampusStore.toggleSaved(this, item.id); showDetail(item); });
        if (owner && "OPEN".equals(item.status)) {
            int pendingClaims = countPendingClaims(item.id);
            if (pendingClaims > 0) {
                TextView review = button("Review " + pendingClaims + (pendingClaims == 1 ? " claim" : " claims"), C_SAGE, C_INK);
                page.addView(review, top(13));
                review.setOnClickListener(v -> showOwnerClaims(item.id));
                page.addView(text(item.type.equals("FOUND")
                        ? "Read each private clue and choose who should receive the item."
                        : "Read each private message and choose who found your item.", 12, C_MUTED, false), top(6));
            }
        }
        if (owner) {
            TextView remove = button("Remove my post", C_CLAY_LIGHT, C_CLAY);
            page.addView(remove, top(13));
            remove.setOnClickListener(v -> confirmRemovePost(item, this::returnAfterRemovingPost));
        }
        String privacyCopy = item.type.equals("FOUND")
                ? "Your details stay private. Share one specific clue so the finder can help verify ownership."
                : "Your details stay private. A finder can message you through this report to arrange a return.";
        TextView privacy = text(privacyCopy, 11, C_MUTED, false);
        privacy.setGravity(Gravity.CENTER); privacy.setLineSpacing(dp(3), 1f); page.addView(privacy, top(14));
        View divider=new View(this);divider.setBackgroundColor(C_LINE);root.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        LinearLayout dock=column();dock.setBackgroundColor(C_SURFACE);dock.setPadding(dp(16),dp(8),dp(16),dp(8));
        dock.addView(actions,new LinearLayout.LayoutParams(-1,-2));root.addView(dock,new LinearLayout.LayoutParams(-1,-2));
    }

    private void showReport(String initialType) {
        showReport(initialType, null);
    }

    private void showEditReport(String itemId) {
        CampusItem item = findItem(itemId);
        if (item == null || !isOwner(item)) {
            toast("Only the person who posted this report can update it.");
            navigateBack();
            return;
        }
        showReport(item.type, item);
    }

    private void showReport(String initialType, CampusItem editingItem) {
        boolean editing = editingItem != null;
        enterScreen(editing ? "edit_report" : "report", editing ? editingItem.id : initialType);
        reportPhoto = null;
        reportDate = editing ? editingItem.date : CampusStore.today();
        startPage(false, ""); addBackMasthead(editing ? "Update report" : "New report", this::navigateBack);
        TextView heading=text(editing?"Update your report":"Create a report",20,C_INK,true);page.addView(heading,top(12));
        TextView note = text("Add a few details to help the right person find it.", 14, C_INK_SOFT, false); page.addView(note, top(4));

        photoLabel = button(editing && !editingItem.imageUri.isEmpty()
                ? "Photo attached · Choose another" : "＋   Add a photo (optional)", C_SURFACE, C_INK);
        page.addView(photoLabel,top(12));photoLabel.setOnClickListener(v->choosePhoto());

        final String[] reportType = {initialType};
        LinearLayout toggle = panel(C_SURFACE, 8); toggle.setPadding(dp(4), dp(4), dp(4), dp(4)); LinearLayout.LayoutParams tglp = top(16); page.addView(toggle, tglp);
        TextView lostTab = text("I lost something", 14, C_INK, true); lostTab.setGravity(Gravity.CENTER);
        TextView foundTab = text("I found something", 14, C_INK, true); foundTab.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(48), 1); toggle.addView(lostTab, half); toggle.addView(foundTab, new LinearLayout.LayoutParams(0, dp(48), 1));
        Runnable updateToggle = () -> {
            boolean lost=reportType[0].equals("LOST"),found=reportType[0].equals("FOUND");
            lostTab.setBackground(shape(lost?C_CLAY_LIGHT:C_SURFACE,8));
            foundTab.setBackground(shape(found?C_FOUND_LIGHT:C_SURFACE,8));
            lostTab.setTextColor(lost?C_CLAY:C_INK_SOFT);foundTab.setTextColor(found?C_FOUND:C_INK_SOFT);
        };
        updateToggle.run(); lostTab.setOnClickListener(v -> { reportType[0]="LOST"; updateToggle.run(); });
        foundTab.setOnClickListener(v -> { reportType[0]="FOUND"; updateToggle.run(); });

        EditText title = field("What are we looking for?", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (editing) title.setText(editingItem.title);
        page.addView(formLabel("ITEM NAME"), top(16)); page.addView(title, top(8));
        page.addView(formLabel("CATEGORY"), top(16));
        final String[] category = {editing ? editingItem.category : "Electronics"};
        HorizontalScrollView catScroll = new HorizontalScrollView(this); catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout categories = row(); categories.setGravity(Gravity.CENTER_VERTICAL); catScroll.addView(categories);
        final ArrayList<TextView> catButtons = new ArrayList<>();
        String[] choices = {"Campus ID", "Electronics", "Keys", "Wallets", "Bags", "Books & notes", "Bottles", "Accessories", "Other"};
        for (String c : choices) {
            TextView chip = chip(c, c.equals(category[0]), false); LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, dp(48)); cp.rightMargin=dp(8); cp.bottomMargin=dp(8); categories.addView(chip, cp); catButtons.add(chip);
            chip.setOnClickListener(v -> { category[0] = c; for(int i=0;i<choices.length;i++) styleChip(catButtons.get(i), choices[i].equals(c), false); });
        }
        page.addView(catScroll, top(8));

        EditText location = field("Building, room, or campus landmark", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (editing) location.setText(editingItem.location);
        page.addView(formLabel("WHERE WAS IT?"), top(16)); page.addView(location, top(8));
        TextView date = button("When?     " + reportDate, C_SURFACE, C_INK); date.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT); date.setPadding(dp(12),0,dp(12),0);
        page.addView(formLabel("DATE"), top(16)); page.addView(date, top(8)); date.setOnClickListener(v -> pickDate(date));
        EditText description = field("Color, brand, a nearby landmark — anything that helps.", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        if (editing) description.setText(editingItem.description);
        description.setGravity(Gravity.TOP | Gravity.LEFT); description.setMinLines(3); description.setMaxLines(5);
        page.addView(formLabel("DESCRIPTION"), top(16)); page.addView(description, top(8));
        TextView privacy = text("If it’s a found item, leave one identifying feature out of the public description. The owner can share it privately in a claim.", 11, C_MUTED, false);
        privacy.setLineSpacing(dp(3), 1f); page.addView(privacy, top(12));
        TextView submit = button(editing ? "Save changes" : "Post report", C_INK, C_WHITE);
        submit.setOnClickListener(v -> {
            String name = title.getText().toString().trim(), place = location.getText().toString().trim();
            if (name.length()<3 || place.length()<2) { toast("Add an item name and a campus location first."); return; }
            CampusItem item = editing ? editingItem : new CampusItem();
            if (!editing) {
                item.id="item-"+UUID.randomUUID(); item.ownerName=CampusStore.profileName(this);
                item.ownerEmail=CampusStore.profileEmail(this); item.ownerUid=FirebaseCloud.currentUid();
                item.status="OPEN"; item.createdAt=System.currentTimeMillis();
            }
            item.type=reportType[0];
            item.title=name; item.category=category[0]; item.location=place; item.date=reportDate;
            item.description=description.getText().toString().trim();
            if (reportPhoto != null) item.imageUri=reportPhoto.toString();
            boolean hasPhoto = reportPhoto != null;
            CampusStore.upsertItem(this, item, () -> runOnUiThread(() -> {
                if (!isFinishing()) toast(editing ? "Your report was updated."
                        : (hasPhoto ? "Your report and photo are on the campus board."
                        : "Your report is on the campus board."));
            }));
            if (editing) {
                toast("Saving your changes…");
                currentScreen = screenHistory.isEmpty() ? null : screenHistory.pop();
                showDetail(item);
            } else {
                toast(hasPhoto ? "Saving your report and photo…" : "Saving your report…");
                screenHistory.clear(); currentScreen = new ScreenState("home", ""); showDetail(item);
            }
        });
        View divider=new View(this);divider.setBackgroundColor(C_LINE);root.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        LinearLayout submitDock=column();submitDock.setBackgroundColor(C_SURFACE);submitDock.setPadding(dp(16),dp(8),dp(16),dp(8));
        submitDock.addView(submit,new LinearLayout.LayoutParams(-1,dp(52)));root.addView(submitDock,new LinearLayout.LayoutParams(-1,-2));
    }

    private void showProfile() {
        enterScreen("profile", "");
        startPage(true, "profile"); addMasthead("profile");
        TextView title = text("Your account",20,C_INK,true);page.addView(title,top(16));
        LinearLayout profile = panel(C_SURFACE, 8); profile.setPadding(dp(16), dp(16), dp(16), dp(16)); page.addView(profile,top(12));
        LinearLayout row = row(); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView initials = text(initials(CampusStore.profileName(this)), 16, C_SAGE_DARK, true); initials.setGravity(Gravity.CENTER);
        initials.setBackground(shape(C_SAGE, 40)); row.addView(initials, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout identity = column(); identity.setPadding(dp(12),0,0,0);
        identity.addView(text(CampusStore.profileName(this), 16, C_INK, true));
        TextView email=text(CampusStore.profileEmail(this),12,C_INK_SOFT,false);email.setSingleLine(true);email.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        identity.addView(email,top(4));
        row.addView(identity, new LinearLayout.LayoutParams(0,-2,1));
        profile.addView(row);
        LinearLayout accountActions=row();
        TextView signoutTop=button("Sign out",C_SURFACE,C_INK);LinearLayout.LayoutParams actionParams=new LinearLayout.LayoutParams(0,dp(52),1);actionParams.rightMargin=dp(8);accountActions.addView(signoutTop,actionParams);
        signoutTop.setOnClickListener(v->confirmSignOut());
        TextView edit=button("Edit profile",C_SURFACE,C_INK);accountActions.addView(edit,new LinearLayout.LayoutParams(0,dp(52),1));
        edit.setOnClickListener(v->editProfile());profile.addView(accountActions,top(12));

        int myReports=0, myClaims=0;
        for(CampusItem item:CampusStore.items(this)) if(isOwner(item)) myReports++;
        for(CampusClaim claim:CampusStore.claims(this)) if(isClaimant(claim)) myClaims++;
        LinearLayout stats=row(); page.addView(stats, top(12)); statTile(stats, String.valueOf(myReports), "my reports", C_SURFACE); View gap=new View(this); stats.addView(gap,new LinearLayout.LayoutParams(dp(8),1)); statTile(stats,String.valueOf(myClaims),"my claims",C_CLAY_LIGHT);

        TextView manage = sectionTitle("Your activity"); page.addView(manage, top(20));
        page.addView(menuRow("note", "My reports", "Update or close your campus posts", () -> showMyReports()), top(8));
        page.addView(menuRow("shield", "My claims", "See where your claim is up to", () -> showMyClaims()), top(8));
        if (isAdmin()) {
            TextView admin = sectionTitle("Community care"); page.addView(admin, top(20));
            page.addView(menuRow("check", "Admin review", "Handle claims and tidy the board", () -> showAdmin()), top(8));
        }
        TextView signout = button("Sign out of this device", C_SURFACE, C_CLAY); page.addView(signout, top(16));
        signout.setOnClickListener(v -> confirmSignOut());
        bottomNote();
    }

    private void showMyReports() {
        enterScreen("my_reports", "");
        startPage(false, ""); addBackMasthead("My reports", this::navigateBack);
        TextView title=text("Things you’ve posted",20,C_INK,true); page.addView(title,top(16));
        int count=0;
        for(CampusItem item:sortedItems(CampusStore.items(this))) if(isOwner(item)) {
            LinearLayout wrap=column(); wrap.addView(itemCard(item),top(10));
            TextView update=button("Update report",C_INK,C_WHITE); wrap.addView(update,top(6));
            update.setOnClickListener(v->showEditReport(item.id));
            if (countClaims(item.id) > 0) {
                int pendingClaims = countPendingClaims(item.id);
                TextView review=button(pendingClaims > 0 ? "Review " + pendingClaims + (pendingClaims == 1 ? " claim" : " claims") : "View claim decision",C_SAGE,C_INK);
                wrap.addView(review,top(6));
                review.setOnClickListener(v->showOwnerClaims(item.id));
            }
            if(!item.status.equals("RETURNED") && !item.status.equals("CLOSED")) {
                TextView close=button("Mark as returned / close",C_SAGE,C_INK); wrap.addView(close,top(6));
                close.setOnClickListener(v->{item.status="RETURNED"; CampusStore.upsertItem(this,item); toast("Report marked returned."); showMyReports();});
            }
            TextView remove=button("Remove post",C_CLAY_LIGHT,C_CLAY);wrap.addView(remove,top(6));
            remove.setOnClickListener(v->confirmRemovePost(item,()->showMyReports()));
            page.addView(wrap); count++;
        }
        if(count==0) emptyState("No reports yet", "When you post a lost or found item, it’ll show up here.");
    }

    private void showOwnerClaims(String itemId) {
        CampusItem item=findItem(itemId);
        if(item==null || !isOwner(item)) {
            toast("Only the person who posted this item can review its claims.");
            navigateBack();
            return;
        }
        enterScreen("owner_claims",item.id);
        startPage(false,""); addBackMasthead("Claim requests",this::navigateBack);
        TextView eyebrow=text(item.type.equals("FOUND") ? "Your found item" : "Your lost report",12,C_INK_SOFT,true);page.addView(eyebrow,top(16));
        TextView title=text(item.type.equals("FOUND") ? "Who says it’s theirs?" : "Who found your item?",20,C_INK,true); page.addView(title,top(4));
        page.addView(itemCard(item),top(14));
        page.addView(text("Messages from people claiming this item appear here. When you decide who should receive it, mark that claim as claimed and the post will leave public listings.",13,C_INK_SOFT,false),top(12));
        int count=0;
        for(CampusClaim claim:CampusStore.claims(this)) if(claim.itemId.equals(item.id)) {
            page.addView(ownerClaimCard(claim,item),top(10)); count++;
        }
        if(count==0) emptyState("No claims yet",item.type.equals("FOUND") ? "Messages from people who recognize this found item will appear here." : "Messages from people who found your lost item will appear here.");
    }

    private LinearLayout ownerClaimCard(CampusClaim claim,CampusItem item) {
        LinearLayout card=panel(C_SURFACE,18);card.setPadding(dp(15),dp(14),dp(15),dp(14));
        card.addView(text(claim.claimantName,17,C_INK,true));
        card.addView(statusBadge(claim.status.equals("VERIFIED")?"APPROVED":claim.status.equals("REJECTED")?"DECLINED":claim.status.equals("RETURNED")?"MARKED AS CLAIMED":"WAITING FOR YOUR DECISION"),top(8));
        card.addView(text(claim.claimantEmail,12,C_MUTED,false),top(8));
        card.addView(text("Message to you",10,C_SAGE_DARK,true),top(11));
        card.addView(text("“"+claim.message+"”",14,C_INK_SOFT,false),top(3));
        TextView conversation=button("Open inbox conversation",C_SAGE,C_INK);
        card.addView(conversation,top(11));
        conversation.setOnClickListener(v->showConversation(claim.id));
        if(("PENDING".equals(claim.status) && "OPEN".equals(item.status))
                || ("VERIFIED".equals(claim.status) && "VERIFIED".equals(item.status))) {
            LinearLayout actions=row();card.addView(actions,top(13));
            TextView claimed=button(item.type.equals("FOUND") ? "Mark as claimed" : "Mark as returned",C_INK,C_WHITE);actions.addView(claimed,new LinearLayout.LayoutParams(0,dp(52),1));
            claimed.setOnClickListener(v->markItemClaimed(item,claim));
            if("PENDING".equals(claim.status)) {
                TextView decline=button("Decline",C_CLAY_LIGHT,C_CLAY);LinearLayout.LayoutParams declineP=new LinearLayout.LayoutParams(dp(88),dp(52));declineP.leftMargin=dp(8);actions.addView(decline,declineP);
                decline.setOnClickListener(v->{updateClaimStatus(claim.id,"REJECTED");toast("Claim declined. The post stays open for other claimants.");showOwnerClaims(item.id);});
            }
        }
        return card;
    }

    private void showMyClaims() {
        enterScreen("my_claims", "");
        startPage(false, ""); addBackMasthead("My claims", this::navigateBack);
        TextView title=text("Claims in motion",20,C_INK,true); page.addView(title,top(16));
        int count=0;
        for(CampusClaim claim:CampusStore.claims(this)) if(isClaimant(claim)) {
            CampusItem item=findItem(claim.itemId); page.addView(claimCard(claim,item,false),top(10)); count++;
        }
        if(count==0) emptyState("No claims to track", "Message the poster of a lost or found report and your conversation will appear here.");
    }

    private void showInbox() {
        enterScreen("inbox", "");
        startPage(true, "inbox"); addMasthead("inbox");
        TextView title=text("Inbox",20,C_INK,true); page.addView(title,top(12));
        page.addView(text("Private conversations about your claims and reports.",14,C_INK_SOFT,false),top(4));
        ArrayList<CampusClaim> claims=CampusStore.claims(this);
        claims.sort((a,b)->Long.compare(b.createdAt,a.createdAt));
        int count=0;
        String uid=FirebaseCloud.currentUid();
        for(CampusClaim claim:claims) {
            boolean poster=claim.ownerUid.equals(uid);
            boolean claimant=claim.claimantUid.equals(uid);
            if(!poster&&!claimant) continue;
            CampusItem item=findItem(claim.itemId);
            String itemTitle=item==null?"Campus item":item.title;
            String other=poster?claim.claimantName:(item==null?"The poster":item.ownerName);
            LinearLayout card=panel(C_SURFACE,18);card.setPadding(dp(15),dp(14),dp(15),dp(14));
            LinearLayout heading=row();heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView name=text(other.isEmpty()?"Campus member":other,16,C_INK,true);
            heading.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            heading.addView(statusBadge(claimStatusLabel(claim.status)));
            card.addView(heading);
            card.addView(text(itemTitle,13,C_INK_SOFT,true),top(7));
            card.addView(text(claim.message,12,C_MUTED,false),top(4));
            TextView open=button("Open conversation",C_SAGE,C_INK);card.addView(open,top(11));
            open.setOnClickListener(v->showConversation(claim.id));
            card.setOnClickListener(v->showConversation(claim.id));
            page.addView(card,top(10));count++;
        }
        if(count==0) emptyState("Your inbox is quiet","When someone sends or receives a claim, you can message them here.");
    }

    private void showConversation(String claimId) {
        CampusClaim claim=findClaim(claimId);
        if(claim==null) { toast("This conversation is no longer available."); showInbox(); return; }
        String uid=FirebaseCloud.currentUid();
        boolean poster=claim.ownerUid.equals(uid);
        boolean claimant=claim.claimantUid.equals(uid);
        if(!poster&&!claimant) { toast("Only people on this claim can open its conversation."); showInbox(); return; }
        CampusItem item=findItem(claim.itemId);
        String itemTitle=item==null?"Campus item":item.title;
        String other=poster?claim.claimantName:(item==null?"The poster":item.ownerName);
        enterScreen("conversation",claim.id);
        startPage(false,"");addBackMasthead("Inbox",this::navigateBack);
        TextView title=text(itemTitle,20,C_INK,true);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);page.addView(title,top(12));
        page.addView(text((other.isEmpty()?"Campus member":other)+"  ·  "+(poster?"claimant":"poster"),13,C_INK_SOFT,false),top(4));
        page.addView(statusBadge(claimStatusLabel(claim.status)),top(9));
        page.addView(text("Keep one identifying detail private and use it to confirm ownership.",12,C_MUTED,false),top(10));

        boolean canMessage="PENDING".equals(claim.status)||"VERIFIED".equals(claim.status);
        if(poster&&canMessage) {
            TextView ask=button("Ask for proof",C_SURFACE,C_INK);page.addView(ask,top(12));
            ask.setOnClickListener(v->sendProofRequest(claim));
        }
        if(poster&&canMessage&&item!=null
                && ("OPEN".equals(item.status)||"VERIFIED".equals(item.status))) {
            TextView mark=button(item.type.equals("FOUND")?"Mark as claimed":"Mark as returned",C_INK,C_WHITE);
            page.addView(mark,top(8));mark.setOnClickListener(v->markItemClaimed(item,claim));
        }

        inboxMessageList=column();page.addView(inboxMessageList,top(14));
        if(!canMessage) page.addView(text("This claim is closed. You can still read the conversation.",12,C_MUTED,false),top(11));

        if(canMessage) addConversationComposer(claim,claimant);
        FirebaseCloud.listenConversation(claim.id,messages->runOnUiThread(()->{
            if(isFinishing()||currentScreen==null||!"conversation".equals(currentScreen.route)
                    ||!claim.id.equals(currentScreen.argument)||inboxMessageList==null)return;
            renderConversationMessages(inboxMessageList,messages);
            if(pageScroll!=null)pageScroll.post(()->pageScroll.fullScroll(View.FOCUS_DOWN));
        }));
    }

    private void addConversationComposer(CampusClaim claim,boolean claimant) {
        LinearLayout composer=column();composer.setPadding(dp(13),dp(10),dp(13),dp(10));
        composer.setBackground(shape(C_SURFACE,0));
        EditText draft=field(claimant?"Reply or describe proof privately…":"Write a message…",
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        draft.setMaxLines(4);composer.addView(draft);
        LinearLayout actions=row();actions.setGravity(Gravity.CENTER_VERTICAL);composer.addView(actions,top(8));
        if(claimant) {
            TextView proof=button("Send proof",C_SAGE,C_INK);actions.addView(proof,new LinearLayout.LayoutParams(0,dp(52),1));
            proof.setOnClickListener(v->sendConversationDraft(claim,draft,"PROOF"));
            TextView send=button("Send",C_INK,C_WHITE);LinearLayout.LayoutParams sendP=new LinearLayout.LayoutParams(dp(78),dp(52));sendP.leftMargin=dp(8);actions.addView(send,sendP);
            send.setOnClickListener(v->sendConversationDraft(claim,draft,"TEXT"));
        } else {
            TextView send=button("Send message",C_INK,C_WHITE);actions.addView(send,new LinearLayout.LayoutParams(-1,dp(52)));
            send.setOnClickListener(v->sendConversationDraft(claim,draft,"TEXT"));
        }
        root.addView(composer,new LinearLayout.LayoutParams(-1,-2));
    }

    private void sendConversationDraft(CampusClaim claim,EditText draft,String kind) {
        String body=draft.getText().toString().trim();
        if(body.isEmpty()) { draft.setError("Write a message first.");return; }
        FirebaseCloud.sendConversationMessage(this,claim,body,kind,()->runOnUiThread(()->{
            if(currentScreen!=null&&"conversation".equals(currentScreen.route)&&claim.id.equals(currentScreen.argument)) {
                draft.setText("");
                if(pageScroll!=null)pageScroll.post(()->pageScroll.fullScroll(View.FOCUS_DOWN));
            }
        }));
    }

    private void sendProofRequest(CampusClaim claim) {
        String request="Please tell me one private identifying detail about the item that wasn't included in the post. Keep sensitive ID numbers and passwords private.";
        FirebaseCloud.sendConversationMessage(this,claim,request,"PROOF_REQUEST",()->runOnUiThread(()->toast("Proof request sent.")));
    }

    private void renderConversationMessages(LinearLayout target,ArrayList<CampusMessage> messages) {
        target.removeAllViews();
        if(messages.isEmpty()) {
            target.addView(text("No messages yet. Send a note or ask for a private ownership detail.",12,C_MUTED,false),top(8));
            return;
        }
        String uid=FirebaseCloud.currentUid();
        for(CampusMessage message:messages) {
            boolean mine=message.senderUid.equals(uid);
            LinearLayout line=row();line.setGravity(mine?Gravity.RIGHT:Gravity.LEFT);
            LinearLayout bubble=panel(mine?C_SAGE:C_CLOSED_LIGHT,8);bubble.setPadding(dp(12),dp(12),dp(12),dp(12));
            String label="PROOF_REQUEST".equals(message.kind)?"PROOF REQUEST":("PROOF".equals(message.kind)?"PROOF DETAIL":message.senderName);
            bubble.addView(text(label,11,mine?C_SAGE_DARK:C_INK_SOFT,true));
            TextView body=text(message.body,14,C_INK,false);body.setMaxWidth(dp(260));body.setLineSpacing(dp(3),1f);bubble.addView(body,top(4));
            String time=message.createdAt==0?"":new java.text.SimpleDateFormat("h:mm a · d MMM",Locale.getDefault()).format(new java.util.Date(message.createdAt));
            if(!time.isEmpty())bubble.addView(text(time,9,C_MUTED,false),top(5));
            if(mine) {
                line.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));line.addView(bubble);
            } else {
                line.addView(bubble);line.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
            }
            target.addView(line,top(8));
        }
    }

    private String claimStatusLabel(String status) {
        switch(status) {
            case "VERIFIED":return "APPROVED";
            case "RETURNED":return "CLAIMED / RETURNED";
            case "REJECTED":return "DECLINED";
            default:return "WAITING FOR REPLY";
        }
    }

    private void showAdmin() {
        enterScreen("admin", "");
        startPage(false, ""); addBackMasthead("Community care", this::navigateBack);
        TextView title=text("Review with care",20,C_INK,true); page.addView(title,top(12));
        page.addView(text("Claims are private. Confirm ownership using a specific detail before approving a return.",13,C_INK_SOFT,false),top(5));
        page.addView(sectionTitle("Pending claims"),top(20)); int pending=0;
        for(CampusClaim claim:CampusStore.claims(this)) if("PENDING".equals(claim.status)) { page.addView(claimCard(claim,findItem(claim.itemId),true),top(10)); pending++; }
        if(pending==0) page.addView(text("All clear — there are no claims waiting for review.",13,C_MUTED,false),top(9));
        page.addView(sectionTitle("Open campus reports"),top(20)); int count=0;
        for(CampusItem item:sortedItems(CampusStore.items(this))) if(!"RETURNED".equals(item.status) && !"CLOSED".equals(item.status)) {
            LinearLayout box=panel(C_SURFACE,17); box.setPadding(dp(13),dp(13),dp(13),dp(13));
            box.addView(itemCard(item)); TextView remove=button("Remove listing",C_CLAY_LIGHT,C_CLAY); box.addView(remove,top(8));
            remove.setOnClickListener(v->{item.status="CLOSED"; CampusStore.upsertItem(this,item); showAdmin();}); page.addView(box,top(9)); count++;
        }
        if(count==0) page.addView(text("No open reports to review.",13,C_MUTED,false),top(9));
        bottomNote();
    }

    private LinearLayout claimCard(CampusClaim claim, CampusItem item, boolean adminView) {
        LinearLayout card=panel(C_SURFACE,18); card.setPadding(dp(15),dp(14),dp(15),dp(14));
        String itemName=item==null?"Report no longer available":item.title;
        card.addView(text(itemName,17,C_INK,true));
        String status=claim.status.equals("RETURNED")?"POST MARKED AS CLAIMED":claim.status.equals("VERIFIED")?"POSTER APPROVED YOUR CLAIM":claim.status.equals("REJECTED")?"NOT APPROVED":"WAITING FOR THE POSTER";
        card.addView(statusBadge(status),top(8));
        card.addView(text(adminView ? "From " + claim.claimantName + "  ·  " + claim.claimantEmail : "For " + (item==null?"a found item":item.location),12,C_MUTED,false),top(9));
        card.addView(text(adminView ? "Message: “"+claim.message+"”" : "Your message: “"+claim.message+"”",13,C_INK_SOFT,false),top(8));
        if(adminView) {
            LinearLayout actions=row(); card.addView(actions,top(12));
            TextView accept=button("Verify ownership",C_INK,C_WHITE); actions.addView(accept,new LinearLayout.LayoutParams(0,dp(52),1));
            TextView reject=button("Decline",C_CLAY_LIGHT,C_CLAY); LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(86),dp(52));rp.leftMargin=dp(8);actions.addView(reject,rp);
            accept.setOnClickListener(v->{if(item!=null)chooseClaimant(item,claim);else{updateClaimStatus(claim.id,"VERIFIED");showAdmin();}});
            reject.setOnClickListener(v->{updateClaimStatus(claim.id,"REJECTED");showAdmin();});
        } else {
            TextView conversation=button("Open inbox conversation",C_SAGE,C_INK);
            card.addView(conversation,top(11));
            conversation.setOnClickListener(v->showConversation(claim.id));
        }
        return card;
    }

    private LinearLayout itemCard(CampusItem item) {
        LinearLayout card=panel(C_SURFACE,8);card.setPadding(0,0,0,dp(8));card.setBackground(rippleBackground(C_SURFACE,false,true));
        FrameLayout media=new FrameLayout(this);media.setBackground(shape(C_CLOSED_LIGHT,8));media.setClipToOutline(true);
        ImageView photo=new ImageView(this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setContentDescription("Photo of "+item.title);
        media.addView(photo,new FrameLayout.LayoutParams(-1,-1));
        if(!item.imageUri.isEmpty()) {
            if(item.imageUri.startsWith("firestore://")||item.imageUri.startsWith("https://"))FirebaseCloud.loadItemPhoto(item,photo);
            else {try{photo.setImageURI(Uri.parse(item.imageUri));}catch(Exception ignored){}}
        } else {
            media.addView(new IconView(this,iconFor(item.category),C_CLOSED),new FrameLayout.LayoutParams(dp(36),dp(36),Gravity.CENTER));
        }
        TextView type=statusBadge(item.type);
        FrameLayout.LayoutParams typeParams=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT);
        typeParams.setMargins(dp(8),dp(8),dp(8),dp(8));media.addView(type,typeParams);
        boolean isSaved=CampusStore.savedIds(this).contains(item.id);
        FrameLayout saveButton=new FrameLayout(this);saveButton.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x180B6B4F),shape(C_SURFACE,8),null));saveButton.setClickable(true);saveButton.setFocusable(true);
        saveButton.addView(new IconView(this,"bookmark",isSaved?C_SAGE_DARK:C_INK_SOFT),
                new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));
        FrameLayout.LayoutParams saveParams=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.RIGHT);
        saveParams.setMargins(dp(8),dp(8),dp(8),dp(8));media.addView(saveButton,saveParams);
        saveButton.setContentDescription(isSaved?"Remove saved report":"Save report");
        saveButton.setOnClickListener(v->{
            CampusStore.toggleSaved(this,item.id);boolean nowSaved=CampusStore.savedIds(this).contains(item.id);
            saveButton.removeAllViews();saveButton.addView(new IconView(this,"bookmark",nowSaved?C_SAGE_DARK:C_INK_SOFT),
                    new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));
            saveButton.setContentDescription(nowSaved?"Remove saved report":"Save report");
            toast(nowSaved?"Saved for later.":"Removed from saved.");
        });
        card.addView(media,new LinearLayout.LayoutParams(-1,dp(112)));

        LinearLayout copy=column();copy.setPadding(dp(10),dp(8),dp(10),0);card.addView(copy);
        TextView title=text(item.title,14,C_INK,true);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(title);
        LinearLayout where=row();where.setGravity(Gravity.CENTER_VERTICAL);
        where.addView(new IconView(this,"pin",C_INK_SOFT),new LinearLayout.LayoutParams(dp(16),dp(16)));
        TextView location=text(item.location,12,C_INK_SOFT,false);location.setSingleLine(true);location.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams whereParams=new LinearLayout.LayoutParams(0,-2,1);whereParams.leftMargin=dp(4);where.addView(location,whereParams);copy.addView(where,top(4));
        TextView meta=text(item.category+"  ·  "+item.date,11,C_MUTED,false);meta.setSingleLine(true);meta.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(meta,top(4));
        if(!"OPEN".equals(item.status))copy.addView(statusBadge(statusLabel(item.status)),top(8));
        card.setOnClickListener(v->showDetail(item));
        return card;
    }

    private void addItemGrid(LinearLayout parent,List<CampusItem> items,int limit) {
        int count=Math.min(items.size(),limit);
        for(int i=0;i<count;i+=2) {
            LinearLayout gridRow=row();gridRow.setGravity(Gravity.TOP);
            LinearLayout.LayoutParams rowParams=top(12);parent.addView(gridRow,rowParams);
            LinearLayout first=itemCard(items.get(i));LinearLayout.LayoutParams firstParams=new LinearLayout.LayoutParams(0,-2,1);
            firstParams.rightMargin=dp(6);gridRow.addView(first,firstParams);
            if(i+1<count) {
                LinearLayout second=itemCard(items.get(i+1));LinearLayout.LayoutParams secondParams=new LinearLayout.LayoutParams(0,-2,1);
                secondParams.leftMargin=dp(6);gridRow.addView(second,secondParams);
            } else {
                gridRow.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
            }
        }
    }

    private List<CampusItem> possibleMatches(CampusItem lost) {
        ArrayList<CampusItem> matches=new ArrayList<>();
        for(CampusItem candidate:CampusStore.items(this)) {
            if(candidate.id.equals(lost.id)||!candidate.type.equals("FOUND")||!"OPEN".equals(candidate.status)) continue;
            int score=0;
            if(candidate.category.equalsIgnoreCase(lost.category)) score+=3;
            if(Math.abs(candidate.createdAt-lost.createdAt)<=7L*86400000L)score++;
            String a=(candidate.title+" "+candidate.description).toLowerCase(Locale.ROOT);
            String b=(lost.title+" "+lost.description).toLowerCase(Locale.ROOT);
            for(String word:b.split("[^a-z0-9]+")) if(word.length()>3&&a.contains(word)) score++;
            String[] placeWords=lost.location.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"), candidatePlaces=candidate.location.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
            for(String p:placeWords) for(String q:candidatePlaces) if(p.length()>3&&p.equals(q)) score+=2;
            if(score>1) matches.add(candidate);
        }
        Collections.sort(matches,(a,b)->Integer.compare(matchScore(lost,b),matchScore(lost,a)));
        return matches;
    }

    private int matchScore(CampusItem a,CampusItem b) {
        int score=a.category.equalsIgnoreCase(b.category)?3:0;
        if(Math.abs(a.createdAt-b.createdAt)<=7L*86400000L)score++;
        String x=(a.title+" "+a.description).toLowerCase(Locale.ROOT),y=(b.title+" "+b.description).toLowerCase(Locale.ROOT);
        for(String w:x.split("[^a-z0-9]+")) if(w.length()>3&&y.contains(w)) score++;
        for(String p:a.location.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) if(p.length()>3&&b.location.toLowerCase(Locale.ROOT).contains(p)) score+=2;
        return score;
    }

    private void claimItem(CampusItem item) {
        for(CampusClaim existing:CampusStore.claims(this)) {
            if(existing.itemId.equals(item.id)
                    && isClaimant(existing)
                    && ("PENDING".equals(existing.status)||"VERIFIED".equals(existing.status))) {
                toast("Your claim is already waiting for the person who posted this item.");
                return;
            }
        }
        boolean lostReport = "LOST".equals(item.type);
        EditText message=field(lostReport ? "Tell them where you found it" : "Write a message to the person who posted this item",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        message.setMinLines(3);message.setGravity(Gravity.TOP|Gravity.LEFT);
        String prompt = lostReport
                ? "This message goes to the person who lost the item. Share where you found it and how they can meet you."
                : "This message goes to the person who found the item. Explain a private detail that helps verify it is yours.";
        LinearLayout wrap=column();wrap.setPadding(dp(2),dp(8),dp(2),0);wrap.addView(text(prompt,13,C_INK_SOFT,false));wrap.addView(message,top(12));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(lostReport ? "Message the person who lost it" : "Message the poster").setView(wrap).setNegativeButton("Go back",(d,w)->{}).setPositiveButton(lostReport ? "Send message" : "Send claim",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String note=message.getText().toString().trim();if(note.length()<8){message.setError("Write a short message to the poster.");return;}
            for(CampusClaim existing:CampusStore.claims(this)) {
                if(existing.itemId.equals(item.id)
                        && isClaimant(existing)
                        && ("PENDING".equals(existing.status)||"VERIFIED".equals(existing.status))) {
                    toast("Your claim is already waiting for the person who posted this item.");
                    dialog.dismiss(); CampusItem current=findItem(item.id); if(current!=null)showDetail(current);else showHome(); return;
                }
            }
            CampusClaim claim=new CampusClaim();claim.id="claim-"+UUID.randomUUID();claim.itemId=item.id;claim.claimantName=CampusStore.profileName(this);claim.claimantEmail=CampusStore.profileEmail(this);claim.claimantUid=FirebaseCloud.currentUid();claim.ownerUid=item.ownerUid;claim.message=note;claim.status="PENDING";claim.createdAt=System.currentTimeMillis();
            CampusStore.addClaim(this,claim,()->runOnUiThread(()->{
                if(isFinishing())return;
                FirebaseCloud.sendConversationMessage(this,claim,note,"TEXT",()->runOnUiThread(()->{
                    if(isFinishing())return;
                    toast("Your message was sent to the poster.");
                    CampusItem current=findItem(item.id);if(current!=null)showDetail(current);
                }));
            }));
            dialog.dismiss();toast("Sending your message…");
        }));dialog.show();
    }

    private void editProfile() {
        EditText name=field("Your name",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);name.setText(CampusStore.profileName(this));
        LinearLayout form=column();form.addView(name);
        new AlertDialog.Builder(this).setTitle("Your profile").setView(form).setNegativeButton("Cancel",(d,w)->{}).setPositiveButton("Save",(d,w)->{
            String n=name.getText().toString().trim(),e=CampusStore.profileEmail(this);
            if(n.length()>1){
                CampusStore.saveProfile(this,n,e);
                FirebaseUser user=FirebaseCloud.auth().getCurrentUser();
                if(user!=null) {
                    user.updateProfile(new UserProfileChangeRequest.Builder().setDisplayName(n).build());
                    FirebaseCloud.saveProfile(this,user.getUid(),n,e);
                }
                showProfile();
            } else toast("Please add your name.");
        }).show();
    }

    private void confirmSignOut() {
        new AlertDialog.Builder(this).setTitle("Sign out?")
                .setMessage("Your account, reports, and claims will stay saved in Firebase. You can sign in with another account afterward.")
                .setNegativeButton("Stay signed in", (dialog, which) -> { })
                .setPositiveButton("Sign out", (dialog, which) -> FirebaseCloud.auth().signOut())
                .show();
    }

    private void confirmRemovePost(CampusItem item, Runnable onRemoved) {
        new AlertDialog.Builder(this)
                .setTitle("Remove this post?")
                .setMessage("It will be removed from the campus board, saved items, and claim list. You can’t undo this.")
                .setNegativeButton("Keep post", (dialog, which) -> { })
                .setPositiveButton("Remove post", (dialog, which) -> {
                    boolean removed = CampusStore.deleteItem(this, item.id, FirebaseCloud.currentUid());
                    if (removed) {
                        toast("Post removed from CampusFind.");
                        onRemoved.run();
                    } else {
                        toast("Only the person who posted this item can remove it.");
                    }
                })
                .show();
    }

    private void returnAfterRemovingPost() {
        if (screenHistory.isEmpty()) showHome(); else navigateBack();
    }

    private void updateClaimStatus(String id,String status) {
        for(CampusClaim claim:CampusStore.claims(this)) if(claim.id.equals(id)){claim.status=status;CampusStore.upsertClaim(this,claim);break;}
    }

    private void chooseClaimant(CampusItem item,CampusClaim winner) {
        ArrayList<CampusClaim> all=CampusStore.claims(this);
        for(CampusClaim claim:all) if(claim.itemId.equals(item.id)) {
            if(claim.id.equals(winner.id)) { claim.status="VERIFIED"; CampusStore.upsertClaim(this,claim); }
            else if("PENDING".equals(claim.status)) { claim.status="REJECTED"; CampusStore.upsertClaim(this,claim); }
        }
        item.status="VERIFIED";
        CampusStore.upsertItem(this,item);
        toast("You chose "+winner.claimantName+". Other pending claims were declined.");
        if(currentScreen!=null && "owner_claims".equals(currentScreen.route)) showOwnerClaims(item.id);
        else showAdmin();
    }

    private void markItemClaimed(CampusItem item,CampusClaim winner) {
        ArrayList<CampusClaim> all=CampusStore.claims(this);
        for(CampusClaim claim:all) if(claim.itemId.equals(item.id)) {
            if(claim.id.equals(winner.id)) { claim.status="RETURNED"; CampusStore.upsertClaim(this,claim); }
            else if("PENDING".equals(claim.status)) { claim.status="REJECTED"; CampusStore.upsertClaim(this,claim); }
        }
        item.status="RETURNED";
        CampusStore.upsertItem(this,item);
        toast(item.type.equals("FOUND") ? "Marked as claimed. The post is removed from listings." : "Marked as returned. The post is removed from listings.");
        showOwnerClaims(item.id);
    }

    private int countClaims(String itemId) {
        int count=0;for(CampusClaim claim:CampusStore.claims(this))if(claim.itemId.equals(itemId))count++;return count;
    }

    private int countPendingClaims(String itemId) {
        int count=0;for(CampusClaim claim:CampusStore.claims(this))if(claim.itemId.equals(itemId)&&"PENDING".equals(claim.status))count++;return count;
    }

    private CampusItem findItem(String id) { for(CampusItem item:CampusStore.items(this))if(item.id.equals(id))return item;return null; }

    private CampusClaim findClaim(String id) {
        for(CampusClaim claim:CampusStore.claims(this)) if(claim.id.equals(id)) return claim;
        return null;
    }

    private void choosePhoto() {
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);pick.addCategory(Intent.CATEGORY_OPENABLE);pick.setType("image/*");pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(pick,42); } catch(Exception e) { toast("The photo picker isn’t available on this device."); }
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==42&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null) {
            reportPhoto=data.getData();try{getContentResolver().takePersistableUriPermission(reportPhoto,data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            if(photoLabel!=null)photoLabel.setText("✓   Photo attached");
        }
    }

    private void pickDate(TextView display) {
        Calendar now=Calendar.getInstance();
        new DatePickerDialog(this,(view,year,month,day)->{
            reportDate=String.format(Locale.getDefault(),"%d %s %d",day,new java.text.DateFormatSymbols().getShortMonths()[month],year);
            display.setText("◷   "+reportDate);
        },now.get(Calendar.YEAR),now.get(Calendar.MONTH),now.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void addMasthead(String selected) {
        LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,dp(48));page.addView(head,hp);
        head.addView(new BrandMark(this),new LinearLayout.LayoutParams(dp(32),dp(32)));
        LinearLayout brand=column();brand.setPadding(dp(8),0,0,0);brand.addView(text("CampusFind",16,C_INK,true));brand.addView(text("Lost & found on campus",11,C_INK_SOFT,false));head.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView avatar=text(initials(CampusStore.profileName(this)),12,C_SAGE_DARK,true);avatar.setGravity(Gravity.CENTER);avatar.setBackground(shape(C_SAGE,40));head.addView(avatar,new LinearLayout.LayoutParams(dp(48),dp(48)));avatar.setOnClickListener(v->showProfile());
    }

    private void addBackMasthead(String title,Runnable back) {
        LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,dp(48));page.addView(head,hp);
        FrameLayout backButton=new FrameLayout(this);backButton.setBackground(rippleBackground(C_SURFACE,false));backButton.setClickable(true);backButton.setFocusable(true);
        backButton.addView(new IconView(this,"back",C_INK_SOFT),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));
        head.addView(backButton,new LinearLayout.LayoutParams(dp(48),dp(48)));backButton.setOnClickListener(v->back.run());backButton.setContentDescription("Go back");
        TextView name=text(title,20,C_INK,true);LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,-2,1);np.leftMargin=dp(4);head.addView(name,np);
        head.addView(new BrandMark(this),new LinearLayout.LayoutParams(dp(30),dp(30)));
    }

    private LinearLayout makeBottomNav(String selected) {
        LinearLayout bar=row();bar.setGravity(Gravity.CENTER);bar.setBackgroundColor(C_SURFACE);bar.setPadding(dp(4),dp(4),dp(4),dp(4));
        GradientDrawable bg=shape(C_SURFACE,0);bg.setStroke(dp(1),C_LINE);bar.setBackground(bg);
        bar.addView(navItem("home","Home","home",selected));bar.addView(navItem("search","Search","search",selected));
        bar.addView(navItem("chat","Inbox","inbox",selected));bar.addView(navItem("bookmark","Saved","saved",selected));bar.addView(navItem("person","You","profile",selected));
        return bar;
    }

    private View navItem(String icon,String label,String key,String selected) {
        boolean active=key.equals(selected);LinearLayout item=column();item.setGravity(Gravity.CENTER);item.setPadding(0,dp(3),0,dp(3));
        IconView navIcon=new IconView(this,icon,active?C_SAGE_DARK:C_MUTED);
        item.addView(navIcon,new LinearLayout.LayoutParams(dp(24),dp(24)));
        TextView caption=text(label,11,active?C_SAGE_DARK:C_INK_SOFT,active);caption.setGravity(Gravity.CENTER);item.addView(caption,top(4));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(56),1);item.setLayoutParams(p);
        item.setBackground(rippleBackground(C_SURFACE,false));
        item.setOnClickListener(v->{switch(key){case "home":showHome();break;case "search":showBrowse("");break;case "inbox":showInbox();break;case "saved":showSaved();break;case "profile":showProfile();break;}});
        return item;
    }

    private LinearLayout searchBar(String hint) {
        LinearLayout bar=row();bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(dp(12),0,dp(12),0);
        GradientDrawable background=shape(C_SURFACE,8);background.setStroke(dp(1),C_LINE);bar.setBackground(background);
        bar.addView(new IconView(this,"search",C_INK_SOFT),new LinearLayout.LayoutParams(dp(20),dp(20)));
        TextView label=text(hint,14,C_MUTED,false);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(8);bar.addView(label,lp);
        FrameLayout action=new FrameLayout(this);action.addView(new IconView(this,"arrow",C_SAGE_DARK),new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));bar.addView(action,new LinearLayout.LayoutParams(dp(40),dp(44)));
        bar.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(48)));return bar;
    }

    private void addCategoryChips() {
        HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips=row();chips.setGravity(Gravity.CENTER_VERTICAL);
        String[] choices={"Everything","Campus ID","Electronics","Keys","Wallets","Bags","Books & notes","Bottles","Accessories","Other"};
        for(String choice:choices) {
            TextView c=chip(choice,categoryFilter.equals(choice),false);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(48));p.rightMargin=dp(8);chips.addView(c,p);
            c.setOnClickListener(v->{categoryFilter=choice;showBrowse(browseQuery);});
        }
        scroll.addView(chips);page.addView(scroll,top(8));
    }

    private void sectionHeader(String title,String action,Runnable click) {
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams hp=top(16);page.addView(header,hp);
        header.addView(text(title,16,C_INK,true),new LinearLayout.LayoutParams(0,-2,1));TextView more=text(action,14,C_SAGE_DARK,true);header.addView(more);more.setOnClickListener(v->click.run());
    }

    private TextView sectionTitle(String label) {
        TextView title=text(label,16,C_INK,true);return title;
    }

    private void statTile(LinearLayout parent,String value,String label,int color) {
        LinearLayout tile=panel(C_SURFACE,8);tile.setPadding(dp(12),dp(12),dp(12),dp(12));
        tile.addView(text(value,20,C_INK,true));tile.addView(text(label,12,C_INK_SOFT,false),top(4));
        parent.addView(tile,new LinearLayout.LayoutParams(0,dp(68),1));
    }

    private View menuRow(String icon,String title,String subtitle,Runnable action) {
        LinearLayout row=panel(C_SURFACE,8);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(12),dp(12),dp(12));
        LinearLayout iconBox=column();iconBox.setGravity(Gravity.CENTER);GradientDrawable iconBg=shape(C_SAGE,8);iconBg.setStroke(dp(1),C_LINE);iconBox.setBackground(iconBg);iconBox.addView(new IconView(this,icon,C_SAGE_DARK),new LinearLayout.LayoutParams(dp(20),dp(20)));row.addView(iconBox,new LinearLayout.LayoutParams(dp(40),dp(40)));
        LinearLayout copy=column();copy.setPadding(dp(12),0,0,0);copy.addView(text(title,14,C_INK,true));copy.addView(text(subtitle,12,C_INK_SOFT,false),top(4));row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(new IconView(this,"arrow",C_MUTED),new LinearLayout.LayoutParams(dp(20),dp(20)));row.setBackground(rippleBackground(C_SURFACE,false,true));row.setOnClickListener(v->action.run());return row;
    }

    private LinearLayout infoLine(String icon,String label,String value) {
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(new IconView(this,icon,C_INK_SOFT),new LinearLayout.LayoutParams(dp(20),dp(20)));
        LinearLayout copy=column();copy.setPadding(dp(12),0,0,0);copy.addView(text(label,12,C_INK_SOFT,false));TextView valueView=text(value,14,C_INK,true);valueView.setSingleLine(true);valueView.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(valueView,top(4));line.addView(copy);return line;
    }

    private LinearLayout emptyStateView(String title,String detail) {
        LinearLayout empty=panel(C_SURFACE,8);empty.setPadding(dp(16),dp(16),dp(16),dp(16));
        LinearLayout row=row();row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout iconBox=column();iconBox.setGravity(Gravity.CENTER);iconBox.setBackground(shape(C_SAGE,8));
        iconBox.addView(new IconView(this,"search",C_SAGE_DARK),new LinearLayout.LayoutParams(dp(24),dp(24)));
        row.addView(iconBox,new LinearLayout.LayoutParams(dp(40),dp(40)));
        LinearLayout copy=column();copy.setPadding(dp(12),0,0,0);copy.addView(text(title,16,C_INK,true));
        TextView explanation=text(detail,12,C_INK_SOFT,false);explanation.setMaxLines(2);explanation.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(explanation,top(4));
        row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));empty.addView(row);return empty;
    }

    private void emptyState(String title,String detail) {
        page.addView(emptyStateView(title,detail),top(16));
    }

    private void bottomNote() {
        TextView note=text("A small campus. A lot of good people.",11,C_MUTED,false);note.setGravity(Gravity.CENTER);page.addView(note,top(23));
    }

    private TextView formLabel(String label) { TextView t=text(label,12,C_INK_SOFT,true);t.setLetterSpacing(.03f);return t; }

    private TextView statusBadge(String label) {
        String normalized=label==null?"":label.toUpperCase(Locale.ROOT);
        int foreground=C_CLOSED,background=C_CLOSED_LIGHT;
        if(normalized.contains("LOST")){foreground=C_CLAY;background=C_CLAY_LIGHT;}
        else if(normalized.contains("FOUND")||normalized.contains("APPROVED")||normalized.contains("VERIFIED")){foreground=C_FOUND;background=C_FOUND_LIGHT;}
        else if(normalized.contains("PENDING")||normalized.contains("WAITING")){foreground=C_GOLD;background=C_PENDING_LIGHT;}
        else if(normalized.contains("CLAIMED")||normalized.contains("RETURNED")||normalized.contains("CLOSED")){foreground=C_CLOSED;background=C_CLOSED_LIGHT;}
        else if(normalized.contains("DECLINED")||normalized.contains("REJECTED")){foreground=C_CLAY;background=C_CLAY_LIGHT;}
        TextView badge=text(normalized,11,foreground,true);badge.setGravity(Gravity.CENTER);badge.setPadding(dp(10),dp(6),dp(10),dp(6));
        badge.setBackground(shape(background,30));badge.setMaxLines(1);badge.setEllipsize(android.text.TextUtils.TruncateAt.END);return badge;
    }

    private TextView chip(String label,boolean selected,boolean found) {
        TextView chip=text(label,11,selected?C_SAGE_DARK:C_INK_SOFT,true);chip.setGravity(Gravity.CENTER);chip.setPadding(dp(12),0,dp(12),0);
        GradientDrawable background=shape(selected?C_SAGE:C_SURFACE,30);
        background.setStroke(dp(1),selected?C_SAGE_DARK:C_LINE);
        chip.setBackground(background);chip.setMinHeight(dp(36));return chip;
    }

    private void styleChip(TextView view,boolean selected,boolean found) {
        view.setTextColor(selected?C_SAGE_DARK:C_INK_SOFT);
        GradientDrawable background=shape(selected?C_SAGE:C_SURFACE,30);
        background.setStroke(dp(1),selected?C_SAGE_DARK:C_LINE);view.setBackground(background);
    }

    private TextView button(String label,int background,int foreground) {
        boolean primary=background==C_INK||background==C_SAGE_DARK;
        boolean destructive=foreground==C_CLAY||background==C_CLAY_LIGHT;
        int fill=primary?C_SAGE_DARK:C_SURFACE;
        int color=primary?C_WHITE:(destructive?C_CLAY:C_INK);
        GradientDrawable base=shape(fill,8);
        if(!primary)base.setStroke(dp(1),destructive?C_CLAY_LIGHT:C_LINE);
        TextView t=text(label,15,color,true);t.setGravity(Gravity.CENTER);t.setMinHeight(dp(52));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(primary?0x33FFFFFF:0x180B6B4F),base,null));
        t.setClickable(true);t.setFocusable(true);return t;
    }

    private LinearLayout smallAction(String label,int background,int foreground,String icon) {
        boolean primary=background==C_INK||background==C_SAGE_DARK;
        LinearLayout holder=row();holder.setGravity(Gravity.CENTER);
        GradientDrawable base=shape(primary?C_SAGE_DARK:C_SURFACE,8);
        if(!primary)base.setStroke(dp(1),C_LINE);
        holder.setBackground(new RippleDrawable(ColorStateList.valueOf(primary?0x33FFFFFF:0x180B6B4F),base,null));
        TextView labelView=text(label,15,primary?C_WHITE:C_INK,true);holder.addView(labelView);
        if(icon!=null){IconView trailing=new IconView(this,icon,primary?C_WHITE:C_INK);LinearLayout.LayoutParams iconParams=new LinearLayout.LayoutParams(dp(20),dp(20));iconParams.leftMargin=dp(8);holder.addView(trailing,iconParams);}
        holder.setClickable(true);holder.setFocusable(true);return holder;
    }

    private EditText field(String hint,int inputType) {
        EditText e=new EditText(this);e.setSingleLine((inputType&InputType.TYPE_TEXT_FLAG_MULTI_LINE)==0);e.setTextSize(14);e.setTextColor(C_INK);e.setHintTextColor(C_MUTED);e.setHint(hint);e.setInputType(inputType);e.setPadding(dp(12),dp(12),dp(12),dp(12));
        e.setBackground(fieldBackground(false));e.setMinHeight(dp(52));
        e.setOnFocusChangeListener((view,focused)->view.setBackground(fieldBackground(focused)));
        return e;
    }

    private TextView text(String value,float size,int color,boolean bold) {
        TextView t=new TextView(this);t.setText(value);t.setTextSize(typeScale(size));t.setTextColor(color);t.setTypeface(bold?Typeface.create("sans-serif-medium",Typeface.NORMAL):Typeface.create("sans-serif",Typeface.NORMAL));t.setIncludeFontPadding(false);return t;
    }

    private float typeScale(float requested) {
        if(requested<=11)return 11;
        if(requested<=12)return 12;
        if(requested<=14)return 14;
        if(requested<=18)return 16;
        return 20;
    }

    private GradientDrawable fieldBackground(boolean focused) {
        GradientDrawable background=shape(C_SURFACE,8);
        background.setStroke(dp(1),focused?C_SAGE_DARK:C_LINE);
        return background;
    }

    private RippleDrawable rippleBackground(int fill,boolean primary) {
        return rippleBackground(fill,primary,false);
    }

    private RippleDrawable rippleBackground(int fill,boolean primary,boolean outlined) {
        GradientDrawable content=shape(fill,8);
        if(outlined)content.setStroke(dp(1),C_LINE);
        return new RippleDrawable(ColorStateList.valueOf(primary?0x33FFFFFF:0x180B6B4F),content,null);
    }

    private LinearLayout row() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l; }
    private LinearLayout column() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l; }
    private LinearLayout panel(int color,int radius) {
        LinearLayout l=column();GradientDrawable background=shape(color,8);background.setStroke(dp(1),C_LINE);l.setBackground(background);return l;
    }
    private GradientDrawable shape(int color,int radius) { GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g; }
    private LinearLayout.LayoutParams top(int amount) { LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(Math.max(4,Math.round(amount/4f)*4));return p; }
    private int dp(float value) { return (int)(value*getResources().getDisplayMetrics().density+.5f); }
    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }

    private String todayLabel() { return new java.text.SimpleDateFormat("EEEE · d MMM",Locale.getDefault()).format(new java.util.Date()); }
    private String dayGreeting() { int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);return hour<12?"Good morning":hour<17?"Good afternoon":"Good evening"; }
    private String firstName(String name) { String n=name==null?"there":name.trim();int i=n.indexOf(' ');return i>0?n.substring(0,i):n; }
    private String initials(String name) { if(name==null||name.trim().isEmpty())return "CF";String[] p=name.trim().split("\\s+");return (p[0].substring(0,1)+(p.length>1?p[p.length-1].substring(0,1):"")).toUpperCase(Locale.ROOT); }
    private boolean isAdmin() { return firebaseAdmin; }
    private boolean isOwner(CampusItem item) {
        if (item == null) return false;
        String uid = FirebaseCloud.currentUid();
        if (!item.ownerUid.isEmpty()) return item.ownerUid.equals(uid);
        return !uid.isEmpty() && item.ownerEmail.equalsIgnoreCase(CampusStore.profileEmail(this));
    }
    private boolean isClaimant(CampusClaim claim) {
        if (claim == null) return false;
        String uid = FirebaseCloud.currentUid();
        if (!claim.claimantUid.isEmpty()) return claim.claimantUid.equals(uid);
        return !uid.isEmpty() && claim.claimantEmail.equalsIgnoreCase(CampusStore.profileEmail(this));
    }
    private ArrayList<CampusItem> activeItems(ArrayList<CampusItem> items) {
        ArrayList<CampusItem> active=sortedItems(items);
        active.removeIf(item->!"OPEN".equals(item.status)&&!"CLAIM_PENDING".equals(item.status));
        return active;
    }
    private ArrayList<CampusItem> sortedItems(ArrayList<CampusItem> items) { Collections.sort(items,(a,b)->Long.compare(b.createdAt,a.createdAt));return items; }
    private String statusLabel(String status) {
        switch(status){case "CLAIM_PENDING":return "CLAIM PENDING";case "VERIFIED":return "CLAIM APPROVED";case "RETURNED":return "CLAIMED";case "CLOSED":return "CLOSED";default:return "OPEN";}
    }
    private CampusItem selectedItem(String id) { return findItem(id); }
    private String iconFor(String category) {
        String normalized = category == null ? "" : category.toLowerCase(Locale.ROOT);
        if(normalized.contains("id"))return "card";
        if(normalized.contains("electronics"))return "device";
        if(normalized.contains("wallet"))return "wallet";
        if(normalized.contains("book"))return "book";
        if(normalized.contains("bottle"))return "bottle";
        if(normalized.contains("key"))return "key";
        if(normalized.contains("access"))return "umbrella";
        if(normalized.contains("bag"))return "bag";
        return "spark";
    }

    private static class BrandMark extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        BrandMark(Activity context){super(context);}
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);float w=getWidth(),h=getHeight(),s=Math.min(w,h);float cx=w/2,cy=h/2;
            paint.setStyle(Paint.Style.FILL);paint.setColor(C_SAGE_DARK);c.drawCircle(cx,cy,s*.49f,paint);
            paint.setColor(C_PAPER);Path box=new Path();box.moveTo(cx,cy-s*.27f);box.lineTo(cx+s*.23f,cy-s*.14f);box.lineTo(cx+s*.23f,cy+s*.18f);box.lineTo(cx,cy+s*.31f);box.lineTo(cx-s*.23f,cy+s*.18f);box.lineTo(cx-s*.23f,cy-s*.14f);box.close();c.drawPath(box,paint);
            paint.setColor(C_FOUND);c.drawCircle(cx,cy-s*.01f,s*.075f,paint);Path pin=new Path();pin.moveTo(cx-s*.045f,cy+s*.05f);pin.lineTo(cx+s*.045f,cy+s*.05f);pin.lineTo(cx,cy+s*.16f);pin.close();c.drawPath(pin,paint);
        }
    }

    private static class IconView extends View {
        private final String icon;private final int color;private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path path=new Path();
        IconView(Activity context,String icon,int color){super(context);this.icon=icon;this.color=color;setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        private void line(Canvas c,float... xy){path.reset();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p);}
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);float size=Math.min(getWidth(),getHeight());if(size<=0)return;
            canvas.save();canvas.translate((getWidth()-size)/2,(getHeight()-size)/2);canvas.scale(size/24f,size/24f);
            p.setColor(color);p.setStrokeWidth(1.8f);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            switch(icon){
                case "search": canvas.drawCircle(10.5f,10.5f,6.5f,p);line(canvas,15.4f,15.4f,21f,21f);break;
                case "pin": path.reset();path.moveTo(6,9.5f);path.cubicTo(6,2,18,2,18,9.5f);path.cubicTo(18,14,12,21,12,21);path.cubicTo(12,21,6,14,6,9.5f);canvas.drawPath(path,p);canvas.drawCircle(12,9.5f,2.3f,p);break;
                case "bookmark": path.reset();path.moveTo(6,3.5f);path.lineTo(18,3.5f);path.lineTo(18,21);path.lineTo(12,16.5f);path.lineTo(6,21);path.close();canvas.drawPath(path,p);break;
                case "chat": canvas.drawRoundRect(3,4,21,18,3,3,p);line(canvas,7,18,6,21,11,18);canvas.drawCircle(8,11,0.7f,p);canvas.drawCircle(12,11,0.7f,p);canvas.drawCircle(16,11,0.7f,p);break;
                case "home":line(canvas,3,10,12,3,21,10);canvas.drawRoundRect(5,9,19,21,2,2,p);line(canvas,10,21,10,14,14,14,14,21);break;
                case "person":canvas.drawCircle(12,8,4,p);path.reset();path.moveTo(4,21);path.cubicTo(4,15,8,13,12,13);path.cubicTo(16,13,20,15,20,21);canvas.drawPath(path,p);break;
                case "book":path.reset();path.moveTo(3.5f,5);path.quadTo(8,3,12,6);path.quadTo(16,3,20.5f,5);path.lineTo(20.5f,20);path.quadTo(16,18,12,21);path.quadTo(8,18,3.5f,20);path.close();canvas.drawPath(path,p);line(canvas,12,6,12,20);break;
                case "wallet":canvas.drawRoundRect(3,6,21,20,2,2,p);line(canvas,3,9,16,9,19,11);canvas.drawRoundRect(14,12,21,17,2,2,p);canvas.drawCircle(17,14.5f,.6f,p);break;
                case "key":canvas.drawCircle(8,8,4.5f,p);line(canvas,11.4f,11.4f,20.5f,20.5f);line(canvas,16.5f,16.5f,19,14);line(canvas,18.5f,18.5f,21,16);break;
                case "device":canvas.drawRoundRect(5,2.5f,19,21.5f,2.5f,2.5f,p);line(canvas,9,5.5f,15,5.5f);canvas.drawCircle(12,18.5f,.6f,p);break;
                case "bottle":canvas.drawRoundRect(7,6,17,22,3,3,p);canvas.drawRoundRect(9,2.5f,15,6.5f,1.2f,1.2f,p);line(canvas,9.5f,12,14.5f,12);break;
                case "umbrella":path.reset();path.moveTo(3,11);path.cubicTo(4,3,20,3,21,11);path.quadTo(18,9,15,11);path.quadTo(12,9,9,11);path.quadTo(6,9,3,11);canvas.drawPath(path,p);line(canvas,12,11,12,19);path.reset();path.moveTo(12,19);path.cubicTo(12,22,17,22,17,19);canvas.drawPath(path,p);break;
                case "note":canvas.drawRoundRect(5,2.5f,19,21.5f,2,2,p);line(canvas,8,8,16,8);line(canvas,8,12,16,12);line(canvas,8,16,14,16);break;
                case "shield":path.reset();path.moveTo(12,2.5f);path.lineTo(20,5.5f);path.lineTo(19,13);path.cubicTo(18,17,15,20,12,22);path.cubicTo(9,20,6,17,5,13);path.lineTo(4,5.5f);path.close();canvas.drawPath(path,p);line(canvas,8.5f,12,11,14.5f,16,9.5f);break;
                case "check":line(canvas,4,12.5f,9,17,20,6);break;
                case "clock":canvas.drawCircle(12,12,9,p);line(canvas,12,6,12,12,16,14);break;
                case "plus":line(canvas,12,4,12,20);line(canvas,4,12,20,12);break;
                case "arrow":line(canvas,4,12,20,12);line(canvas,14,6,20,12,14,18);break;
                case "back":line(canvas,20,12,4,12);line(canvas,10,6,4,12,10,18);break;
                case "spark":path.reset();path.moveTo(12,2);path.lineTo(14.5f,9.5f);path.lineTo(22,12);path.lineTo(14.5f,14.5f);path.lineTo(12,22);path.lineTo(9.5f,14.5f);path.lineTo(2,12);path.lineTo(9.5f,9.5f);path.close();p.setStyle(Paint.Style.FILL);canvas.drawPath(path,p);break;
                case "card":canvas.drawRoundRect(3,4,21,20,2,2,p);line(canvas,3,9,21,9);canvas.drawCircle(8,14,1.5f,p);line(canvas,12,13,18,13);line(canvas,12,16,17,16);break;
                case "bag":canvas.drawRoundRect(4,8,20,21,2,2,p);path.reset();path.moveTo(8,8);path.cubicTo(8,2,16,2,16,8);canvas.drawPath(path,p);line(canvas,8,12,8,14);line(canvas,16,12,16,14);break;
                default:canvas.drawCircle(12,12,8,p);line(canvas,8,12,16,12);line(canvas,12,8,12,16);break;
            }
            canvas.restore();
        }
    }
}
