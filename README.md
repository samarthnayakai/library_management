# Library Management

Library Management is a native Android app written in Java for keeping a book catalog and recording checkouts and returns. It stores records locally in SQLite and works offline.

## Install or build

Install [Library-Management.apk](Library-Management.apk) on Android 8.0 (API 26) or newer. To build from source, open the project in Android Studio with JDK 17 or 21 and Android SDK Platform 35. Run the `app` configuration or use the Gradle wrapper.

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
```

On macOS or Linux, use `./gradlew :app:assembleDebug :app:lintDebug`. The build writes the APK to `app/build/outputs/apk/debug/app-debug.apk`.

## Use the app

1. In **Books**, add a title with an author, a unique book code, and the number of copies. You can also load four sample titles into an empty catalog. Search by title, author, or code.
2. Choose **Check out** beside a book with a copy available. Enter a borrower name or member ID. Checkout uses the device's local date and sets the due date 14 days later.
3. In **Loans**, review due dates and overdue books. Choose **Record return** to close a loan and make the copy available again.
4. In **History**, review completed loans with their checkout, due, and return dates.

The catalog prevents checkout when all copies are on loan and prevents reducing the copy count below the number currently checked out. Books linked to a loan stay in the catalog to preserve those records.
