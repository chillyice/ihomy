import XCTest
@testable import Ihomy

final class TouchLinkTests: XCTestCase {
    let site = "https://ihomy.top"
    let code = "Qwerty1234567890_ab-CD"

    func testReadWriteRoundTrip() {
        let link = site + "/n/" + code
        XCTAssertEqual(TouchLink.url(code, origin: site)?.absoluteString, link)
        XCTAssertEqual(TouchLink.code(link, origin: site + "/"), code)
        let local = "https://192.168.10.2:19447"
        XCTAssertEqual(TouchLink.code(local + "/n/" + code, origin: local), code)
    }

    func testRejectsForeignAndMalformedLinks() {
        let link = site + "/n/" + code
        for input in [link + "?delete=1", link + "#", link + "/", String(link.dropLast()),
                      "http://ihomy.top/n/" + code, "https://ihomy.top@fake.test/n/" + code,
                      "https://ihomy.top.fake.test/n/" + code, "ihomy://n/" + code,
                      site + "/n/%2f" + code, site + "/n/../n/" + code] {
            XCTAssertNil(TouchLink.code(input, origin: site), input)
        }
        XCTAssertFalse(TouchLink.validCode(String(repeating: "a", count: 21) + "/"))
    }

    func testProtectsExistingAndReadOnlyTags() {
        XCTAssertEqual(TouchLink.writeBlock(writable: false, capacity: 144, bytes: 42, occupied: true, overwrite: true), "readOnly")
        XCTAssertEqual(TouchLink.writeBlock(writable: true, capacity: 32, bytes: 42, occupied: false, overwrite: false), "small")
        XCTAssertEqual(TouchLink.writeBlock(writable: true, capacity: 144, bytes: 42, occupied: true, overwrite: false), "occupied")
        XCTAssertNil(TouchLink.writeBlock(writable: true, capacity: 42, bytes: 42, occupied: true, overwrite: true))
    }
}
