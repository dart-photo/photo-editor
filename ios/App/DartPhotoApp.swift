#if os(iOS)
import SwiftUI
import DartPhotoCore

@main
struct DartPhotoApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                .preferredColorScheme(.dark)
        }
    }
}

struct ContentView: View {
    @State private var mode: CompositionCoach.Mode = .auto

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VStack(spacing: 12) {
                Picker("Mode", selection: $mode) {
                    ForEach(CompositionCoach.Mode.allCases, id: \.self) { m in
                        Text(m.rawValue.capitalized).tag(m)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)

                CompositionMaskView(
                    scene: CompositionCoach.classifyScene(mode: mode, signals: .init()),
                    targetDot: CompositionCoach.makeTargetDot(rawX: 0.5, rawY: 0.5),
                    rollDeg: 0
                )
            }
        }
    }
}
#endif
