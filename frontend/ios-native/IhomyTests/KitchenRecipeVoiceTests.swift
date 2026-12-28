import Foundation
import XCTest
@testable import Ihomy

final class KitchenRecipeVoiceTests: XCTestCase {
    func testNoisyKitchen() {
        var filter = KitchenCommandFilter()
        func hear(_ text: String, _ now: Double = 0, _ score: Float? = nil) -> KitchenCookCommand? {
            filter.accept(text, noisy: true, confidence: score, now: now)
        }
        for text in ["下一步", "小厨不要下一步", "问小厨下一步", "小厨", "小厨计时1,5分钟"] {
            XCTAssertNil(hear(text))
        }
        XCTAssertNil(hear("小厨下一步", 0, 0.4))
        XCTAssertEqual(hear("小 厨，下一步", 0, 0), .next)
        XCTAssertNil(hear("小厨下1步", 1.799))
        XCTAssertEqual(hear("小厨下一步", 1.8), .next)
        XCTAssertEqual(hear("小厨计时一分半", 1.81), .start(90))
        XCTAssertEqual(hear("关闭语音", 2, 0.1), .micOff)
        XCTAssertEqual(filter.accept("下一步", noisy: false, confidence: nil, now: 3), .next)
    }

    func testTrialScoring() {
        var sample = KitchenTrial()
        for result: KitchenCookCommand? in [.next, nil, .next, nil, .start(60), .next] { sample.record(result) }
        XCTAssertTrue(sample.finished)
        XCTAssertEqual([sample.hits, sample.misses, sample.wrong, sample.ambient], [1, 1, 1, 1])
        var perfect = KitchenTrial()
        for result: KitchenCookCommand? in [nil, .next, .ingredients, .start(180)] { perfect.record(result) }
        XCTAssertEqual(perfect.hits, 3)
        var filter = KitchenCommandFilter()
        XCTAssertNil(filter.accept("小厨下一步", noisy: true, confidence: nil, now: 0, alternatives: ["小厨不要下一步"]))
    }

    func testKitchenAlternatives() {
        var filter = KitchenCommandFilter()
        func hear(_ text: String, _ other: String, _ now: Double = 0) -> KitchenCookCommand? {
            filter.accept(text, noisy: true, confidence: nil, now: now, alternatives: [other])
        }
        for text in ["下一步", "小厨不要下一步", "小厨下一步再放盐", "小初上一步"] {
            XCTAssertNil(hear(text, "小厨下一步"))
        }
        XCTAssertNil(hear("小厨计时三分钟", "小厨计时十分钟"))
        XCTAssertTrue(filter.retry)
        XCTAssertNil(hear("小厨下一步", "小厨上一步", 0.7))
        XCTAssertFalse(filter.retry)
        XCTAssertEqual(hear("小初下一步", "小厨下1步", 1.5), .next)
        XCTAssertNil(hear("小厨第三步", "小厨第四步", 8))
        XCTAssertTrue(filter.retry)
        XCTAssertEqual(hear("小厨计时三分钟", "小厨计时3分钟", 9), .start(180))
        XCTAssertEqual(hear("关闭语音", "小厨下一步"), .micOff)
    }

    func testOnlyAcceptsWholeCommands() {
        let cases: [String: KitchenCookCommand] = [
            "请，帮我 下一步！": .next, "回到上一步。": .previous, "跳到第二十三步": .step(23), "第８步": .step(8),
            "再说一遍吧": .repeatStep, "读用料": .ingredients, "全部用料": .all, "播放原声": .audio, "播放视频": .video,
            "语音帮助": .help, "开始计时": .start(nil), "暂停计时": .pause, "继续计时": .resume, "取消计时": .cancel,
            "还剩多久？": .time, "知道了": .acknowledge, "停止朗读": .mute, "继续朗读": .read, "关闭语音": .micOff,
            "计时两分钟": .start(120), "倒计时６５０秒钟": .start(650), "开始计时十分钟": .start(600),
            "计时半分钟": .start(30), "倒计时一分半": .start(90), "计时两分三十秒": .start(150),
            "开始计时 3 分钟 15 秒钟": .start(195), "计时1439分59秒": .start(86399)
        ]
        for (text, command) in cases { XCTAssertEqual(KitchenCookCommand.parse(text), command, text) }
        for invalid in ["不要下一步", "下一步再放盐", "下一步上一步", "不用取消计时", "关闭", "第零步", "第几步",
                        "计时1， 5分钟", "计时 １ ５ 分钟", "第1、 5步", "计时一分六十秒", "计时零分半", "计时半秒", "计时1440分半",
                        "第十十步", "计时0秒", "计时1.5分钟", "计时1,5分钟", "计时1440分钟", "计时一秒后取消", "计时999999999秒", "暂停"] {
            XCTAssertNil(KitchenCookCommand.parse(invalid), invalid)
        }
    }

    func testNarrationIncludesAmountsNotMediaURLs() {
        let item = KitchenRecipeStep(content: "翻炒。", audio_url: "/private/record.m4a", heat: "LOW", timer_seconds: 3705,
                                     ingredients: [.init(name: "盐", quantity: "2", unit: "克")])
        XCTAssertEqual(KitchenPrompts.step(item, index: 1, total: 4), "第2步，共4步。小火。本步用料，盐2克。翻炒。建议计时1小时1分钟45秒")
        XCTAssertEqual(KitchenPrompts.food([.init(name: "盐", quantity: "8", unit: "克")], all: true), "全部用料，盐8克")
        XCTAssertTrue(KitchenPrompts.step(.init(audio_url: "/files/me"), index: 0, total: 1).hasSuffix("请听原声"))
        XCTAssertTrue(KitchenPrompts.step(.init(video_url: "/files/me"), index: 0, total: 1).hasSuffix("请看步骤视频"))
        XCTAssertEqual(KitchenPrompts.duration(0), "0秒")
    }

    func testIdempotentTimerCommands() {
        func timer(_ command: KitchenCookCommand, _ owner: Int? = 0, _ left: Int = 61,
                   _ running: Bool = true) -> (message: String, change: KitchenCookCommand?) {
            KitchenPrompts.timer(command, suggested: 22, owner: owner, left: left, running: running)
        }
        XCTAssertEqual(timer(.start(nil), nil, 0, false).change, .start(22))
        XCTAssertEqual(timer(.start(180), nil, 0, false).change, .start(180))
        XCTAssertNil(timer(.start(nil)).change)
        XCTAssertEqual(timer(.start(180)).message, "第1步计时还剩1分钟1秒")
        XCTAssertEqual(timer(.pause).change, .pause)
        XCTAssertNil(timer(.pause, 0, 61, false).change)
        XCTAssertEqual(timer(.resume, 0, 61, false).change, .resume)
        XCTAssertNil(timer(.resume).change)
        XCTAssertNil(timer(.acknowledge).change)
        XCTAssertEqual(timer(.acknowledge, 2, 0, false).change, .cancel)
        XCTAssertEqual(timer(.time, 2, 0, false).message, "第3步时间到")
        XCTAssertEqual(timer(.cancel).change, .cancel)
    }
}
