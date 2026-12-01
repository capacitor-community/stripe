// swift-tools-version: 5.9
import PackageDescription

// DO NOT MODIFY THIS FILE - managed by Capacitor CLI commands
let package = Package(
    name: "CapApp-SPM",
    platforms: [.iOS(.v16)],
    products: [
        .library(
            name: "CapApp-SPM",
            targets: ["CapApp-SPM"])
    ],
    dependencies: [
        .package(name: "capacitor-ios", path: "../../../node_modules/@capacitor/ios"),
        .package(name: "CapacitorCommunityStripe", path: "../../../node_modules/@capacitor-community/stripe"),
        .package(name: "CapacitorCommunityStripeBilling", path: "../../../node_modules/@capacitor-community/stripe-billing"),
        .package(name: "CapacitorCommunityStripeIdentity", path: "../../../node_modules/@capacitor-community/stripe-identity"),
        .package(name: "CapacitorCommunityStripeTerminal", path: "../../../node_modules/@capacitor-community/stripe-terminal")
    ],
    targets: [
        .target(
            name: "CapApp-SPM",
            dependencies: [
                .product(name: "Capacitor", package: "capacitor-ios"),
                .product(name: "CapacitorCommunityStripe", package: "CapacitorCommunityStripe"),
                .product(name: "CapacitorCommunityStripeBilling", package: "CapacitorCommunityStripeBilling"),
                .product(name: "CapacitorCommunityStripeIdentity", package: "CapacitorCommunityStripeIdentity"),
                .product(name: "CapacitorCommunityStripeTerminal", package: "CapacitorCommunityStripeTerminal")
            ]
        )
    ]
)
