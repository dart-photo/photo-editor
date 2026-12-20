#if os(iOS)
import SwiftUI
import DartPhotoCore

/// SwiftUI port of the Android CompositionOverlay: rule-of-thirds grid, portrait silhouette mask,
/// landscape horizon guide, and Huawei-style two-circle alignment reticle.
struct CompositionMaskView: View {
    let scene: CompositionCoach.Scene
    let targetDot: CompositionCoach.TargetDot?
    let rollDeg: Float

    var body: some View {
        Canvas { context, size in
            let w = size.width
            let h = size.height

            // Rule of thirds
            var grid = Path()
            for k in 1...2 {
                let x = w * CGFloat(k) / 3
                let y = h * CGFloat(k) / 3
                grid.move(to: CGPoint(x: x, y: 0))
                grid.addLine(to: CGPoint(x: x, y: h))
                grid.move(to: CGPoint(x: 0, y: y))
                grid.addLine(to: CGPoint(x: w, y: y))
            }
            context.stroke(grid, with: .color(.white.opacity(0.32)), lineWidth: 1)

            // Scene guide
            if scene == .portrait {
                let r = w * 0.14
                let head = CGRect(x: w / 2 - r, y: h * 0.30 - r, width: r * 2, height: r * 2)
                context.stroke(Path(ellipseIn: head), with: .color(.white.opacity(0.75)), style: StrokeStyle(lineWidth: 2, dash: [8, 6]))
            } else if scene == .landscape {
                let hy = h * 2 / 3
                var line = Path()
                line.move(to: CGPoint(x: 0, y: hy))
                line.addLine(to: CGPoint(x: w, y: hy))
                context.stroke(line, with: .color(.yellow.opacity(0.85)), style: StrokeStyle(lineWidth: 2, dash: [10, 8]))
            }

            // Alignment dots (centre ring + moving target dot)
            if let dot = targetDot {
                let center = CGPoint(x: w / 2, y: h / 2)
                let target = CGPoint(x: CGFloat(dot.x) * w, y: CGFloat(dot.y) * h)
                let color: Color = dot.aligned ? .green : .yellow
                context.stroke(Path(ellipseIn: CGRect(x: center.x - 14, y: center.y - 14, width: 28, height: 28)), with: .color(color), lineWidth: 2)
                context.fill(Path(ellipseIn: CGRect(x: target.x - 7, y: target.y - 7, width: 14, height: 14)), with: .color(color.opacity(0.9)))
            }
        }
    }
}
#endif
