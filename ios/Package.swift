// swift-tools-version: 5.9
import PackageDescription
let package = Package(name: "TranscriptCore", platforms: [.macOS(.v13), .iOS(.v16)], products: [.library(name: "TranscriptCore", targets: ["TranscriptCore"])], targets: [.target(name: "TranscriptCore", path: "Core"), .testTarget(name: "TranscriptCoreTests", dependencies: ["TranscriptCore"], path: "Tests")])
