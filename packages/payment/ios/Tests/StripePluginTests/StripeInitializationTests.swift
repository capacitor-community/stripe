import Capacitor
import StripePaymentSheet
import XCTest
@testable import StripePlugin

@MainActor
final class StripeInitializationTests: XCTestCase {
    func testReinitializingReplacesOrClearsConnectedAccount() throws {
        let client = STPAPIClient.shared
        let originalKey = StripeAPI.defaultPublishableKey
        let originalAccount = client.stripeAccount
        let originalAppInfo = client.appInfo
        defer {
            StripeAPI.defaultPublishableKey = originalKey
            client.stripeAccount = originalAccount
            client.appInfo = originalAppInfo
        }

        let plugin = StripePlugin()
        func initialize(account: String?) throws {
            var options = ["publishableKey": "pk_test_example"]
            options["stripeAccount"] = account
            let call = try XCTUnwrap(CAPPluginCall(
                callbackId: "test", methodName: "initialize", options: options,
                success: { _, _ in }, error: { _ in XCTFail("initialize rejected a valid call") }
            ))
            plugin.initialize(call)
        }

        try initialize(account: "acct_first")
        XCTAssertEqual(client.stripeAccount, "acct_first")
        try initialize(account: "acct_second")
        XCTAssertEqual(client.stripeAccount, "acct_second")
        try initialize(account: nil)
        XCTAssertNil(client.stripeAccount, "Omitting stripeAccount should select the platform")

        try initialize(account: "acct_first")
        XCTAssertEqual(client.stripeAccount, "acct_first")
        try initialize(account: "")
        XCTAssertNil(client.stripeAccount, "An empty stripeAccount should select the platform")
    }
}
