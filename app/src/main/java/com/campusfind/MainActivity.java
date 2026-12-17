package com.campusfind;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
    private static final int C_INK = Color.rgb(24, 59, 55);
    private static final int C_INK_SOFT = Color.rgb(70, 97, 91);
    private static final int C_PAPER = Color.rgb(246, 244, 238);
    private static final int C_SURFACE = Color.rgb(255, 254, 250);
    private static final int C_LINE = Color.rgb(229, 228, 219);
    private static final int C_SAGE = Color.rgb(220, 233, 220);
    private static final int C_SAGE_DARK = Color.rgb(105, 131, 111);
    private static final int C_CLAY = Color.rgb(201, 108, 75);
    private static final int C_CLAY_LIGHT = Color.rgb(245, 227, 217);
    private static final int C_GOLD = Color.rgb(217, 172, 97);
    private static final int C_MUTED = Color.rgb(133, 138, 128);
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
        page.setPadding(dp(22), dp(14), dp(22), dp(bottomNav ? 24 : 32));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (bottomNav) root.addView(makeBottomNav(navSelection));
        setContentView(R.layout.activity_main);
        FrameLayout host=findViewById(R.id.screen_host);
        host.addView(root,new FrameLayout.LayoutParams(-1,-1));
    }

    private void showWelcome() {
        enterScreen("welcome", "");
        startPage(false, "");
        View spacer = new View(this); page.addView(spacer, new LinearLayout.LayoutParams(1, dp(35)));
        LinearLayout logo = row(); logo.setGravity(Gravity.CENTER_VERTICAL);
        logo.addView(new BrandMark(this), new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView brand = text("CAMPUSFIND", 13, C_INK, true); brand.setLetterSpacing(.13f);
        LinearLayout word = column(); word.setPadding(dp(11), 0, 0, 0); word.addView(brand); word.addView(text("A better way back", 12, C_MUTED, false));
        logo.addView(word); page.addView(logo);
        View air = new View(this); page.addView(air, new LinearLayout.LayoutParams(1, dp(58)));
        TextView eyebrow = text("MADE FOR THE CAMPUS COMMUNITY", 10, C_CLAY, true); eyebrow.setLetterSpacing(.12f); page.addView(eyebrow);
        TextView headline = text("Lost something?\nYou’re in the right place.", 34, C_INK, true);
        headline.setTypeface(Typeface.create("serif", Typeface.BOLD)); headline.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2); hp.topMargin = dp(12); page.addView(headline, hp);
        TextView intro = text("A little campus help goes a long way. Join your university community to post, search, and return the things that matter.", 15, C_INK_SOFT, false);
        intro.setLineSpacing(dp(4), 1f); LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2); ip.topMargin = dp(14); ip.bottomMargin = dp(26); page.addView(intro, ip);

        LinearLayout form = panel(C_SURFACE, 24); form.setPadding(dp(19), dp(20), dp(19), dp(18)); page.addView(form);
        form.addView(text(authModeSignup ? "Join your campus" : "Welcome back", 18, C_INK, true));
        form.addView(text(authModeSignup
                ? "Create an account to post and find items together."
                : "Sign in to see your campus board and messages.", 13, C_MUTED, false), top(4));
        EditText name = field("Your name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        if (authModeSignup) form.addView(name, top(18));
        EditText email = field("University email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = field("Password (at least 6 characters)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(email, top(authModeSignup ? 10 : 18));
        form.addView(password, top(10));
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
        TextView note = text(setupNote, 11, FirebaseCloud.isConfigured(this) ? C_MUTED : C_CLAY, false);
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
        View spacer = new View(this); page.addView(spacer, new LinearLayout.LayoutParams(1, dp(34)));
        LinearLayout logo = row(); logo.setGravity(Gravity.CENTER_VERTICAL);
        logo.addView(new BrandMark(this), new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout word = column(); word.setPadding(dp(11), 0, 0, 0);
        word.addView(text("CAMPUSFIND", 13, C_INK, true));
        word.addView(text("A better way back", 12, C_MUTED, false));
        logo.addView(word); page.addView(logo);
        View air = new View(this); page.addView(air, new LinearLayout.LayoutParams(1, dp(58)));
        TextView eyebrow = text("ONE QUICK CHECK", 10, C_CLAY, true); eyebrow.setLetterSpacing(.12f); page.addView(eyebrow);
        TextView headline = text("Check your inbox.", 32, C_INK, true);
        headline.setTypeface(Typeface.create("serif", Typeface.BOLD)); page.addView(headline, top(12));
        TextView explanation = text("Verify " + verificationEmail + " before using CampusFind. Open the link from your email, then come back here to continue.", 15, C_INK_SOFT, false);
        explanation.setLineSpacing(dp(4), 1f); page.addView(explanation, top(12));

        LinearLayout card = panel(C_SURFACE, 22); card.setPadding(dp(18), dp(18), dp(18), dp(18)); page.addView(card, top(24));
        String verificationStatus = verificationEmailSent ? "Link sent — check Inbox or Spam."
                : verificationEmailSending ? "Sending your verification link…" : "Need a link? Tap Resend below.";
        card.addView(text(verificationStatus, 14, C_INK, true));
        TextView check = button("I’ve verified my email", C_INK, C_WHITE); card.addView(check, top(14));
        check.setOnClickListener(v -> checkEmailVerification());
        TextView resend = button("Resend verification email", C_SAGE, C_INK); card.addView(resend, top(9));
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
        String name = firstName(CampusStore.profileName(this));
        TextView eyebrow = text(todayLabel().toUpperCase(Locale.ROOT) + "  ·  CAMPUS COMMUNITY", 10, C_CLAY, true); eyebrow.setLetterSpacing(.10f);
        LinearLayout.LayoutParams ep = top(25); page.addView(eyebrow, ep);
        TextView hello = text(dayGreeting()+",\n" + name + ".", 31, C_INK, true); hello.setTypeface(Typeface.create("serif", Typeface.BOLD));
        hello.setLineSpacing(0, 1f); page.addView(hello, top(6));
        TextView sub = text("Small things have a way of finding their way home.", 13, C_INK_SOFT, false); page.addView(sub, top(5));

        LinearLayout hero = panel(C_INK, 22); hero.setPadding(dp(19), dp(18), dp(18), dp(17)); LinearLayout.LayoutParams heroP = top(21); page.addView(hero, heroP);
        LinearLayout heroTop = row(); heroTop.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout hcopy = column(); hcopy.addView(text("A KIND CAMPUS\nIS A FINDING CAMPUS", 10, Color.rgb(189, 211, 192), true));
        TextView heroTitle = text("Help something\nfind its way back.", 21, C_WHITE, true); heroTitle.setTypeface(Typeface.create("serif", Typeface.BOLD));
        hcopy.addView(heroTitle, top(7)); heroTop.addView(hcopy, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout medallion = panel(Color.rgb(51, 83, 73), 48); medallion.setGravity(Gravity.CENTER);
        medallion.addView(new IconView(this, "spark", Color.rgb(237, 203, 139)));
        heroTop.addView(medallion, new LinearLayout.LayoutParams(dp(58), dp(58))); hero.addView(heroTop);
        LinearLayout actionRow = row(); LinearLayout.LayoutParams ar = top(18); hero.addView(actionRow, ar);
        LinearLayout reportLost = smallAction("I lost something", C_WHITE, C_INK, "arrow");
        LinearLayout reportFound = smallAction("I found something", Color.rgb(73, 104, 89), C_WHITE, "plus");
        actionRow.addView(reportLost, new LinearLayout.LayoutParams(0, dp(43), 1));
        View gap = new View(this); actionRow.addView(gap, new LinearLayout.LayoutParams(dp(9), 1));
        actionRow.addView(reportFound, new LinearLayout.LayoutParams(0, dp(43), 1));
        reportLost.setOnClickListener(v -> showReport("LOST")); reportFound.setOnClickListener(v -> showReport("FOUND"));

        LinearLayout search = searchBar("Search items, places, or clues"); LinearLayout.LayoutParams sp = top(17); page.addView(search, sp);
        search.setOnClickListener(v -> showBrowse(""));
        ArrayList<CampusItem> items = activeItems(CampusStore.items(this));

        sectionHeader("Recently posted", "See all", () -> showBrowse(""));
        if (items.isEmpty()) {
            emptyState("A fresh campus board", "There are no lost or found reports yet. Add the first post to help someone find their way back to it.");
            TextView firstPost = button("Post an item", C_SAGE, C_INK);
            page.addView(firstPost, top(9));
            firstPost.setOnClickListener(v -> showReport("LOST"));
        }
        int shown = Math.min(4, items.size());
        for (int i = 0; i < shown; i++) page.addView(itemCard(items.get(i)), top(10));
        bottomNote();
    }

    private void showBrowse(String query) {
        enterScreen("browse", query);
        browseQuery = query;
        startPage(true, "search"); addMasthead("search");
        TextView eyebrow = text("TAKE A CLOSER LOOK", 10, C_CLAY, true); eyebrow.setLetterSpacing(.12f); page.addView(eyebrow, top(25));
        TextView heading = text("Find a clue.", 31, C_INK, true); heading.setTypeface(Typeface.create("serif", Typeface.BOLD)); page.addView(heading, top(4));
        TextView desc = text("Search by the item, the place, or one small detail.", 13, C_INK_SOFT, false); page.addView(desc, top(4));
        LinearLayout inputRow = row(); inputRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText search = field("Try “blue bottle” or “library”", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        search.setText(query); inputRow.addView(search, new LinearLayout.LayoutParams(0, dp(50), 1));
        TextView go = button("Search", C_INK, C_WHITE); LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(80), dp(50)); gp.leftMargin = dp(8); inputRow.addView(go, gp);
        page.addView(inputRow, top(17));
        TextView catLabel = text("BROWSE BY", 10, C_MUTED, true); catLabel.setLetterSpacing(.1f); page.addView(catLabel, top(22));
        addCategoryChips();
        LinearLayout typeRow = row(); typeRow.setGravity(Gravity.CENTER_VERTICAL);
        for (String t : new String[]{"All", "Lost", "Found"}) {
            TextView chip = chip(t, typeFilter.equals(t), false); LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, dp(34)); cp.rightMargin = dp(7); typeRow.addView(chip, cp);
            chip.setOnClickListener(v -> { typeFilter = t; showBrowse(search.getText().toString().trim()); });
        }
        page.addView(typeRow, top(14));
        TextView resultsLabel = text("OPEN REPORTS", 10, C_MUTED, true); resultsLabel.setLetterSpacing(.1f); page.addView(resultsLabel, top(20));
        LinearLayout results = column(); page.addView(results, top(5));
        go.setOnClickListener(v -> { browseQuery = search.getText().toString().trim(); showBrowse(browseQuery); });
        search.setOnEditorActionListener((v, action, event) -> { if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE) { go.performClick(); return true; } return false; });
        showBrowseResults(results, query);
    }

    private void showBrowseResults(LinearLayout results, String query) {
        results.removeAllViews();
        ArrayList<CampusItem> items = sortedItems(CampusStore.items(this));
        Set<String> saved = CampusStore.savedIds(this); String q = query.toLowerCase(Locale.ROOT).trim(); int count = 0;
        for (CampusItem item : items) {
            if (!"OPEN".equals(item.status) && !"CLAIM_PENDING".equals(item.status)) continue;
            if (!typeFilter.equals("All") && !item.type.equalsIgnoreCase(typeFilter)) continue;
            if (!categoryFilter.equals("Everything") && !item.category.equals(categoryFilter)) continue;
            String searchable = (item.title + " " + item.category + " " + item.description + " " + item.location).toLowerCase(Locale.ROOT);
            boolean queryMatches=true;
            if (!q.isEmpty()) for(String token:q.split("\\s+")) if(!searchable.contains(token)){queryMatches=false;break;}
            if(!queryMatches)continue;
            results.addView(itemCard(item), top(9)); count++;
        }
        if (count == 0) {
            LinearLayout empty = panel(C_SURFACE, 18); empty.setPadding(dp(17), dp(18), dp(17), dp(18));
            empty.addView(text("Nothing here yet", 17, C_INK, true));
            empty.addView(text("Try a broader search or clear one of the filters.", 13, C_MUTED, false), top(5)); results.addView(empty, top(8));
        }
    }

    private void showSaved() {
        enterScreen("saved", "");
        startPage(true, "saved"); addMasthead("saved");
        TextView eyebrow = text("THE ONES YOU’RE KEEPING AN EYE ON", 10, C_CLAY, true); eyebrow.setLetterSpacing(.1f); page.addView(eyebrow, top(25));
        TextView title = text("Saved clues", 31, C_INK, true); title.setTypeface(Typeface.create("serif", Typeface.BOLD)); page.addView(title, top(4));
        Set<String> ids = CampusStore.savedIds(this); int count = 0;
        for (CampusItem item : activeItems(CampusStore.items(this))) if (ids.contains(item.id)) { page.addView(itemCard(item), top(11)); count++; }
        if (count == 0) {
            LinearLayout empty = panel(C_SAGE, 20); empty.setPadding(dp(18), dp(18), dp(18), dp(18));
            empty.addView(text("Keep a clue close.", 18, C_INK, true));
            empty.addView(text("Tap the bookmark on a report and it’ll be waiting here.", 13, C_INK_SOFT, false), top(7));
            page.addView(empty, top(18));
        }
    }

    private void showDetail(CampusItem item) {
        enterScreen("detail", item.id);
        selectedItem = item;
        startPage(false, ""); addBackMasthead("Report details", this::navigateBack);
        LinearLayout art = panel(colorFor(item.category), 24); art.setGravity(Gravity.CENTER); art.setMinimumHeight(dp(176));
        art.addView(new IconView(this, iconFor(item.category), C_INK),
                new LinearLayout.LayoutParams(dp(56), dp(56)));
        page.addView(art, top(16));
        LinearLayout tags = row(); tags.setGravity(Gravity.CENTER_VERTICAL); LinearLayout.LayoutParams tp = top(16); page.addView(tags, tp);
        TextView kind = chip(item.type.equals("FOUND") ? "FOUND ON CAMPUS" : "LOST ON CAMPUS", true, item.type.equals("FOUND")); tags.addView(kind);
        tags.addView(text("  ·  " + item.date, 12, C_MUTED, false));
        TextView title = text(item.title, 29, C_INK, true); title.setTypeface(Typeface.create("serif", Typeface.BOLD)); page.addView(title, top(8));
        TextView category = text(item.category, 13, C_SAGE_DARK, true); page.addView(category, top(3));

        LinearLayout info = panel(C_SURFACE, 18); info.setPadding(dp(16), dp(16), dp(16), dp(16)); page.addView(info, top(17));
        info.addView(infoLine("pin", "Last seen around", item.location));
        View div = new View(this); div.setBackgroundColor(C_LINE); LinearLayout.LayoutParams divp = top(13); divp.height=dp(1); divp.bottomMargin=dp(13); info.addView(div,divp);
        info.addView(infoLine("clock", "Posted by", item.ownerName));
        TextView description = text(item.description.isEmpty() ? "No extra details were added." : item.description, 14, C_INK_SOFT, false);
        description.setLineSpacing(dp(4), 1f); page.addView(description, top(18));
        if (!item.imageUri.isEmpty()) {
            ImageView photo = new ImageView(this); photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (item.imageUri.startsWith("firestore://") || item.imageUri.startsWith("https://")) {
                FirebaseCloud.loadItemPhoto(item, photo);
            } else {
                try { photo.setImageURI(Uri.parse(item.imageUri)); } catch (Exception ignored) { }
            }
            LinearLayout.LayoutParams ph = top(14); ph.height = dp(210); page.addView(photo, ph);
        }

        if (item.type.equals("LOST")) {
            List<CampusItem> matches = possibleMatches(item);
            if (!matches.isEmpty()) {
                TextView matchTitle = text("A couple of nearby clues", 18, C_INK, true); page.addView(matchTitle, top(22));
                page.addView(text("Based on similar details and campus locations.", 12, C_MUTED, false), top(3));
                int n = Math.min(2, matches.size()); for (int i=0;i<n;i++) page.addView(itemCard(matches.get(i)), top(9));
            }
        }
        LinearLayout actions = row(); actions.setGravity(Gravity.CENTER_VERTICAL); LinearLayout.LayoutParams ap = top(22); page.addView(actions, ap);
        boolean owner = isOwner(item);
        if (!owner && "OPEN".equals(item.status)) {
            String action = item.type.equals("FOUND") ? "This might be mine" : "I found this item";
            TextView claim = button(action, C_INK, C_WHITE); actions.addView(claim, new LinearLayout.LayoutParams(0, dp(50), 1)); claim.setOnClickListener(v -> claimItem(item));
        } else if (owner) {
            TextView own = button("Update my report", C_INK, C_WHITE); actions.addView(own, new LinearLayout.LayoutParams(0, dp(50), 1)); own.setOnClickListener(v -> showEditReport(item.id));
        } else {
            TextView state = button(statusLabel(item.status), C_SAGE_DARK, C_WHITE); actions.addView(state, new LinearLayout.LayoutParams(0, dp(50), 1));
        }
        TextView save = button(CampusStore.savedIds(this).contains(item.id) ? "Saved" : "Save", C_SAGE, C_INK);
        LinearLayout.LayoutParams sv = new LinearLayout.LayoutParams(dp(94), dp(50)); sv.leftMargin = dp(9); actions.addView(save, sv);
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
        TextView eyebrow = text("A FEW DETAILS HELP A LOT", 10, C_CLAY, true); eyebrow.setLetterSpacing(.12f); page.addView(eyebrow, top(21));
        TextView heading = text(editing ? "Make a quick\nupdate." : "Let’s get it\non the map.", 29, C_INK, true); heading.setTypeface(Typeface.create("serif", Typeface.BOLD)); page.addView(heading, top(5));
        TextView note = text("Keep one identifying detail private for verification.", 12, C_INK_SOFT, false); page.addView(note, top(5));

        final String[] reportType = {initialType};
        LinearLayout toggle = panel(C_LINE, 15); toggle.setPadding(dp(4), dp(4), dp(4), dp(4)); LinearLayout.LayoutParams tglp = top(19); page.addView(toggle, tglp);
        TextView lostTab = text("I lost something", 13, C_INK, true); lostTab.setGravity(Gravity.CENTER);
        TextView foundTab = text("I found something", 13, C_INK, true); foundTab.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(41), 1); toggle.addView(lostTab, half); toggle.addView(foundTab, new LinearLayout.LayoutParams(0, dp(41), 1));
        Runnable updateToggle = () -> {
            lostTab.setBackground(shape(reportType[0].equals("LOST") ? C_SURFACE : C_LINE, 12));
            foundTab.setBackground(shape(reportType[0].equals("FOUND") ? C_SURFACE : C_LINE, 12));
            lostTab.setTextColor(reportType[0].equals("LOST") ? C_INK : C_MUTED); foundTab.setTextColor(reportType[0].equals("FOUND") ? C_INK : C_MUTED);
        };
        updateToggle.run(); lostTab.setOnClickListener(v -> { reportType[0]="LOST"; updateToggle.run(); });
        foundTab.setOnClickListener(v -> { reportType[0]="FOUND"; updateToggle.run(); });

        EditText title = field("What are we looking for?", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (editing) title.setText(editingItem.title);
        page.addView(formLabel("ITEM NAME"), top(20)); page.addView(title, top(7));
        page.addView(formLabel("CATEGORY"), top(17));
        final String[] category = {editing ? editingItem.category : "Electronics"};
        HorizontalScrollView catScroll = new HorizontalScrollView(this); catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout categories = row(); categories.setGravity(Gravity.CENTER_VERTICAL); catScroll.addView(categories);
        final ArrayList<TextView> catButtons = new ArrayList<>();
        String[] choices = {"Campus ID", "Electronics", "Keys", "Wallets", "Bags", "Books & notes", "Bottles", "Accessories", "Other"};
        for (String c : choices) {
            TextView chip = chip(c, c.equals(category[0]), false); LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, dp(34)); cp.rightMargin=dp(7); cp.bottomMargin=dp(7); categories.addView(chip, cp); catButtons.add(chip);
            chip.setOnClickListener(v -> { category[0] = c; for(int i=0;i<choices.length;i++) styleChip(catButtons.get(i), choices[i].equals(c), false); });
        }
        page.addView(catScroll, top(7));

        EditText location = field("Building, room, or campus landmark", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (editing) location.setText(editingItem.location);
        page.addView(formLabel("WHERE WAS IT?"), top(11)); page.addView(location, top(7));
        TextView date = button("◷   " + reportDate, C_SURFACE, C_INK_SOFT); date.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT); date.setPadding(dp(15),0,dp(15),0);
        page.addView(formLabel("WHEN?"), top(17)); page.addView(date, top(7)); date.setOnClickListener(v -> pickDate(date));
        EditText description = field("Color, brand, a nearby landmark — anything that helps.", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        if (editing) description.setText(editingItem.description);
        description.setGravity(Gravity.TOP | Gravity.LEFT); description.setMinLines(3); description.setMaxLines(5);
        page.addView(formLabel("A FEW MORE DETAILS"), top(17)); page.addView(description, top(7));
        photoLabel = button(editing && !editingItem.imageUri.isEmpty()
                ? "✓   Photo already attached" : "＋   Add a photo (optional)", C_SAGE, C_INK);
        page.addView(photoLabel, top(13)); photoLabel.setOnClickListener(v -> choosePhoto());
        TextView privacy = text("If it’s a found item, leave one identifying feature out of the public description. The owner can share it privately in a claim.", 11, C_MUTED, false);
        privacy.setLineSpacing(dp(3), 1f); page.addView(privacy, top(13));
        TextView submit = button(editing ? "Save changes" : "Post report", C_INK, C_WHITE); page.addView(submit, top(18));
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
    }

    private void showProfile() {
        enterScreen("profile", "");
        startPage(true, "profile"); addMasthead("profile");
        TextView eyebrow = text("YOUR CORNER OF CAMPUS", 10, C_CLAY, true); eyebrow.setLetterSpacing(.11f); page.addView(eyebrow, top(24));
        TextView title = text("A familiar face.", 29, C_INK, true); title.setTypeface(Typeface.create("serif", Typeface.BOLD)); page.addView(title, top(4));
        LinearLayout profile = panel(C_INK, 22); profile.setPadding(dp(18), dp(19), dp(18), dp(19)); LinearLayout.LayoutParams pp = top(16); page.addView(profile, pp);
        LinearLayout row = row(); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView initials = text(initials(CampusStore.profileName(this)), 18, C_INK, true); initials.setGravity(Gravity.CENTER);
        initials.setBackground(shape(C_SAGE, 40)); row.addView(initials, new LinearLayout.LayoutParams(dp(53), dp(53)));
        LinearLayout identity = column(); identity.setPadding(dp(12),0,0,0);
        identity.addView(text(CampusStore.profileName(this), 18, C_WHITE, true));
        identity.addView(text(CampusStore.profileEmail(this), 12, Color.rgb(194, 211, 194), false), top(4));
        row.addView(identity, new LinearLayout.LayoutParams(0,-2,1));
        TextView signoutTop = button("Sign out", Color.rgb(73, 104, 89), C_WHITE);
        LinearLayout.LayoutParams signoutTopParams = new LinearLayout.LayoutParams(dp(82), dp(36));
        signoutTopParams.rightMargin = dp(7); row.addView(signoutTop, signoutTopParams);
        signoutTop.setOnClickListener(v -> confirmSignOut());
        TextView edit = button("Edit", Color.rgb(51, 83, 73), C_WHITE); row.addView(edit, new LinearLayout.LayoutParams(dp(59),dp(36)));
        edit.setOnClickListener(v -> editProfile()); profile.addView(row);
        profile.addView(text("FIREBASE ACCOUNT", 9, Color.rgb(194, 211, 194), true), top(17));

        int myReports=0, myClaims=0;
        for(CampusItem item:CampusStore.items(this)) if(isOwner(item)) myReports++;
        for(CampusClaim claim:CampusStore.claims(this)) if(isClaimant(claim)) myClaims++;
        LinearLayout stats=row(); page.addView(stats, top(12)); statTile(stats, String.valueOf(myReports), "my reports", C_SURFACE); View gap=new View(this); stats.addView(gap,new LinearLayout.LayoutParams(dp(8),1)); statTile(stats,String.valueOf(myClaims),"my claims",C_CLAY_LIGHT);

        TextView manage = sectionTitle("YOUR ACTIVITY"); page.addView(manage, top(24));
        page.addView(menuRow("note", "My reports", "Update or close your campus posts", () -> showMyReports()), top(9));
        page.addView(menuRow("shield", "My claims", "See where your claim is up to", () -> showMyClaims()), top(8));
        if (isAdmin()) {
            TextView admin = sectionTitle("COMMUNITY CARE"); page.addView(admin, top(24));
            page.addView(menuRow("check", "Admin review", "Handle claims and tidy the board", () -> showAdmin()), top(9));
        }
        TextView signout = button("Sign out of this device", C_SURFACE, C_CLAY); page.addView(signout, top(23));
        signout.setOnClickListener(v -> confirmSignOut());
        bottomNote();
    }

    private void showMyReports() {
        enterScreen("my_reports", "");
        startPage(false, ""); addBackMasthead("My reports", this::navigateBack);
        TextView title=text("Things you’ve posted",29,C_INK,true); title.setTypeface(Typeface.create("serif",Typeface.BOLD)); page.addView(title,top(20));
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
        TextView eyebrow=text(item.type.equals("FOUND") ? "YOUR FOUND ITEM" : "YOUR LOST REPORT",10,C_CLAY,true); eyebrow.setLetterSpacing(.1f); page.addView(eyebrow,top(21));
        TextView title=text(item.type.equals("FOUND") ? "Who says it’s theirs?" : "Who found your item?",27,C_INK,true); title.setTypeface(Typeface.create("serif",Typeface.BOLD)); page.addView(title,top(4));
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
        card.addView(chip(claim.status.equals("VERIFIED")?"APPROVED":claim.status.equals("REJECTED")?"DECLINED":claim.status.equals("RETURNED")?"MARKED AS CLAIMED":"WAITING FOR YOUR DECISION",true,"VERIFIED".equals(claim.status)||"RETURNED".equals(claim.status)),top(8));
        card.addView(text(claim.claimantEmail,12,C_MUTED,false),top(8));
        card.addView(text("Message to you",10,C_SAGE_DARK,true),top(11));
        card.addView(text("“"+claim.message+"”",14,C_INK_SOFT,false),top(3));
        TextView conversation=button("Open inbox conversation",C_SAGE,C_INK);
        card.addView(conversation,top(11));
        conversation.setOnClickListener(v->showConversation(claim.id));
        if(("PENDING".equals(claim.status) && "OPEN".equals(item.status))
                || ("VERIFIED".equals(claim.status) && "VERIFIED".equals(item.status))) {
            LinearLayout actions=row();card.addView(actions,top(13));
            TextView claimed=button(item.type.equals("FOUND") ? "Mark as claimed" : "Mark as returned",C_INK,C_WHITE);actions.addView(claimed,new LinearLayout.LayoutParams(0,dp(43),1));
            claimed.setOnClickListener(v->markItemClaimed(item,claim));
            if("PENDING".equals(claim.status)) {
                TextView decline=button("Decline",C_CLAY_LIGHT,C_CLAY);LinearLayout.LayoutParams declineP=new LinearLayout.LayoutParams(dp(88),dp(43));declineP.leftMargin=dp(8);actions.addView(decline,declineP);
                decline.setOnClickListener(v->{updateClaimStatus(claim.id,"REJECTED");toast("Claim declined. The post stays open for other claimants.");showOwnerClaims(item.id);});
            }
        }
        return card;
    }

    private void showMyClaims() {
        enterScreen("my_claims", "");
        startPage(false, ""); addBackMasthead("My claims", this::navigateBack);
        TextView title=text("Claims in motion",29,C_INK,true); title.setTypeface(Typeface.create("serif",Typeface.BOLD)); page.addView(title,top(20));
        int count=0;
        for(CampusClaim claim:CampusStore.claims(this)) if(isClaimant(claim)) {
            CampusItem item=findItem(claim.itemId); page.addView(claimCard(claim,item,false),top(10)); count++;
        }
        if(count==0) emptyState("No claims to track", "Message the poster of a lost or found report and your conversation will appear here.");
    }

    private void showInbox() {
        enterScreen("inbox", "");
        startPage(true, "inbox"); addMasthead("inbox");
        TextView eyebrow=text("PRIVATE CONVERSATIONS",10,C_CLAY,true); eyebrow.setLetterSpacing(.1f); page.addView(eyebrow,top(22));
        TextView title=text("Your inbox.",30,C_INK,true); title.setTypeface(Typeface.create("serif",Typeface.BOLD)); page.addView(title,top(4));
        page.addView(text("Talk with the person who posted or claimed an item. Share ownership clues privately.",13,C_INK_SOFT,false),top(5));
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
            heading.addView(chip(claimStatusLabel(claim.status),true,"VERIFIED".equals(claim.status)||"RETURNED".equals(claim.status)));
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
        TextView title=text(itemTitle,23,C_INK,true);title.setTypeface(Typeface.create("serif",Typeface.BOLD));page.addView(title,top(16));
        page.addView(text((other.isEmpty()?"Campus member":other)+"  ·  "+(poster?"claimant":"poster"),13,C_INK_SOFT,false),top(4));
        page.addView(chip(claimStatusLabel(claim.status),true,"VERIFIED".equals(claim.status)||"RETURNED".equals(claim.status)),top(9));
        page.addView(text("Keep one identifying detail private and use it to confirm ownership.",12,C_MUTED,false),top(10));

        boolean canMessage="PENDING".equals(claim.status)||"VERIFIED".equals(claim.status);
        if(poster&&canMessage) {
            TextView ask=button("Ask for proof",C_CLAY_LIGHT,C_CLAY);page.addView(ask,top(12));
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
            TextView proof=button("Send proof",C_SAGE,C_INK);actions.addView(proof,new LinearLayout.LayoutParams(0,dp(42),1));
            proof.setOnClickListener(v->sendConversationDraft(claim,draft,"PROOF"));
            TextView send=button("Send",C_INK,C_WHITE);LinearLayout.LayoutParams sendP=new LinearLayout.LayoutParams(dp(78),dp(42));sendP.leftMargin=dp(7);actions.addView(send,sendP);
            send.setOnClickListener(v->sendConversationDraft(claim,draft,"TEXT"));
        } else {
            TextView send=button("Send message",C_INK,C_WHITE);actions.addView(send,new LinearLayout.LayoutParams(-1,dp(42)));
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
            LinearLayout bubble=panel(mine?C_SAGE:C_SURFACE,17);bubble.setPadding(dp(13),dp(10),dp(13),dp(10));
            String label="PROOF_REQUEST".equals(message.kind)?"PROOF REQUEST":("PROOF".equals(message.kind)?"PROOF DETAIL":message.senderName);
            bubble.addView(text(label,9,mine?C_SAGE_DARK:C_CLAY,true));
            TextView body=text(message.body,14,C_INK_SOFT,false);body.setMaxWidth(dp(260));body.setLineSpacing(dp(3),1f);bubble.addView(body,top(5));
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
        TextView eyebrow=text("CAMPUS MODERATION",10,C_CLAY,true); eyebrow.setLetterSpacing(.1f); page.addView(eyebrow,top(22));
        TextView title=text("Review with care.",29,C_INK,true); title.setTypeface(Typeface.create("serif",Typeface.BOLD)); page.addView(title,top(4));
        page.addView(text("Claims are private. Confirm ownership using a specific detail before approving a return.",13,C_INK_SOFT,false),top(5));
        page.addView(sectionTitle("PENDING CLAIMS"),top(20)); int pending=0;
        for(CampusClaim claim:CampusStore.claims(this)) if("PENDING".equals(claim.status)) { page.addView(claimCard(claim,findItem(claim.itemId),true),top(10)); pending++; }
        if(pending==0) page.addView(text("All clear — there are no claims waiting for review.",13,C_MUTED,false),top(9));
        page.addView(sectionTitle("OPEN CAMPUS REPORTS"),top(22)); int count=0;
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
        card.addView(chip(status,true,claim.status.equals("VERIFIED")||claim.status.equals("RETURNED")),top(8));
        card.addView(text(adminView ? "From " + claim.claimantName + "  ·  " + claim.claimantEmail : "For " + (item==null?"a found item":item.location),12,C_MUTED,false),top(9));
        card.addView(text(adminView ? "Message: “"+claim.message+"”" : "Your message: “"+claim.message+"”",13,C_INK_SOFT,false),top(8));
        if(adminView) {
            LinearLayout actions=row(); card.addView(actions,top(12));
            TextView accept=button("Verify ownership",C_INK,C_WHITE); actions.addView(accept,new LinearLayout.LayoutParams(0,dp(42),1));
            TextView reject=button("Decline",C_CLAY_LIGHT,C_CLAY); LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(86),dp(42));rp.leftMargin=dp(8);actions.addView(reject,rp);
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
        LinearLayout card=panel(C_SURFACE,19); card.setPadding(dp(14),dp(13),dp(13),dp(13));
        LinearLayout outer=row(); outer.setGravity(Gravity.CENTER_VERTICAL); card.addView(outer);
        LinearLayout copy=column(); outer.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout topLine=row(); topLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView type=chip(item.type.equals("FOUND")?"FOUND":"LOST",true,item.type.equals("FOUND")); topLine.addView(type);
        View flex=new View(this); topLine.addView(flex,new LinearLayout.LayoutParams(0,1,1));
        TextView saved=text(CampusStore.savedIds(this).contains(item.id)?"◆":"◇",17,C_INK_SOFT,true); saved.setGravity(Gravity.CENTER);
        topLine.addView(saved,new LinearLayout.LayoutParams(dp(30),dp(30)));
        saved.setOnClickListener(v->{CampusStore.toggleSaved(this,item.id);saved.setText(CampusStore.savedIds(this).contains(item.id)?"◆":"◇");toast(CampusStore.savedIds(this).contains(item.id)?"Saved for later.":"Removed from saved.");});
        copy.addView(topLine);
        TextView title=text(item.title,16,C_INK,true); title.setMaxLines(2); copy.addView(title,top(3));
        LinearLayout where=row(); where.setGravity(Gravity.CENTER_VERTICAL);
        where.addView(new IconView(this,"pin",C_SAGE_DARK),new LinearLayout.LayoutParams(dp(14),dp(14)));
        TextView location=text(item.location+"  ·  "+item.date,11,C_MUTED,false); location.setSingleLine(true); location.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams wh=new LinearLayout.LayoutParams(0,-2,1);wh.leftMargin=dp(4);where.addView(location,wh);copy.addView(where,top(7));
        if("CLAIM_PENDING".equals(item.status)||"VERIFIED".equals(item.status)||"RETURNED".equals(item.status)||"CLOSED".equals(item.status)) copy.addView(chip(statusLabel(item.status),true,item.status.equals("VERIFIED")||item.status.equals("RETURNED")),top(7));
        LinearLayout art=panel(colorFor(item.category),15); art.setGravity(Gravity.CENTER);
        art.addView(new IconView(this,iconFor(item.category),C_INK),
                new LinearLayout.LayoutParams(dp(38),dp(38)));
        LinearLayout.LayoutParams artp=new LinearLayout.LayoutParams(dp(63),dp(69));artp.leftMargin=dp(11);outer.addView(art,artp);
        card.setOnClickListener(v->showDetail(item));
        return card;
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
        LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,dp(48));hp.bottomMargin=dp(2);page.addView(head,hp);
        head.addView(new BrandMark(this),new LinearLayout.LayoutParams(dp(38),dp(38)));
        LinearLayout brand=column();brand.setPadding(dp(9),0,0,0);brand.addView(text("CampusFind",16,C_INK,true));brand.addView(text("THE CAMPUS LOST & FOUND",8,C_MUTED,true));head.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView avatar=text(initials(CampusStore.profileName(this)),12,C_INK,true);avatar.setGravity(Gravity.CENTER);avatar.setBackground(shape(C_SAGE,40));head.addView(avatar,new LinearLayout.LayoutParams(dp(38),dp(38)));avatar.setOnClickListener(v->showProfile());
    }

    private void addBackMasthead(String title,Runnable back) {
        LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,dp(48));hp.bottomMargin=dp(1);page.addView(head,hp);
        TextView arrow=text("‹",34,C_INK,true);arrow.setGravity(Gravity.CENTER);head.addView(arrow,new LinearLayout.LayoutParams(dp(38),dp(42)));arrow.setOnClickListener(v->back.run());
        TextView name=text(title,15,C_INK,true);LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,-2,1);np.leftMargin=dp(7);head.addView(name,np);
        TextView mark=text("CF",10,C_SAGE_DARK,true);mark.setGravity(Gravity.CENTER);mark.setBackground(shape(C_SAGE,40));head.addView(mark,new LinearLayout.LayoutParams(dp(35),dp(35)));
    }

    private LinearLayout makeBottomNav(String selected) {
        LinearLayout bar=row();bar.setGravity(Gravity.CENTER);bar.setBackground(shape(C_SURFACE,0));bar.setPadding(dp(7),dp(7),dp(7),dp(5));
        GradientDrawable bg=shape(C_SURFACE,0);bg.setStroke(dp(1),C_LINE);bar.setBackground(bg);
        bar.addView(navItem("home","Home","home",selected));bar.addView(navItem("search","Search","search",selected));
        bar.addView(navItem("chat","Inbox","inbox",selected));bar.addView(navItem("bookmark","Saved","saved",selected));bar.addView(navItem("person","You","profile",selected));
        return bar;
    }

    private View navItem(String icon,String label,String key,String selected) {
        boolean active=key.equals(selected);LinearLayout item=column();item.setGravity(Gravity.CENTER);item.setPadding(0,dp(3),0,dp(1));
        LinearLayout iconWrap=panel(active?C_SAGE:C_SURFACE,14);iconWrap.setGravity(Gravity.CENTER);iconWrap.addView(new IconView(this,icon,active?C_INK:C_MUTED));
        item.addView(iconWrap,new LinearLayout.LayoutParams(dp(42),dp(29)));
        TextView caption=text(label,10,active?C_INK:C_MUTED,active);caption.setGravity(Gravity.CENTER);item.addView(caption,top(2));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(53),1);item.setLayoutParams(p);
        item.setOnClickListener(v->{switch(key){case "home":showHome();break;case "search":showBrowse("");break;case "inbox":showInbox();break;case "saved":showSaved();break;case "profile":showProfile();break;}});
        return item;
    }

    private LinearLayout searchBar(String hint) {
        LinearLayout bar=row();bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(dp(14),0,dp(12),0);bar.setBackground(shape(C_SURFACE,15));
        bar.addView(new IconView(this,"search",C_SAGE_DARK),new LinearLayout.LayoutParams(dp(19),dp(19)));
        TextView label=text(hint,13,C_MUTED,false);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(10);bar.addView(label,lp);
        TextView go=text("↗",20,C_CLAY,true);go.setGravity(Gravity.CENTER);bar.addView(go,new LinearLayout.LayoutParams(dp(28),dp(36)));
        bar.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(50)));return bar;
    }

    private void addCategoryChips() {
        HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips=row();chips.setGravity(Gravity.CENTER_VERTICAL);
        String[] choices={"Everything","Campus ID","Electronics","Keys","Wallets","Bags","Books & notes","Bottles","Accessories","Other"};
        for(String choice:choices) {
            TextView c=chip(choice,categoryFilter.equals(choice),false);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(34));p.rightMargin=dp(7);chips.addView(c,p);
            c.setOnClickListener(v->{categoryFilter=choice;showBrowse(browseQuery);});
        }
        scroll.addView(chips);page.addView(scroll,top(8));
    }

    private void sectionHeader(String title,String action,Runnable click) {
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams hp=top(24);page.addView(header,hp);
        header.addView(text(title,19,C_INK,true),new LinearLayout.LayoutParams(0,-2,1));TextView more=text(action+"  ›",12,C_CLAY,true);header.addView(more);more.setOnClickListener(v->click.run());
    }

    private TextView sectionTitle(String label) {
        TextView title=text(label,10,C_MUTED,true);title.setLetterSpacing(.11f);return title;
    }

    private void statTile(LinearLayout parent,String value,String label,int color) {
        LinearLayout tile=panel(color,16);tile.setPadding(dp(13),dp(12),dp(11),dp(11));
        tile.addView(text(value,22,C_INK,true));tile.addView(text(label,11,C_INK_SOFT,false),top(2));
        parent.addView(tile,new LinearLayout.LayoutParams(0,dp(65),1));
    }

    private View menuRow(String icon,String title,String subtitle,Runnable action) {
        LinearLayout row=panel(C_SURFACE,16);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(13),dp(12),dp(13),dp(12));
        LinearLayout iconBox=panel(C_SAGE,13);iconBox.setGravity(Gravity.CENTER);iconBox.addView(new IconView(this,icon,C_INK));row.addView(iconBox,new LinearLayout.LayoutParams(dp(39),dp(39)));
        LinearLayout copy=column();copy.setPadding(dp(11),0,0,0);copy.addView(text(title,14,C_INK,true));copy.addView(text(subtitle,11,C_MUTED,false),top(3));row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(text("›",23,C_MUTED,true));row.setOnClickListener(v->action.run());return row;
    }

    private LinearLayout infoLine(String icon,String label,String value) {
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout mark=panel(C_SAGE,12);mark.setGravity(Gravity.CENTER);mark.addView(new IconView(this,icon,C_INK));line.addView(mark,new LinearLayout.LayoutParams(dp(35),dp(35)));
        LinearLayout copy=column();copy.setPadding(dp(10),0,0,0);copy.addView(text(label,10,C_MUTED,true));copy.addView(text(value,14,C_INK,true),top(2));line.addView(copy);return line;
    }

    private void emptyState(String title,String detail) {
        LinearLayout empty=panel(C_SURFACE,18);empty.setPadding(dp(17),dp(18),dp(17),dp(18));empty.addView(text(title,17,C_INK,true));empty.addView(text(detail,13,C_MUTED,false),top(6));page.addView(empty,top(17));
    }

    private void bottomNote() {
        TextView note=text("A small campus. A lot of good people.",11,C_MUTED,false);note.setGravity(Gravity.CENTER);page.addView(note,top(23));
    }

    private TextView formLabel(String label) { TextView t=text(label,10,C_MUTED,true);t.setLetterSpacing(.11f);return t; }

    private TextView chip(String label,boolean selected,boolean found) {
        TextView chip=text(label,10,selected?C_INK:(found?C_SAGE_DARK:C_MUTED),true);chip.setGravity(Gravity.CENTER);chip.setPadding(dp(10),0,dp(10),0);
        chip.setBackground(shape(selected?C_SAGE:(found?C_SAGE:C_SURFACE),12));return chip;
    }

    private void styleChip(TextView view,boolean selected,boolean found) {
        view.setTextColor(selected?C_INK:(found?C_SAGE_DARK:C_MUTED));view.setBackground(shape(selected?C_SAGE:(found?C_SAGE:C_SURFACE),12));
    }

    private TextView button(String label,int background,int foreground) {
        TextView t=text(label,13,foreground,true);t.setGravity(Gravity.CENTER);t.setBackground(shape(background,15));t.setMinHeight(dp(44));return t;
    }

    private LinearLayout smallAction(String label,int background,int foreground,String icon) {
        LinearLayout holder=row();holder.setGravity(Gravity.CENTER);holder.setBackground(shape(background,13));
        TextView text=text(label,11,foreground,true);holder.addView(text);
        if(icon!=null){TextView trailing=text(icon.equals("plus")?" +":"  ›",13,foreground,true);holder.addView(trailing);}
        holder.setClickable(true);return holder;
    }

    private EditText field(String hint,int inputType) {
        EditText e=new EditText(this);e.setSingleLine((inputType&InputType.TYPE_TEXT_FLAG_MULTI_LINE)==0);e.setTextSize(14);e.setTextColor(C_INK);e.setHintTextColor(C_MUTED);e.setHint(hint);e.setInputType(inputType);e.setPadding(dp(14),dp(11),dp(14),dp(11));
        GradientDrawable bg=shape(C_SURFACE,14);bg.setStroke(dp(1),C_LINE);e.setBackground(bg);e.setMinHeight(dp(49));return e;
    }

    private TextView text(String value,float size,int color,boolean bold) {
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(bold?Typeface.create("sans-serif-medium",Typeface.NORMAL):Typeface.create("sans-serif",Typeface.NORMAL));t.setIncludeFontPadding(true);return t;
    }

    private LinearLayout row() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l; }
    private LinearLayout column() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l; }
    private LinearLayout panel(int color,int radius) { LinearLayout l=column();l.setBackground(shape(color,radius));return l; }
    private GradientDrawable shape(int color,int radius) { GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g; }
    private LinearLayout.LayoutParams top(int amount) { LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(amount);return p; }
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
    private int colorFor(String category) {
        String normalized = category == null ? "" : category.toLowerCase(Locale.ROOT);
        if(normalized.contains("id"))return Color.rgb(221,235,218);
        if(normalized.contains("electronics"))return Color.rgb(225,231,237);
        if(normalized.contains("wallet"))return Color.rgb(244,225,209);
        if(normalized.contains("book"))return Color.rgb(237,229,206);
        if(normalized.contains("bottle"))return Color.rgb(219,234,228);
        if(normalized.contains("access"))return Color.rgb(242,226,217);
        if(normalized.contains("bag"))return Color.rgb(233,226,211);
        return Color.rgb(232,233,215);
    }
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
            paint.setStyle(Paint.Style.FILL);paint.setColor(C_INK);c.drawCircle(cx,cy,s*.49f,paint);
            paint.setColor(C_PAPER);Path box=new Path();box.moveTo(cx,cy-s*.27f);box.lineTo(cx+s*.23f,cy-s*.14f);box.lineTo(cx+s*.23f,cy+s*.18f);box.lineTo(cx,cy+s*.31f);box.lineTo(cx-s*.23f,cy+s*.18f);box.lineTo(cx-s*.23f,cy-s*.14f);box.close();c.drawPath(box,paint);
            paint.setColor(C_CLAY);c.drawCircle(cx,cy-s*.01f,s*.075f,paint);Path pin=new Path();pin.moveTo(cx-s*.045f,cy+s*.05f);pin.lineTo(cx+s*.045f,cy+s*.05f);pin.lineTo(cx,cy+s*.16f);pin.close();c.drawPath(pin,paint);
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
                case "spark":path.reset();path.moveTo(12,2);path.lineTo(14.5f,9.5f);path.lineTo(22,12);path.lineTo(14.5f,14.5f);path.lineTo(12,22);path.lineTo(9.5f,14.5f);path.lineTo(2,12);path.lineTo(9.5f,9.5f);path.close();p.setStyle(Paint.Style.FILL);canvas.drawPath(path,p);break;
                case "card":canvas.drawRoundRect(3,4,21,20,2,2,p);line(canvas,3,9,21,9);canvas.drawCircle(8,14,1.5f,p);line(canvas,12,13,18,13);line(canvas,12,16,17,16);break;
                case "bag":canvas.drawRoundRect(4,8,20,21,2,2,p);path.reset();path.moveTo(8,8);path.cubicTo(8,2,16,2,16,8);canvas.drawPath(path,p);line(canvas,8,12,8,14);line(canvas,16,12,16,14);break;
                default:canvas.drawCircle(12,12,8,p);line(canvas,8,12,16,12);line(canvas,12,8,12,16);break;
            }
            canvas.restore();
        }
    }
}
