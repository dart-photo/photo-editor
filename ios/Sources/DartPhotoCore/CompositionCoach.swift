import Foundation

/// Smart camera composition coach ported from Android `camera/CompositionCoach.kt`.
/// Includes scene classification (Portrait / Landscape / Subject), Huawei-style alignment dot,
/// horizon roll math, and Master AI-style look suggestions.
public enum CompositionCoach {
    public static let levelToleranceDeg: Float = 1.8
    public static let alignTolerance: Float = 0.048
    public static let readyScore: Int = 75

    public enum Mode: String, CaseIterable, Sendable { case auto, portrait, landscape, subject }
    public enum Scene: String, Sendable { case portrait, landscape, subject }
    public enum MasterTag: String, Sendable { case none, portrait, blueSky, sunset, greenery, night, food }

    public struct NormRect: Equatable, Sendable {
        public var left: Float
        public var top: Float
        public var right: Float
        public var bottom: Float
        public var width: Float { max(0, right - left) }
        public var height: Float { max(0, bottom - top) }
        public var cx: Float { (left + right) / 2 }
        public var cy: Float { (top + bottom) / 2 }
        public var area: Float { width * height }

        public init(left: Float, top: Float, right: Float, bottom: Float) {
            self.left = left
            self.top = top
            self.right = right
            self.bottom = bottom
        }
    }

    public struct TargetDot: Equatable, Sendable {
        public var x: Float
        public var y: Float
        public var aligned: Bool
    }

    public struct LookSuggestion: Equatable, Sendable {
        public var tag: MasterTag
        public var filterId: String
        public var filterStrength: Float
        public var suggestBeauty: Bool
    }

    public struct SceneSignals: Sendable {
        public var faceBoxes: [NormRect]
        public var eyeY: Float?
        public var skyFraction: Float
        public var horizonY: Float?
        public var rollDeg: Float
        public var avgLuma: Float
        public var warmSkyRatio: Float
        public var greenRatio: Float
        public var warmSubjectRatio: Float

        public init(
            faceBoxes: [NormRect] = [],
            eyeY: Float? = nil,
            skyFraction: Float = 0,
            horizonY: Float? = nil,
            rollDeg: Float = 0,
            avgLuma: Float = 0.5,
            warmSkyRatio: Float = 0,
            greenRatio: Float = 0,
            warmSubjectRatio: Float = 0
        ) {
            self.faceBoxes = faceBoxes
            self.eyeY = eyeY
            self.skyFraction = skyFraction
            self.horizonY = horizonY
            self.rollDeg = rollDeg
            self.avgLuma = avgLuma
            self.warmSkyRatio = warmSkyRatio
            self.greenRatio = greenRatio
            self.warmSubjectRatio = warmSubjectRatio
        }
    }

    public static func rollFromGravity(gx: Float, gy: Float) -> Float {
        guard gx.isFinite && gy.isFinite && (gx != 0 || gy != 0) else { return 0 }
        let raw = Float(atan2(Double(gx), Double(gy)) * 180.0 / .pi)
        let snapped = (raw / 90.0).rounded() * 90.0
        var diff = raw - snapped
        while diff > 45 { diff -= 90 }
        while diff < -45 { diff += 90 }
        return diff
    }

    public static func classifyScene(mode: Mode, signals s: SceneSignals) -> Scene {
        switch mode {
        case .portrait: return .portrait
        case .landscape: return .landscape
        case .subject: return .subject
        case .auto:
            if !s.faceBoxes.isEmpty { return .portrait }
            if s.skyFraction >= 0.16 && s.horizonY != nil { return .landscape }
            return .subject
        }
    }

    public static func makeTargetDot(rawX: Float, rawY: Float) -> TargetDot {
        let x = min(0.88, max(0.12, rawX))
        let y = min(0.88, max(0.12, rawY))
        let aligned = hypot(x - 0.5, y - 0.5) <= alignTolerance
        return TargetDot(x: x, y: y, aligned: aligned)
    }

    public static func suggestLook(scene: Scene, signals s: SceneSignals) -> LookSuggestion? {
        if s.avgLuma < 0.24 {
            return LookSuggestion(tag: .night, filterId: "cool", filterStrength: 0.45, suggestBeauty: false)
        }
        if scene == .portrait {
            return LookSuggestion(tag: .portrait, filterId: "seoul", filterStrength: 0.55, suggestBeauty: true)
        }
        if s.warmSkyRatio >= 0.14 {
            return LookSuggestion(tag: .sunset, filterId: "sunset", filterStrength: 0.65, suggestBeauty: false)
        }
        if scene == .landscape && s.skyFraction >= 0.20 {
            return LookSuggestion(tag: .blueSky, filterId: "ocean", filterStrength: 0.55, suggestBeauty: false)
        }
        if s.greenRatio >= 0.26 {
            return LookSuggestion(tag: .greenery, filterId: "forest", filterStrength: 0.55, suggestBeauty: false)
        }
        if s.warmSubjectRatio >= 0.30 && scene == .subject {
            return LookSuggestion(tag: .food, filterId: "kodak", filterStrength: 0.60, suggestBeauty: false)
        }
        return nil
    }
}
