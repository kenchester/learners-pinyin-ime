// swift-tools-version:5.9
import PackageDescription

// The platform-independent core of the keyboard: segmenter, dictionary queries, classifier hints and
// review scheduling. A line-for-line port of the Kotlin engine so both apps behave the same.
let package = Package(
    name: "LearnerCore",
    platforms: [.iOS(.v15), .macOS(.v13)],
    products: [.library(name: "LearnerCore", targets: ["LearnerCore"])],
    targets: [
        .target(name: "LearnerCore"),
        .testTarget(name: "LearnerCoreTests", dependencies: ["LearnerCore"]),
    ]
)
