import Capacitor
import StripePaymentSheet
import XCTest
@testable import StripePlugin

@MainActor
final class StripeInitializationTests: XCTestCase {
    func testInitializeClearsPreviousAccount() throws {
        let client = STPAPIClient.shared
        let previous = (StripeAPI.defaultPublishableKey, client.stripeAccount, client.appInfo)
        defer { (StripeAPI.defaultPublishableKey, client.stripeAccount, client.appInfo) = previous }

        for account in [nil, ""] {
            client.stripeAccount = "acct_previous"
            var options = ["publishableKey": "pk_test_example"]
            options["stripeAccount"] = account
            let call = try XCTUnwrap(CAPPluginCall(
                callbackId: "test", methodName: "initialize", options: options,
                success: { _, _ in }, error: { _ in XCTFail("initialize rejected") }
            ))
            StripePlugin().initialize(call)
            XCTAssertNil(client.stripeAccount)
        }
    }
}
