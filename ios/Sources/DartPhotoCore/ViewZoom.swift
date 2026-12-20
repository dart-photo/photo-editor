import Foundation

/// Preview zoom state ported from Android `engine/ViewZoom.kt`.
public enum ViewZoom {
    public static let maxScale: Float = 8.0

    public struct State: Equatable, Sendable {
        public var scale: Float
        public var panX: Float
        public var panY: Float

        public init(scale: Float = 1.0, panX: Float = 0.0, panY: Float = 0.0) {
            self.scale = scale
            self.panX = panX
            self.panY = panY
        }

        public var isIdentity: Bool { scale == 1.0 && panX == 0.0 && panY == 0.0 }
    }

    public struct Box: Equatable, Sendable {
        public var left: Float
        public var top: Float
        public var width: Float
        public var height: Float

        public init(left: Float, top: Float, width: Float, height: Float) {
            self.left = left
            self.top = top
            self.width = width
            self.height = height
        }
    }

    public static func box(fit: Box, viewW: Float, viewH: Float, zoom z: State) -> Box {
        guard !z.isIdentity else { return fit }
        let w = fit.width * z.scale
        let h = fit.height * z.scale
        let cx = viewW / 2 + (fit.left + fit.width / 2 - viewW / 2) * z.scale + z.panX
        let cy = viewH / 2 + (fit.top + fit.height / 2 - viewH / 2) * z.scale + z.panY
        return Box(left: cx - w / 2, top: cy - h / 2, width: w, height: h)
    }

    public static func clamp(fit: Box, viewW: Float, viewH: Float, zoom z: State) -> State {
        let s = min(maxScale, max(1.0, z.scale))
        guard s != 1.0 else { return State() }
        let b = box(fit: fit, viewW: viewW, viewH: viewH, zoom: State(scale: s, panX: z.panX, panY: z.panY))
        func axis(_ start: Float, _ size: Float, _ view: Float) -> Float {
            size <= view ? (view - size) / 2 : min(0, max(view - size, start))
        }
        let left = axis(b.left, b.width, viewW)
        let top = axis(b.top, b.height, viewH)
        return State(scale: s, panX: z.panX + (left - b.left), panY: z.panY + (top - b.top))
    }
}
