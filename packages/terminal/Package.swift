// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "CapacitorCommunityStripeTerminal",
    platforms: [.iOS(.v16)],
    products: [
        .library(
            name: "CapacitorCommunityStripeTerminal",
            targets: ["StripeTerminalPlugin"])
    ],
    dependencies: [
        .package(url: "https://github.com/ionic-team/capacitor.git", from: "9.0.0-rc.1"),
        .package(url: "https://github.com/stripe/stripe-terminal-ios.git", .upToNextMinor(from: "5.8.0"))
    ],
    targets: [
        .target(
            name: "StripeTerminalPlugin",
            dependencies: [
                .product(name: "Capacitor", package: "capacitor"),
                .product(name: "StripeTerminal", package: "stripe-terminal-ios")
            ],
            path: "ios/Sources/StripeTerminalPlugin"),
        .testTarget(
            name: "StripeTerminalPluginTests",
            dependencies: ["StripeTerminalPlugin"],
            path: "ios/Tests/StripeTerminalPluginTests")
    ]
)
