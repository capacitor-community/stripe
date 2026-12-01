// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "CapacitorCommunityStripe",
    platforms: [.iOS(.v16)],
    products: [
        .library(
            name: "CapacitorCommunityStripe",
            targets: ["StripePlugin"])
    ],
    dependencies: [
        .package(url: "https://github.com/ionic-team/capacitor.git", from: "9.0.0"),
        .package(url: "https://github.com/webview-native-ui/engine.git", exact: "1.1.0"),
        .package(url: "https://github.com/stripe/stripe-ios-spm.git", .upToNextMinor(from: "26.16.1"))
    ],
    targets: [
        .target(
            name: "StripePlugin",
            dependencies: [
                .product(name: "Capacitor", package: "capacitor"),
                .product(name: "WebViewNativeUIEngine", package: "engine"),
                .product(name: "StripePaymentSheet", package: "stripe-ios-spm"),
                .product(name: "StripeApplePay", package: "stripe-ios-spm")
            ],
            path: "ios/Sources/StripePlugin"),
        .testTarget(
            name: "StripePluginTests",
            dependencies: ["StripePlugin"],
            path: "ios/Tests/StripePluginTests")
    ]
)
