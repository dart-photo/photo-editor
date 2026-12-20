// swift-tools-version: 5.10
import PackageDescription

let package = Package(
    name: "DartPhotoEditor",
    platforms: [
        .iOS(.v16),
        .macOS(.v13),
    ],
    products: [
        .library(name: "DartPhotoCore", targets: ["DartPhotoCore"]),
    ],
    targets: [
        .target(
            name: "DartPhotoCore",
            path: "Sources/DartPhotoCore"
        ),
        .testTarget(
            name: "DartPhotoCoreTests",
            dependencies: ["DartPhotoCore"],
            path: "Tests/DartPhotoCoreTests"
        ),
    ]
)
