---
title: 'Configuration'
code: []
scrollActiveLine: []
---

Install Stripe Identity and synchronize the native Capacitor projects.

```bash
npm install --save-exact @capacitor-community/stripe-identity@9.0.0-0
npx cap sync
```

For a Capacitor 8 app, install the v8 plugin with `npm install @capacitor-community/stripe-identity@8`, then run the same sync command.

`@capacitor-community/stripe-identity` v9 presents Stripe Identity Verification Sheet on iOS, Android, and Web.

| Requirement             | Minimum |
| ----------------------- | ------- |
| Capacitor               | 9.0.0   |
| iOS                     | 16.0    |
| Android `minSdkVersion` | 26      |

## Web configuration

No additional native project steps are necessary. Call `initialize` with a publishable key before `create` and `present` when running on the web. Native platforms resolve `initialize` without using that key.

## iOS configuration

Add `NSCameraUsageDescription` to `Info.plist` with a message explaining why your app needs camera access. See [Stripe's iOS camera authorization guide](https://stripe.com/docs/identity/verify-identity-documents?platform=ios&type=new-integration#set-up-camera-authorization).

The iOS implementation reads the primary app icon from `Info.plist` (`CFBundleIcons` → `CFBundlePrimaryIcon` → `CFBundleIconFiles`) and passes the first file name to Stripe Identity as `brandLogo`. `create` rejects and emits `FailedToLoad` when those keys are missing, with the message `CFBundleIcons or CFBundlePrimaryIcon or CFBundleIconFiles is not found. You should check ios image assets`.

Keep a primary App Icon in the iOS asset catalog so Xcode writes `CFBundleIconFiles`. An app without that icon catalog cannot create the sheet.

## Android configuration

Use a Material Components theme in `android/app/src/main/res/values/styles.xml`:

```xml:android/app/src/main/res/values/styles.xml
<style name="AppTheme" parent="Theme.MaterialComponents.DayNight">
  <!-- Your existing theme items -->
</style>
```

Any Material Components parent theme can be used. See [Material Components theming](https://m2.material.io/develop/android/theming/dark/) and [Stripe's Android Material theme guide](https://stripe.com/docs/identity/verify-identity-documents?platform=android&type=new-integration#set-up-material-theme).

The Android implementation uses the application `ic_launcher` mipmap as the Identity Verification Sheet icon. No extra icon configuration is required beyond a standard launcher icon.
