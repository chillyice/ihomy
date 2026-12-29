"""Build the iOS example image catalog from the repository's Web illustrations."""
import json
from pathlib import Path
import re
import shutil
import sys

ROOT = Path(__file__).resolve().parent
SOURCE = ROOT.parent / "public" / "demo"
CATALOG = ROOT / "Ihomy" / "Resources" / "Examples.xcassets"
INFO = {"author": "xcode", "version": 1}


def contents(folder, **entries):
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "Contents.json").write_text(json.dumps({"info": INFO, **entries}, indent=2) + "\n",
                                          encoding="utf-8")


def generate():
    sources = sorted(SOURCE.glob("*.svg"))
    if not sources or any(not re.fullmatch(r"[a-z0-9-]+\.svg", file.name) or file.is_symlink() for file in sources):
        raise ValueError("Invalid Web example image source")
    contents(CATALOG)
    current = set()
    for file in sources:
        target = CATALOG / f"Demo-{file.stem}.imageset"
        current.add(target)
        contents(target, images=[{"filename": file.name, "idiom": "universal"}],
                 properties={"preserves-vector-representation": True, "template-rendering-intent": "original"})
        shutil.copyfile(file, target / file.name)
    # Only remove files this generator owns inside the generated catalog.
    for stale in CATALOG.glob("Demo-*.imageset"):
        if stale in current or stale.is_symlink() or not stale.is_dir():
            continue
        if not re.fullmatch(r"Demo-[a-z0-9-]+\.imageset", stale.name):
            continue
        for generated in ("Contents.json", stale.stem[5:] + ".svg"):
            (stale / generated).unlink(missing_ok=True)
        if not any(stale.iterdir()):
            stale.rmdir()


def watch_assets():
    """Only copy the existing 1024 px icon and the native accent, without any family content."""
    source = ROOT / "Ihomy" / "Resources" / "Assets.xcassets"
    catalog = ROOT / "IhomyWatch" / "WatchAssets.xcassets"
    icon = catalog / "AppIcon.appiconset"
    accent = catalog / "AccentColor.colorset"
    filename = "AppIcon-512@2x.png"
    contents(catalog)
    contents(icon, images=[{"filename": filename, "idiom": "universal", "platform": "watchos", "size": "1024x1024"}])
    shutil.copyfile(source / "AppIcon.appiconset" / filename, icon / filename)
    accent.mkdir(exist_ok=True)
    shutil.copyfile(source / accent.name / "Contents.json", accent / "Contents.json")


if __name__ == "__main__":
    generate()
    if "--watch" in sys.argv:
        watch_assets()
