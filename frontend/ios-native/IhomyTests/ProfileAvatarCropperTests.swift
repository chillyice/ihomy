import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers
import XCTest
@testable import Ihomy

final class ProfileAvatarCropperTests: XCTestCase {
    func testDefaultSquareAndCenterAnchoredFivePercentSteps() {
        var crop = ProfileAvatarSelection(width: 460, height: 345)
        XCTAssertEqual(crop.rect, CGRect(x: 57.5, y: 0, width: 345, height: 345))
        crop.resize(to: 50)
        XCTAssertEqual(crop.rect.width, 173)
        XCTAssertEqual(crop.rect.midX, 230)
        XCTAssertEqual(crop.rect.midY, 172.5)
        crop = crop.moved(by: CGSize(width: 30, height: -19), scale: 1)
        let before = crop.rect
        crop.resize(to: 33)
        XCTAssertEqual(crop.percent, 35)
        XCTAssertEqual(crop.rect.midX, before.midX)
        XCTAssertEqual(crop.rect.midY, before.midY)
        crop.resize(to: -1)
        XCTAssertEqual(crop.percent, 20)
        XCTAssertEqual(crop.rect.width, 69)
        crop.resize(to: 150)
        XCTAssertEqual(crop.percent, 100)
        XCTAssertEqual(crop.rect.height, 345)
    }

    func testDraggingBeyondCornersAndEnlargingAlwaysStaysInsidePhoto() {
        for (width, height) in [(460, 345), (345, 460), (1, 65_536), (65_536, 1), (1, 1), (513, 513)] {
            var crop = ProfileAvatarSelection(width: width, height: height)
            crop.resize(to: 20)
            crop = crop.moved(by: CGSize(width: -100_000, height: -100_000), scale: 0.1)
            XCTAssertEqual(crop.sourceRect.origin, .zero)
            crop = crop.moved(by: CGSize(width: 100_000, height: 100_000), scale: 0.1)
            for percent in stride(from: 20, through: 100, by: 5) {
                crop.resize(to: Double(percent))
                XCTAssertEqual(crop.sourceRect.maxX, CGFloat(width))
                XCTAssertEqual(crop.sourceRect.maxY, CGFloat(height))
                XCTAssertEqual(crop.sourceRect.width, crop.sourceRect.height)
                XCTAssertGreaterThanOrEqual(crop.sourceRect.width, 1)
                XCTAssertGreaterThanOrEqual(crop.sourceRect.minX, 0)
                XCTAssertGreaterThanOrEqual(crop.sourceRect.minY, 0)
            }
        }
    }

    func testPhoneAndTabletDisplayScalesSelectIdenticalSourcePixels() {
        var crop = ProfileAvatarSelection(width: 1840, height: 1380)
        let tablet = crop.displayScale(in: CGSize(width: 1024, height: 768))
        let phone = crop.displayScale(in: CGSize(width: 230, height: 380))
        let landscape = crop.displayScale(in: CGSize(width: 720, height: 138))
        XCTAssertEqual(tablet, 0.25)
        XCTAssertEqual(phone, 0.125)
        XCTAssertEqual(landscape, 0.1, accuracy: 0.00001)
        crop.resize(to: 50)
        let a = crop.moved(by: CGSize(width: 50, height: -30), scale: tablet)
        let b = crop.moved(by: CGSize(width: 25, height: -15), scale: phone)
        XCTAssertEqual(a.sourceRect, b.sourceRect)
        XCTAssertEqual(a.sourceRect, CGRect(x: 775, y: 225, width: 690, height: 690))
        XCTAssertEqual(crop.displayScale(in: CGSize(width: 230, height: 380)), phone)
    }

    func testInvalidLayoutAndNonfiniteGesturesDoNotCorruptSelection() {
        var crop = ProfileAvatarSelection(width: 16, height: 16)
        crop.resize(to: 50)
        let initial = crop
        XCTAssertEqual(crop.displayScale(in: .zero), 0)
        XCTAssertEqual(crop.moved(by: CGSize(width: 80, height: 40), scale: 0), initial)
        XCTAssertEqual(crop.moved(by: CGSize(width: CGFloat.infinity, height: 2), scale: 1), initial)
        crop.resize(to: .nan)
        XCTAssertEqual(crop, initial)
    }

    func testImageBudgetBoundsVeryLargeAndInvalidInputs() throws {
        XCTAssertThrowsError(try ProfileAvatarImage.decode(Data()))
        XCTAssertThrowsError(try ProfileAvatarImage.decode(Data("invalid".utf8)))
        XCTAssertThrowsError(try ProfileAvatarImage.thumbnailLimit(width: 0, height: 10))
        XCTAssertThrowsError(try ProfileAvatarImage.thumbnailLimit(width: Int.max, height: Int.max))
        XCTAssertThrowsError(try ProfileAvatarImage.thumbnailLimit(width: 8192, height: 8192))
        XCTAssertEqual(try ProfileAvatarImage.thumbnailLimit(width: 8064, height: 6048), 1707)
        XCTAssertEqual(try ProfileAvatarImage.thumbnailLimit(width: 4000, height: 6000), 1920)
        XCTAssertEqual(try ProfileAvatarImage.thumbnailLimit(width: 32, height: 32), 32)
        let panoramic = try ProfileAvatarImage.decode(fixture(width: 3200, height: 200))
        XCTAssertLessThanOrEqual(panoramic.width, 3072)
        XCTAssertGreaterThan(panoramic.height, 0)
    }

    func testExifRotationAffectsBothPreviewAndExportedPixels() throws {
        // 左红右蓝的原图按相机方向顺时针旋转后，上红下蓝。
        let decoded = try ProfileAvatarImage.decode(fixture(orientation: .right))
        XCTAssertEqual(decoded.width, 32)
        XCTAssertEqual(decoded.height, 64)
        let initial = ProfileAvatarSelection(width: decoded.width, height: decoded.height)
        let top = initial.moved(by: CGSize(width: 0, height: -100), scale: 1)
        let bottom = initial.moved(by: CGSize(width: 0, height: 100), scale: 1)
        let red = try ProfileAvatarImage.decode(ProfileAvatarImage.png(decoded, selection: top))
        let blue = try ProfileAvatarImage.decode(ProfileAvatarImage.png(decoded, selection: bottom))
        let first = try pixel(red, x: 128, y: 128)
        let second = try pixel(blue, x: 128, y: 128)
        XCTAssertGreaterThan(first.red, first.blue + 120)
        XCTAssertGreaterThan(second.blue, second.red + 120)
    }

    func testExifMirrorIsAppliedOnce() throws {
        let decoded = try ProfileAvatarImage.decode(fixture(orientation: .upMirrored))
        let left = try pixel(decoded, x: 8, y: 12)
        let right = try pixel(decoded, x: 56, y: 12)
        XCTAssertGreaterThan(left.blue, left.red + 120)
        XCTAssertGreaterThan(right.red, right.blue + 120)
    }

    func testExportIs256PixelPNGAndRetainsTransparency() throws {
        let decoded = try ProfileAvatarImage.decode(fixture(transparent: true))
        let crop = ProfileAvatarSelection(width: decoded.width, height: decoded.height)
        let png = try ProfileAvatarImage.png(decoded, selection: crop)
        XCTAssertEqual(Array(png.prefix(8)), [137, 80, 78, 71, 13, 10, 26, 10])
        let source = try XCTUnwrap(CGImageSourceCreateWithData(png as CFData, nil))
        let result = try XCTUnwrap(CGImageSourceCreateImageAtIndex(source, 0, nil))
        XCTAssertEqual(result.width, 256)
        XCTAssertEqual(result.height, 256)
        XCTAssertEqual(try pixel(result, x: 32, y: 128).alpha, 255)
        XCTAssertEqual(try pixel(result, x: 224, y: 128).alpha, 0)
        XCTAssertThrowsError(try ProfileAvatarImage.png(decoded, selection: ProfileAvatarSelection(width: 5, height: 5)))
    }

    private func fixture(width: Int = 64, height: Int = 32, transparent: Bool = false,
                         orientation: CGImagePropertyOrientation? = nil) throws -> Data {
        let context = try bitmap(width: width, height: height)
        let half = CGFloat(width) / 2
        let fullHeight = CGFloat(height)
        context.clear(CGRect(x: 0, y: 0, width: CGFloat(width), height: fullHeight))
        context.setFillColor(red: 1, green: 0, blue: 0, alpha: 1)
        context.fill(CGRect(x: 0, y: 0, width: half, height: fullHeight))
        if !transparent {
            context.setFillColor(red: 0, green: 0, blue: 1, alpha: 1)
            context.fill(CGRect(x: half, y: 0, width: half, height: fullHeight))
        }
        let image = try XCTUnwrap(context.makeImage())
        let data = NSMutableData()
        let type = orientation == nil ? UTType.png : UTType.jpeg
        let destination = try XCTUnwrap(CGImageDestinationCreateWithData(data as CFMutableData, type.identifier as CFString, 1, nil))
        var properties: [CFString: Any] = [:]
        if let orientation { properties[kCGImagePropertyOrientation] = orientation.rawValue }
        CGImageDestinationAddImage(destination, image, properties as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(destination))
        return data as Data
    }

    private func bitmap(width: Int, height: Int) throws -> CGContext {
        let info = CGBitmapInfo.byteOrder32Big.rawValue | CGImageAlphaInfo.premultipliedLast.rawValue
        return try XCTUnwrap(CGContext(data: nil, width: width, height: height, bitsPerComponent: 8,
                                       bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: info))
    }

    private func pixel(_ image: CGImage, x: Int, y: Int) throws -> (red: Int, blue: Int, alpha: Int) {
        let region = CGRect(x: CGFloat(x), y: CGFloat(y), width: 1, height: 1)
        let sample = try XCTUnwrap(image.cropping(to: region))
        let context = try bitmap(width: 1, height: 1)
        context.setBlendMode(.copy)
        context.draw(sample, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        let bytes = try XCTUnwrap(context.data).assumingMemoryBound(to: UInt8.self)
        return withExtendedLifetime(context) { (Int(bytes[0]), Int(bytes[2]), Int(bytes[3])) }
    }
}
