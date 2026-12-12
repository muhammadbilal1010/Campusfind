# CampusFind

CampusFind is a Java Android prototype for reporting, finding, and returning items around a university campus.

## Open and run

1. Open this folder in Android Studio.
2. Let Gradle sync, then run the `app` configuration on an emulator or Android phone.
3. The project targets Android API 34 and uses Java 11 language features.

<<<<<<< HEAD
The home feed starts empty so only items submitted by users appear. Create a profile with any valid email to try the student flow. Use `admin@campusfind.test` to preview the local admin review screen.
=======
The home feed is preloaded with sample campus listings. Create a profile with any valid email to try the student flow. Use `admin@campusfind.test` to preview the local admin review screen.
>>>>>>> bb0205b802dd9361823739d88a48f4156c40a7ed

## What works in this prototype

- Create lost and found reports, choose a campus location and date, and optionally attach a photo.
- Browse by report type or category, and search across titles, descriptions, and locations.
- Save reports, see likely lost/found pairs using category, keyword, location, and date clues, and submit private ownership claims.
- Review claims, verify ownership, mark items returned, and remove listings in the demo admin screen.
- Keep the profile, reports, saved items, and claims on the device between app launches.

The current sign-in and admin controls are for a classroom demo only. There is no Firebase project configuration in this folder, so data is stored locally with Android SharedPreferences. Add your university Firebase project's `google-services.json`, Firebase Authentication, Firestore, and server-side admin rules before using shared accounts or real campus data. Never rely on the prototype's local admin email check for production permissions.

## Design direction

The visual system uses a paper, forest-green, sage, and clay palette; editorial serif headlines; and item cards with category-specific illustrations. The campus-specific report and browse flows take cues from [Calvin Finds](https://harrygu.art/calvin-finds.html), while the Android navigation, search, and card patterns follow [Material Design 3 guidance](https://m3.material.io/components/app-bars/).
