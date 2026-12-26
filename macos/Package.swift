// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "MacMedia",
    platforms: [
        .macOS(.v13)
    ],
    products: [
        .library(name: "MacMediaCore", targets: ["MacMediaCore"]),
        .executable(name: "MacMediaApp", targets: ["MacMediaApp"])
    ],
    dependencies: [],
    targets: [
        .target(
            name: "MacMediaCore",
            dependencies: [],
            path: "Sources/MacMediaCore",
            linkerSettings: [
                .linkedFramework("AppKit", .when(platforms: [.macOS])),
                .linkedFramework("ApplicationServices", .when(platforms: [.macOS])),
                .linkedFramework("AudioToolbox", .when(platforms: [.macOS])),
                .linkedFramework("CoreAudio", .when(platforms: [.macOS])),
                .linkedFramework("CoreGraphics", .when(platforms: [.macOS])),
                .linkedFramework("CryptoKit", .when(platforms: [.macOS])),
                .linkedFramework("Security", .when(platforms: [.macOS]))
            ]
        ),
        .executableTarget(
            name: "MacMediaApp",
            dependencies: ["MacMediaCore"],
            path: "Sources/MacMediaApp",
            linkerSettings: [
                .linkedFramework("SwiftUI", .when(platforms: [.macOS])),
                .linkedFramework("AppKit", .when(platforms: [.macOS])),
                .linkedFramework("Network", .when(platforms: [.macOS])),
                .linkedFramework("CoreImage", .when(platforms: [.macOS])),
                .linkedFramework("ServiceManagement", .when(platforms: [.macOS]))
            ]
        ),
        .testTarget(
            name: "MacMediaCoreTests",
            dependencies: ["MacMediaCore"],
            path: "Tests/MacMediaCoreTests"
        )
    ]
)
