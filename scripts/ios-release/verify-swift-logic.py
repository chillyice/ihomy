"""Execute the same Foundation/XCTest contracts locally on Linux or macOS with no remote dependencies."""
from pathlib import Path
import shutil
import subprocess
import tempfile

IOS = Path(__file__).resolve().parents[2] / "frontend/ios-native"
CORE = IOS / "Ihomy/Core"
UNITS = ("ReceiptAmount", "PhotoTransferProgress", "HostedCallSignal", "FamilyActionRules",
         "WristGlance", "WristExchange")
PROJECT = """// swift-tools-version: 5.9
import PackageDescription
let package = Package(name: "FamilyIntegration", targets: [
    .target(name: "Ihomy"),
    .testTarget(name: "IhomyTests", dependencies: ["Ihomy"])
])
"""


def main():
    with tempfile.TemporaryDirectory(prefix="ihomy-swift-") as directory:
        project = Path(directory)
        sources = project / "Sources/Ihomy"
        tests = project / "Tests/IhomyTests"
        sources.mkdir(parents=True)
        tests.mkdir(parents=True)
        (project / "Package.swift").write_text(PROJECT, encoding="utf-8")
        for unit in UNITS:
            shutil.copyfile(CORE / "System" / f"{unit}.swift", sources / f"{unit}.swift")
        shutil.copyfile(CORE / "Routing/TouchLink.swift", sources / "TouchLink.swift")
        shutil.copyfile(IOS / "IhomyTests/FamilyIntegrationRulesTests.swift", tests / "FamilyIntegrationRulesTests.swift")
        subprocess.run(["swift", "test", "-j", "2"], cwd=project, check=True)


if __name__ == "__main__":
    main()
