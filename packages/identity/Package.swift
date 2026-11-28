// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "CapacitorCommunityStripeIdentity",
    platforms: [.iOS(.v16)],
    products: [
        .library(
            name: "CapacitorCommunityStripeIdentity",
            targets: ["StripeIdentityPlugin"])
    ],
    dependencies: [
        .package(url: "https://github.com/ionic-team/capacitor.git", from: "9.0.0-rc.1"),
        .package(url: "https://github.com/stripe/stripe-ios-spm.git", .upToNextMinor(from: "26.15.1"))
    ],
    targets: [
        .target(
            name: "StripeIdentityPlugin",
            dependencies: [
                .product(name: "Capacitor", package: "capacitor"),
                .product(name: "StripeIdentity", package: "stripe-ios-spm")
            ],
            path: "ios/Sources/StripeIdentityPlugin"),
        .testTarget(
            name: "StripeIdentityPluginTests",
            dependencies: ["StripeIdentityPlugin"],
            path: "ios/Tests/StripeIdentityPluginTests")
    ]
)
