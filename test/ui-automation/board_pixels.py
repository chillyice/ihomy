"""棋盘的合成结果只能从最终截图验证，不访问其他页面或存档。"""


def huarong_painted(points):
    """默认第一关应只有一个 436×560 木框，木纹不能平铺到栏内或遮住棋子。"""
    rows, columns = [], []
    for row in points:
        if not columns:
            columns = [0] * len(row)
        count = 0
        for x, (red, green, blue) in enumerate(row):
            # 木框的红棕色，避开背景纸、深色面板、铜饰和操作键。
            if (71 <= red <= 164 and 1.54 * green <= red <= 2.35 * green
                    and 1.25 * blue <= green <= 2.05 * blue and green - blue >= 10):
                count += 1
                columns[x] += 1
        rows.append(count)
    # 用两根竖边定宽、横向色带定高。另数整行木纹，发现框内的整块重绘。
    edges = [i for i, count in enumerate(columns) if count >= len(rows) * 0.21]
    if len(edges) < 2:
        return False
    width = edges[-1] - edges[0] + 1
    bands = [i for i, count in enumerate(rows) if count > width * 0.17]
    if width < 40 or len(bands) < width * 0.28:
        return False
    aspect = (bands[-1] - bands[0] + 1) / width
    solid = sum(count > width * 0.70 for count in rows)
    return abs(aspect - 560 / 436) <= 0.09 and solid <= width * 0.25


def huarong_screenshot_ok(png):
    from io import BytesIO
    from PIL import Image

    with Image.open(BytesIO(png)) as source:
        scale = 320 / max(source.size)
        size = (max(1, round(source.width * scale)), max(1, round(source.height * scale)))
        image = source.convert("RGB").resize(size, Image.Resampling.BOX)
    return huarong_painted([image.getpixel((x, y)) for x in range(image.width)] for y in range(image.height))


def bubble_screenshot_ok(png):
    """避开页面边缘的导航。游戏菜单应同时画出蓝绿色场景和黄色操作区。"""
    from io import BytesIO
    from PIL import Image

    with Image.open(BytesIO(png)) as source:
        w, h = source.size
        center = source.crop((w // 20, h // 10, w - w // 20, h - h // 10))
        image = center.convert("RGB").resize((100, 100), Image.Resampling.BOX)
    sea = warm = 0
    for count, (red, green, blue) in image.getcolors(10000):
        if blue > 99 and green > 84 and blue - red > 55 and green - red > 50:
            sea += count
        if red > 200 and green >= 115 and green - blue >= 65 and red - blue >= 95:
            warm += count
    # 缩到一万像素后，给横竖屏和不同宽度的侧栏留出余量。
    return sea >= 1000 and warm >= 100
