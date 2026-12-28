// swift-tools-version:5.9
import PackageDescription

// PullClip's rules with no Apple UI in them, so they compile and are tested on any system
// (`swift test`, also in Docker on Windows). The Android app's domain/ folder is the original.
let package = Package(
    name: "PullClipCore",
    platforms: [.iOS(.v16), .macOS(.v13)],
    products: [.library(name: "PullClipCore", targets: ["PullClipCore"])],
    targets: [
        .target(name: "PullClipCore"),
        .testTarget(name: "PullClipCoreTests", dependencies: ["PullClipCore"]),
    ]
)
