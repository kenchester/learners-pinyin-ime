import XCTest

/// Drives the real keyboard in the Simulator: switches to it with the globe key, types, and saves screenshots
/// into $TEST_RUNNER_SHOT_DIR (default: the temporary directory).
final class KeyboardUITests: XCTestCase {
    var app: XCUIApplication!

    /// Keyboard keys, cards and pills are different element types depending on traits; match by id or label.
    private func el(_ id: String) -> XCUIElement { app.descendants(matching: .any)[id].firstMatch }

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launch()
        let field = app.textFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.tap()
        // Cycle the system's "next keyboard" key until ours is showing.
        for _ in 0..<5 where !el("key-space").waitForExistence(timeout: 2) {
            let globe = app.descendants(matching: .any)["Next keyboard"].firstMatch
            guard globe.waitForExistence(timeout: 3) else { break }
            globe.tap()
        }
        if !el("key-space").exists {
            shot("00-failure")
            print("KEYBOARD-DEBUG", app.keyboards.firstMatch.debugDescription)
        }
        XCTAssertTrue(el("key-space").waitForExistence(timeout: 5), "Learner's Pinyin keyboard did not appear")
        // The dictionary loads in the background.
        sleep(2)
    }

    private func shot(_ name: String) {
        let dir = ProcessInfo.processInfo.environment["SHOT_DIR"] ?? NSTemporaryDirectory()
        let png = XCUIScreen.main.screenshot().pngRepresentation
        try? png.write(to: URL(fileURLWithPath: dir).appendingPathComponent("\(name).png"))
    }

    private func type(_ s: String) {
        for c in s {
            let k = el("key-\(c)")
            XCTAssertTrue(k.exists, "no key \(c)")
            k.tap()
        }
    }

    private var composing: String { el("composing").label }

    func testTypeAndPick() {
        shot("01-keyboard")
        type("tianqi")
        XCTAssertEqual(composing, "tian'qi")
        let card = el("card-天气")
        XCTAssertTrue(card.waitForExistence(timeout: 3))
        shot("02-tianqi")
        card.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.2)).tap()  // top half picks
        XCTAssertEqual(app.textFields.firstMatch.value as? String, "天气")
        shot("03-picked")
    }

    func testMoreDrawerAndDeck() {
        type("cesuo")
        let card = el("card-厕所")
        XCTAssertTrue(card.waitForExistence(timeout: 3))
        shot("04-cesuo")
        card.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.85)).tap()  // bottom half opens More
        sleep(1)
        shot("05-more")
        XCTAssertTrue(el("★ In deck").exists)
        el("✕").tap()
        el("Deck").tap()
        sleep(1)
        shot("06-deck")
    }

    func testToneModeAndEnglish() {
        el("Tone").tap()
        type("tian")
        shot("07-tone")
        el("Tone").tap()
        el("EN→中").tap()
        type("increase")
        XCTAssertTrue(el("card-增加").waitForExistence(timeout: 3))
        shot("08-english")
    }

    func testAlternativeChip() {
        type("xian")
        sleep(1)
        shot("09-xian")
    }
}
