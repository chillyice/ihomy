import Foundation
import XCTest
@testable import Ihomy

final class FamilyFeaturesParityTests: XCTestCase {
    func testBookIntentsOverrideTabsAndReadOnlyCannotWrite() {
        XCTAssertEqual(BookShellTab.start("loan", intent: nil), .loan)
        XCTAssertEqual(BookShellTab.start("finance", intent: "voice"), .book)
        XCTAssertEqual(BookShellTab.start("ledger", intent: "new"), .book)
        XCTAssertEqual(BookShellTab.start("invalid", intent: nil), .book)
        let readOnly = BookAccess(level: "READ", isOwner: false, userId: 2)
        XCTAssertTrue(readOnly.canRead)
        XCTAssertFalse(readOnly.canWrite)
    }

    func testSpokenDraftPrioritizesCurrencyAndKeepsNote() throws {
        let draft = try XCTUnwrap(BookVoiceDraft.parse("帮我记一笔午饭花了 ２５．５０ 元，2 人"))
        XCTAssertEqual(draft.amount, 25.5)
        XCTAssertEqual(draft.type, "EXPENSE")
        XCTAssertEqual(draft.category, "餐饮")
        XCTAssertTrue(draft.note.contains("午饭"))
        XCTAssertTrue(draft.note.contains("2 人"))
    }

    func testChineseCurrencyIncomeAndMissingAmount() throws {
        let draft = try XCTUnwrap(BookVoiceDraft.parse("收到奖金一千零二十元"))
        XCTAssertEqual(draft.amount, 1020)
        XCTAssertEqual(draft.type, "INCOME")
        XCTAssertEqual(draft.category, "工资")
        XCTAssertNil(BookVoiceDraft.parse("帮我记录打车"))
        XCTAssertNil(BookVoiceDraft.parse("一万元"))
    }

    func testSleepStageAndStepSeriesCoexistInReport() throws {
        let data = Data(#"{"cards":[{"id":"sleep_last","hasData":true,"sleep":{"id":21,"stageLevel":"FULL","totalMin":480}},{"id":"steps_7d","hasData":true,"items":[{"value":8200}]}]}"#.utf8)
        let report = try JSONDecoder().decode(HealthReport.self, from: data)
        XCTAssertEqual(report.cards?.first?.sleep?.stageLevel, "FULL")
        XCTAssertEqual(report.cards?.first?.sleep?.totalMin, 480)
        XCTAssertEqual(report.cards?.last?.items?.first?.value, 8200)
        XCTAssertTrue(report.hasSyncedData)
    }

    func testHistoricalEmptyDayRetainsNavigation() throws {
        let data = Data(#"{"latestDate":"2026-03-04","anchorDate":"2026-03-01","cards":[]}"#.utf8)
        let report = try JSONDecoder().decode(HealthReport.self, from: data)
        XCTAssertTrue(report.hasSyncedData)
        let empty = try JSONDecoder().decode(HealthReport.self, from: Data("{}".utf8))
        XCTAssertFalse(empty.hasSyncedData)
    }

    func testHealthLogIdentifierKeepsBackendRecordID() throws {
        let record = try JSONDecoder().decode(HealthViewLogItem.self, from: Data(#"{"id":44,"viewerId":23}"#.utf8))
        XCTAssertEqual(record.id, "44||23")
    }

    func testHealthShareNeverFallsBackToDefaultWhenScopeIsEmpty() {
        let sensitive = ["menstrual_7d"]
        XCTAssertEqual(HealthReportCatalog.shareableCards(sensitive, allowSensitive: false), [])
        XCTAssertEqual(HealthReportCatalog.shareableCards(sensitive, allowSensitive: true), sensitive)
        XCTAssertEqual(HealthReportCatalog.shareableCards(["steps_7d", "steps_7d", "unknown"], allowSensitive: false), ["steps_7d"])
    }

    func testPhotosWithMissingCaptionsKeepTheirIndexesAndTheRestOfTheFeed() throws {
        let response = """
        [{"type":"photo","id":9,"descriptions":[null,"公园",null]},
         {"type":"blog","id":42,"title":"早餐计划"}]
        """
        let entries = try JSONDecoder().decode([FeedItem].self, from: Data(response.utf8))
        XCTAssertEqual(entries.count, 2)
        XCTAssertEqual(entries.first?.descriptions, ["", "公园", ""])
        XCTAssertEqual(entries.last?.rawId, 42)
        XCTAssertNil(entries.last?.descriptions)
    }

    func testScheduleMemberNamesFromAggregateAndDetail() throws {
        for key in ["members", "memberNames"] {
            let input = #"{"kind":"ANNIVERSARY","\#(key)":["小禾"]}"#
            let item = try JSONDecoder().decode(ScheduleItem.self, from: Data(input.utf8))
            XCTAssertEqual(item.memberNames, ["小禾"])
        }
    }

    func testScheduleSharedContentIsReadOnly() throws {
        let shared = try JSONDecoder().decode(ScheduleItem.self, from: Data(#"{"id":2,"kind":"REMINDER","shared":true}"#.utf8))
        XCTAssertTrue(shared.blocksWrite)
        XCTAssertTrue(ScheduleLogic.isDateString("2024-02-29"))
        XCTAssertFalse(ScheduleLogic.isDateString("2025-02-29"))
    }

    func testShoppingCategoriesKeepOrderWithoutDuplicates() {
        XCTAssertEqual(wishCategories("购物清单,茶叶", pending: " 茶叶， 春游 ,购物清单 "), ["购物清单", "茶叶", "春游"])
        XCTAssertEqual(wishCategories("购物清单", pending: ",， "), ["购物清单"])
        XCTAssertEqual(wishCategories("购物清单, 茶叶，茶叶, , 购物清单"), ["购物清单", "茶叶"])
    }

    func testBalanceAndInventoryGateRedemption() throws {
        let product = try JSONDecoder().decode(PointsProduct.self, from: Data(#"{"id":1,"name":"书","points":10,"stock":1}"#.utf8))
        XCTAssertFalse(product.canRedeem(balance: nil))
        XCTAssertFalse(product.canRedeem(balance: 9))
        XCTAssertTrue(product.canRedeem(balance: 10))
        let limited = try JSONDecoder().decode(PointsProduct.self, from: Data(#"{"id":1,"name":"书","points":10,"stock":-1,"perLimit":1,"redeemedCount":1}"#.utf8))
        XCTAssertFalse(limited.canRedeem(balance: 30))
    }

    func testHouseGrantIsDifferentFromReadOnlyShare() {
        func allowed(_ houses: Set<Int64>, _ visibility: String) -> Bool {
            canModifyHouseItem(viewerId: 4, viewerFamily: 1, owner: true,
                               itemFamily: 2, creator: 5, visibility: visibility,
                               houseId: 9, sharedHouses: houses)
        }
        XCTAssertFalse(allowed([], "CIRCLE"))
        XCTAssertTrue(allowed([9], "FAMILY"))
        XCTAssertFalse(allowed([9], "PRIVATE"))
    }

    func testIngredientAndItemShareFamilyFieldsAndAliases() throws {
        let data = Data(#"{"id":12,"family_id":3,"created_by":5,"visibility":"CIRCLE","aliases":"米饭","position":"上层","house_id":7}"#.utf8)
        let item = try JSONDecoder().decode(ItemRow.self, from: data)
        let ingredient = try JSONDecoder().decode(KitchenIngredientItem.self, from: data)
        XCTAssertEqual(item.familyId, 3)
        XCTAssertEqual(item.familyId, ingredient.familyId)
        XCTAssertEqual(item.houseId, ingredient.houseId)
        XCTAssertEqual(item.position, ingredient.position)
        XCTAssertEqual(item.aliases, ingredient.aliases)
    }

    func testIoTHistoryAcceptsStateAndUnitsOnlyWhenFinite() {
        XCTAssertEqual(iotNumOf("playing"), 1)
        XCTAssertEqual(iotNumOf("locked"), 0)
        XCTAssertEqual(iotNumOf(" -2.5 ℃"), -2.5)
        XCTAssertNil(iotNumOf("1e900"))
        XCTAssertNil(iotNumOf("unknown"))
    }

    func testVaultLinksAllowOnlyWebPagesWithoutEmbeddedCredentials() {
        XCTAssertEqual(vaultLinkURL("example.test/a")?.scheme, "https")
        XCTAssertNil(vaultLinkURL("file:///example"))
        XCTAssertNil(vaultLinkURL("https://a@example.test"))
        XCTAssertNil(vaultLinkURL("other://example.test"))
    }
}
