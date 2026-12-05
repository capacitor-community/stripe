---
title: "Initialize to your project"
code: []
scrollActiveLine: []
---

Import `Stripe` and call `initialize` with a [publishable key](https://dashboard.stripe.com/apikeys) before you create or present payment UI in each JavaScript runtime.

```ts
import { Stripe } from '@capacitor-community/stripe';

export async function initialize(): Promise<void> {
  await Stripe.initialize({
    publishableKey: 'Your Publishable Key',
  });
}
```

<!-- !::initialize:: -->

<!-- !::StripeInitializationOptions:: -->

Create a publishable key in the [Stripe Dashboard](https://dashboard.stripe.com/register). Never ship the secret key to the client.

## Stripe Connect

Set optional `stripeAccount` to make plugin API calls for a [connected account](https://stripe.com/docs/connect/authentication).

```ts
await Stripe.initialize({
  publishableKey: 'Your Publishable Key',
  stripeAccount: 'acct_xxxxxxxxxxxxx',
});
```

On iOS, to switch back to the platform account in the same app session, call `await Stripe.initialize({ publishableKey })` with the platform's publishable key and omit `stripeAccount` before creating the next payment UI.

On Android, Google Pay can also read `com.getcapacitor.community.stripe.stripe_account` from application metadata. See [Google Pay](https://docs.rdlabo.dev/projects/capacitor-stripe/docs/google-pay).

## Redirect-based payment methods on iOS

Payment methods that leave your app for authentication, such as PayPal and some bank payment methods, require a return URL. On iOS, Stripe does not offer otherwise eligible redirect-based payment methods in PaymentSheet or PaymentFlow when `returnURL` is not configured. See Stripe's [iOS return URL guide](https://docs.stripe.com/payments/mobile/accept-payment?platform=ios#ios-set-up-return-url).

Register a custom URL scheme for your app in `ios/App/App/Info.plist`. Replace `your-app` with a scheme unique to your application:

```xml plist:ios/App/App/Info.plist
<key>CFBundleURLTypes</key>
<array>
  <dict>
    <key>CFBundleTypeRole</key>
    <string>Editor</string>
    <key>CFBundleURLName</key>
    <string>$(PRODUCT_BUNDLE_IDENTIFIER)</string>
    <key>CFBundleURLSchemes</key>
    <array>
      <string>your-app</string>
    </array>
  </dict>
</array>
```

Pass a URL using that scheme to `createPaymentSheet` or `createPaymentFlow`, then forward matching app-open events to Stripe:

```ts
import { App } from '@capacitor/app';
import { Stripe } from '@capacitor-community/stripe';

const STRIPE_RETURN_URL = 'your-app://stripe-redirect';

await App.addListener('appUrlOpen', async ({ url }) => {
  if (url.startsWith(STRIPE_RETURN_URL)) {
    await Stripe.handleURLCallback({ url });
  }
});

await Stripe.createPaymentSheet({
  paymentIntentClientSecret,
  returnURL: STRIPE_RETURN_URL,
});
```

Use the same setup with `createPaymentFlow` and `EmbeddedPaymentElement.create()`. The custom scheme in `Info.plist`, the scheme in `returnURL`, and the URL checked by the listener must match. Payment-method availability also depends on the Intent, currency, country, Stripe account, Dashboard settings, and Stripe SDK support.

### handleURLCallback

`handleURLCallback` is iOS only. It passes the incoming return URL to the Stripe SDK so redirect-based authentication can finish and the browser can close.

<!-- !::handleURLCallback:: -->

<!-- !::StripeURLHandlingOptions:: -->

The method is not implemented on Android or web. Only pass matching Stripe return URLs to it. If Stripe does not handle the URL, the promise rejects and you should continue with your normal deep-link handling.

## Example

### Angular

Use an awaited `provideAppInitializer` at application startup. See the complete [Angular startup example](https://docs.rdlabo.dev/projects/capacitor-stripe/docs/angular). Starting initialization with `void` in a component constructor can let payment actions run before the plugin is ready.

### React

`CapacitorStripeProvider` initializes the plugin for you. See [React](https://docs.rdlabo.dev/projects/capacitor-stripe/docs/react).
