# CampusFind

CampusFind is a Java Android prototype for reporting, finding, and returning items around a university campus.

## Open and run

1. Connect the Firebase project by following **Firebase setup** below.
2. Open this folder in Android Studio and let Gradle sync.
3. Run the `app` configuration on an emulator or Android phone with internet access.
4. The project targets Android API 34 and uses Java 11 language features.

## What works in this prototype

- Create lost and found reports, choose a campus location and date, and optionally attach a photo.
- Browse by report type or category, and search across titles, descriptions, and locations.
- Save reports, see likely lost/found pairs using category, keyword, location, and date clues, and submit private ownership claims.
- Review claims, verify ownership, mark items returned, and remove listings in the admin review dashboard.
- Create accounts and sign in with verified Firebase email/password authentication, including verification and password-reset emails.
- Save user profiles, campus reports, and private claim messages in Cloud Firestore and receive live updates while the app is connected.
- Keep a per-account local cache so the campus board can still display its most recently loaded data offline.

## Firebase setup

1. In the [Firebase console](https://console.firebase.google.com/), create a project, then add an Android app with package name `com.campusfind`.
2. Download that app's `google-services.json` and put it in this project's `app/` folder. Keep the file private; it is ignored by Git.
3. In **Authentication → Sign-in method**, enable **Email/Password**. New accounts must verify their email before accessing the app or Firestore.
4. In **Firestore Database**, create a database. Publish the contents of `firestore.rules` as the database's rules.
5. Deploy `firestore.indexes.json` as well. It defines the index used to load a poster's claim messages. The included `firebase.json` can be used with the Firebase CLI (`firebase deploy --only firestore`).
6. Sync Gradle and run the app. A new account can create a report; a second account on another device can claim it, and the poster sees the private message in their claim requests.

The UI will show setup instructions until `app/google-services.json` is present. The included Firestore rules let signed-in users read campus reports, restrict each report to its author for edits, and keep claim messages visible only to the claimant, the poster, or an administrator with a server-issued `admin` custom claim. The old local demo reports are no longer seeded; reports previously created on this phone are imported for the matching email account at its first Firebase sign-in.

Account credentials appear in Firebase Console under **Authentication → Users**. Firestore profile documents are under **Firestore Database → Data → users**; campus reports use **items**, and private claim messages use **claims**. The app does not include Firebase Analytics, so Analytics is not where account registrations or Firestore documents appear.

Photos selected from the phone remain local for now; Cloud Storage has not been configured. Claim messages are delivered to the poster's in-app claim inbox through Firestore. A push notification while CampusFind is closed would need a separate trusted notification service.

## Design direction

The visual system uses a paper, forest-green, sage, and clay palette; editorial serif headlines; and item cards with category-specific illustrations. The campus-specific report and browse flows take cues from [Calvin Finds](https://harrygu.art/calvin-finds.html), while the Android navigation, search, and card patterns follow [Material Design 3 guidance](https://m3.material.io/components/app-bars/).
