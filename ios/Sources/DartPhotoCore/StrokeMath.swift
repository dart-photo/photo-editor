import Foundation

/// Zoom-independent stroke math ported from Android `engine/StrokeMath.kt`.
/// Keeps brush screen size and sampling smoothness constant across 1x..8x preview zoom.
public enum StrokeMath {
    public static let minWidth: Float = 0.0002
    public static let maxWidth: Float = 0.1
    public static let defaultWidth: Float = 0.01

    public struct Point: Equatable, Sendable {
        public var x: Float
        public var y: Float
        public init(x: Float, y: Float) {
            self.x = x
            self.y = y
        }
    }

    public static func clamp(_ value: Float, lo: Float, hi: Float, fallback: Float) -> Float {
        value.isNaN ? fallback : min(hi, max(lo, value))
    }

    public static func widthForZoom(_ width: Float, zoom: Float) -> Float {
        let z = (zoom.isFinite && zoom > 1.0) ? zoom : 1.0
        return clamp(width / z, lo: minWidth, hi: maxWidth, fallback: defaultWidth)
    }

    public static func minDistForZoom(_ zoom: Float, baseMinDist: Float = 0.0015) -> Float {
        let z = (zoom.isFinite && zoom > 1.0) ? zoom : 1.0
        return max(0.0001, baseMinDist / z)
    }

    @discardableResult
    public static func append(to points: inout [Point], x: Float, y: Float, minDist: Float = 0.0015) -> Bool {
        guard !x.isNaN && !y.isNaN else { return false }
        let nx = clamp(x, lo: 0, hi: 1, fallback: 0)
        let ny = clamp(y, lo: 0, hi: 1, fallback: 0)
        if let last = points.last {
            let dx = nx - last.x
            let dy = ny - last.y
            if dx * dx + dy * dy < minDist * minDist {
                return false
            }
        }
        points.append(Point(x: nx, y: ny))
        return true
    }

    public static func simplify(_ points: [Point], maxPoints: Int = 2000) -> [Point] {
        let keep = max(2, maxPoints)
        guard points.count > keep else { return points }
        return (0..<keep).map { k in
            let src = Int(Int64(k) * Int64(points.count - 1) / Int64(keep - 1))
            return points[src]
        }
    }
}
