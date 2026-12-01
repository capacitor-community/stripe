import XCTest
import StripeTerminal
@testable import StripeTerminalPlugin

final class StripeTerminalTests: XCTestCase {
    func testSimulatorUpdateScenarios() {
        XCTAssertNil(TerminalMappers.mapToTestReaderUpdate("NONE"))
        XCTAssertEqual(TerminalMappers.mapToTestReaderUpdate("UPDATE_AVAILABLE")?.updateType, .available)
        XCTAssertEqual(TerminalMappers.mapToTestReaderUpdate("REQUIRED")?.updateType, .required)
        XCTAssertEqual(TerminalMappers.mapToTestReaderUpdate("LOW_BATTERY")?.updateType, .lowBattery)
        XCTAssertEqual(TerminalMappers.mapToTestReaderUpdate("LOW_BATTERY_SUCCEED_CONNECT")?.updateType, .lowBatterySucceedConnect)
    }
}
