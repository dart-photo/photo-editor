import XCTest
@testable import DartPhotoCore

final class DartPhotoCoreTests: XCTestCase {
    func testZoomIndependentBrushWidth() {
        XCTAssertEqual(StrokeMath.widthForZoom(0.01, zoom: 1.0), 0.01, accuracy: 1e-6)
        XCTAssertEqual(StrokeMath.widthForZoom(0.01, zoom: 4.0), 0.0025, accuracy: 1e-6)
        XCTAssertEqual(StrokeMath.widthForZoom(0.002, zoom: 8.0), 0.00025, accuracy: 1e-6)
    }

    func testAppendToBuffersWithoutDuplicates() {
        var pts: [StrokeMath.Point] = []
        XCTAssertTrue(StrokeMath.append(to: &pts, x: 0.2, y: 0.3, minDist: 0.002))
        XCTAssertFalse(StrokeMath.append(to: &pts, x: 0.2005, y: 0.3, minDist: 0.002))
        XCTAssertTrue(StrokeMath.append(to: &pts, x: 0.25, y: 0.3, minDist: 0.002))
        XCTAssertEqual(pts.count, 2)
    }

    func testSceneClassificationAndMasterAi() {
        let face = CompositionCoach.NormRect(left: 0.35, top: 0.2, right: 0.65, bottom: 0.5)
        XCTAssertEqual(
            CompositionCoach.classifyScene(mode: .auto, signals: .init(faceBoxes: [face])),
            .portrait
        )
        XCTAssertEqual(
            CompositionCoach.classifyScene(mode: .auto, signals: .init(skyFraction: 0.3, horizonY: 0.35)),
            .landscape
        )
        XCTAssertEqual(
            CompositionCoach.suggestLook(scene: .landscape, signals: .init(warmSkyRatio: 0.25))?.tag,
            .sunset
        )
        XCTAssertTrue(CompositionCoach.makeTargetDot(rawX: 0.5, rawY: 0.52).aligned)
        XCTAssertFalse(CompositionCoach.makeTargetDot(rawX: 0.3, rawY: 0.5).aligned)
    }

    func testRollFromGravity() {
        XCTAssertEqual(CompositionCoach.rollFromGravity(gx: 0, gy: 9.8), 0, accuracy: 0.1)
        XCTAssertEqual(CompositionCoach.rollFromGravity(gx: 9.8, gy: 0), 0, accuracy: 0.1)
        XCTAssertGreaterThan(CompositionCoach.rollFromGravity(gx: 2.0, gy: 9.6), 5.0)
    }
}
