"""离线检查「颜色与前端设计」首屏实色块。原图只读，保留其 ICC 配置。"""
import argparse
import io
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageCms, ImageFilter

SAMPLE = (79, 140, 255)
MAX_DELTA = 2
FORMS = {
    "web": ("phone", "tablet", "desktop"),
    "webkit": ("iphone", "ipad", "mac"),
    "android": ("phone", "tablet"),
    "ios": ("phone", "tablet"),
}


def header(image):
    """取包含颜色输入框与预览的上部区域，避免误用下方渐变或配色推荐。"""
    profile = image.info.get("icc_profile")
    region = image.crop((0, 0, image.width, round(image.height * .35))).convert("RGB")
    region.thumbnail((1200, 800), Image.Resampling.NEAREST)
    if not profile:
        return "sRGB", region
    source = ImageCms.ImageCmsProfile(io.BytesIO(profile))
    return ImageCms.getProfileName(source).strip(), ImageCms.profileToProfile(
        region, source, ImageCms.createProfile("sRGB"), outputMode="RGB"
    )


def measure(image):
    profile, rgb = header(image)
    red, green, blue = ImageChops.difference(rgb, Image.new("RGB", rgb.size, SAMPLE)).split()
    error = ImageChops.lighter(red, ImageChops.lighter(green, blue))
    # 至少需要连续的 5×5 实色区域，排除文字抗锯齿边缘和零星同色像素。
    if rgb.width < 5 or rgb.height < 5:
        raise ValueError("截图太小，无法核对连续色块")
    worst = error.filter(ImageFilter.MaxFilter(5)).crop((2, 2, rgb.width - 2, rgb.height - 2))
    delta = worst.getextrema()[0]
    if delta > MAX_DELTA:
        return profile, None, delta
    best = worst.point([255 if v == delta else 0 for v in range(256)])
    y = best.getbbox()[1]
    x = best.crop((0, y, best.width, y + 1)).getbbox()[0]
    return profile, "#%02X%02X%02X" % rgb.getpixel((x + 2, y + 2)), delta


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for key in FORMS:
        parser.add_argument("--" + key, type=Path, help="含设备模式子目录的截图目录")
    roots = vars(parser.parse_args())
    if not any(roots.values()):
        parser.error("请指定至少一个平台的截图目录")
    checked = failures = 0
    for platform, root in roots.items():
        if root is None:
            continue
        for device in FORMS[platform]:
            for theme in ("dawn", "dusk"):
                mode = device + "-" + theme
                checked += 1
                try:
                    with Image.open(root / mode / "tools-color.png") as original:
                        profile, color, delta = measure(original)
                except (OSError, ValueError, ImageCms.PyCMSError) as exc:
                    print(platform, mode, "无法读取截图或颜色配置", type(exc).__name__)
                    failures += 1
                    continue
                print(platform, mode, profile, color or "未找到合格色块", "最大通道偏差", delta)
                failures += int(color is None)
    print("共检查", checked, "张，需复核", failures, "张")
    return int(failures > 0)


if __name__ == "__main__":
    sys.exit(main())
