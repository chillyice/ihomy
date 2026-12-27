"""Create the deterministic offline attachments used by the automation SQL fixtures."""
import json
from pathlib import Path
import shutil
import struct
import zipfile
import zlib


def _png(color: tuple[int, int, int]) -> bytes:
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))

    width, height = 64, 40
    light = bytes(min(255, v + 48) for v in color)
    dark = bytes(color)
    rows = bytearray()
    for y in range(height):
        rows.append(0)
        for x in range(width):
            rows.extend(light if (x // 8 + y // 8) % 2 else dark)
    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


def _nes() -> bytes:
    # NROM-128. A changes the backdrop color. Byte $00 in RAM retains the
    # palette index and makes emulator save/restore observable.
    program = bytearray.fromhex("78 D8 A2 FF 9A E8 86 00 86 01 8E 00 20 8E 01 20")
    wait_for_vblank = bytes.fromhex("2C 02 20 10 FB")
    program.extend(wait_for_vblank * 2)
    loop = 0x8000 + len(program)
    program.extend(wait_for_vblank)
    program.extend(bytes.fromhex(
        "A9 01 8D 16 40 A9 00 8D 16 40"  # latch controller state
        " AD 16 40 29 01 AA F0 06 A5 01 D0 02 E6 00 86 01"  # rising A edge
        " A9 3F 8D 06 20 A9 00 8D 06 20 A5 00 29 0F 09 20 8D 07 20"
        " A9 00 8D 06 20 8D 06 20"  # reset palette address
    ))
    program.append(0x4C)  # JMP loop
    program.extend(struct.pack("<H", loop))
    interrupt = 0x8000 + len(program)
    program.append(0x40)  # RTI
    program.extend(bytes(16384 - 6 - len(program)))
    program.extend(struct.pack("<HHH", interrupt, 0x8000, interrupt))
    header = b"NES\x1a" + bytes([1, 1]) + bytes(10)
    return header + program + bytes(8192)


def _swf() -> bytes:
    # Version 8, uncompressed. RECT uses signed twip coordinates for 128x72 px.
    bits = "01101" + "".join(format(v, "013b") for v in (0, 2560, 0, 1440))
    rect = int(bits.ljust((len(bits) + 7) // 8 * 8, "0"), 2).to_bytes((len(bits) + 7) // 8, "big")
    body = rect + struct.pack("<HH", 12 << 8, 1)
    body += struct.pack("<HBBBHH", (9 << 6) | 3, 32, 132, 160, 1 << 6, 0)
    return b"FWS\x08" + struct.pack("<I", 8 + len(body)) + body


def _pdf():
    text = b'BT /F1 20 Tf 48 700 Td (QA family reading sample) Tj ET\n'
    objects = [b'<< /Type /Catalog /Pages 2 0 R >>',
               b'<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
               b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] '
               b'/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>',
               b'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
               b'<< /Length %d >>\nstream\n' % len(text) + text + b'endstream']
    pdf = bytearray(b'%PDF-1.4\n')
    offsets = []
    for number, obj in enumerate(objects, 1):
        offsets.append(len(pdf))
        pdf.extend(b'%d 0 obj\n' % number + obj + b'\nendobj\n')
    start = len(pdf)
    pdf.extend(b'xref\n0 6\n0000000000 65535 f \n')
    for offset in offsets:
        pdf.extend(b'%010d 00000 n \n' % offset)
    pdf.extend(b'trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n' % start)
    return pdf


def _mobi():
    # Palm database with an uncompressed MOBI 6 header and a single text record.
    title = b'QA Family Notes'
    html = b'<html><head><title>QA Family Notes</title></head><body><h1>Breakfast</h1><p>Milk and oats.</p></body></html>'
    palm = bytearray(78)
    palm[:len(title)] = title
    palm[60:68] = b'BOOKMOBI'
    struct.pack_into('>I', palm, 68, 3)
    struct.pack_into('>H', palm, 76, 2)
    header = bytearray(16 + 232)
    struct.pack_into('>HHIHHI', header, 0, 1, 0, len(html), 1, 4096, 0)
    struct.pack_into('>4sIIIII', header, 16, b'MOBI', 232, 2, 65001, 73005, 6)
    header[40:80] = b'\xff' * 40  # no dictionary or indexes
    struct.pack_into('>IIIIIIII', header, 80, 2, len(header), len(title), 0x409, 0, 0, 6, 0xffffffff)
    struct.pack_into('>I', header, 168, 0xffffffff)  # no DRM
    struct.pack_into('>HH', header, 192, 1, 1)
    struct.pack_into('>I', header, 244, 0xffffffff)  # no navigation index
    offset = len(palm) + 2 * 8 + 2
    directory = struct.pack('>IIIIH', offset, 0, offset + len(header) + len(title), 2, 0)
    return palm + directory + header + title + html


def products(repo, uploads):
    """Use available local build outputs, keeping binary releases out of Git."""
    kada = repo.parent / 'Kada'
    pouch = repo.parent / 'bit_pouch'
    release = pouch / 'src-tauri/target/release'
    app = repo / 'frontend/android/app/build/outputs/apk/release'
    files = {
        'kada/kada.exe': kada / 'target/release/kada.exe',
        'kada/Kada_1.2.5_x64-setup.exe': kada / 'target/release/bundle/nsis/Kada_1.2.5_x64-setup.exe',
        'kada/kada-android-0.2.0-s8-debug.apk': kada / 'android/app/build/outputs/apk/debug/app-debug.apk',
        'bit_pouch/bit_pouch_0.7.0_x64-setup.exe': release / 'bundle/nsis/bit_pouch_0.7.0_x64-setup.exe',
    }
    meta = app / 'output-metadata.json'
    if meta.is_file():
        apk = json.loads(meta.read_text(encoding='utf-8'))['elements'][0]
        version = apk['versionName'].lstrip('V')
        files[f'app/ihomy-V{version}.apk'] = app / apk['outputFile']
    for path, source in files.items():
        dest = uploads / path
        if source.is_file() and not dest.exists():
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, dest)
    output = uploads / 'bit_pouch'
    output.mkdir(exist_ok=True)
    portable = output / 'bit_pouch_0.7.0_x64-portable.zip'
    if (release / 'bit_pouch.exe').is_file() and not portable.exists():
        with zipfile.ZipFile(portable, 'w', zipfile.ZIP_DEFLATED) as archive:
            archive.write(release / 'bit_pouch.exe', 'bit_pouch.exe')
    web = output / 'bit_pouch_0.7.0_web.zip'
    dist = pouch / 'dist'
    if (dist / 'index.html').is_file() and not web.exists():
        with zipfile.ZipFile(web, 'w', zipfile.ZIP_DEFLATED) as archive:
            for file in sorted(dist.rglob('*')):
                if file.is_file() and file.suffix != '.map' and not file.name.startswith('.'):
                    archive.write(file, file.relative_to(dist))


def prepare_media(repo: Path, upload_root: Path) -> dict[str, int]:
    """Place fixture files under upload_root/automation and return their byte sizes."""
    target = upload_root / "automation"
    target.mkdir(parents=True, exist_ok=True)
    colors = {"public": (42, 132, 84), "circle": (149, 77, 146), "family": (49, 103, 169),
              "private": (147, 91, 52), "trash": (94, 98, 102)}
    names = []
    for name, rgb in colors.items():
        filename = name + ".png"
        (target / filename).write_bytes(_png(rgb))
        # 和 FileService.generateThumbIfImage 一致，宽度 ≤ 480 的站内小图直接复制。
        # 博客封面等列表会先请求 _thumb.jpg，成功读取后不应再次请求原图。
        shutil.copyfile(target / filename, target / (name + "_thumb.jpg"))
        names.append(filename)
    assets = Path(__file__).parent / "assets"
    books = repo / "frontend/public/demo/books"
    copies = {"clip.mp4": assets / "signal.mp4", "trash.mp4": assets / "signal.mp4",
              "tone.mp3": assets / "tone.mp3", "guide.epub": books / "home-kitchen.epub",
              "trash.epub": books / "weekend-escape.epub"}
    for name, source in copies.items():
        shutil.copyfile(source, target / name)
        names.append(name)
    game = upload_root / 'games/qa-nes'
    game.mkdir(exist_ok=True, parents=True)
    (game / 'demo.nes').write_bytes(_nes())
    for uid, name in [(73001, 'owner'), (73002, 'member')]:
        saves = game / 'saves' / f'u{uid}'
        saves.mkdir(exist_ok=True, parents=True)
        dest = saves / f'{name}.state'
        if not dest.exists():
            shutil.copyfile(assets / 'nes-save.state', dest)
    (target / "demo.swf").write_bytes(_swf())
    (target / "notes.txt").write_bytes("自动化测试家庭的共享笔记。\nQA family notes.\n".encode())
    readme = zipfile.ZipInfo("README.txt", date_time=(2024, 1, 1, 0, 0, 0))
    with zipfile.ZipFile(target / "desktop.zip", "w") as archive:
        archive.writestr(readme, "Desktop automation download fixture.\n")
    (target / 'reading.pdf').write_bytes(_pdf())
    (target / 'reading.mobi').write_bytes(_mobi())
    (target / 'reading.txt').write_bytes('第一章 早餐\n牛奶与燕麦。\n第二章 散步\n公园见。\n'.encode())
    names.extend(['reading.pdf', 'reading.txt', 'reading.mobi', 'demo.swf', 'notes.txt', 'desktop.zip'])
    mount = upload_root / 'qa-mount'
    mount.mkdir(exist_ok=True)
    for file in ['notes.txt', 'family.png', 'reading.pdf']:
        shutil.copyfile(target / file, mount / file)
    (mount / 'menu.csv').write_bytes('name,quantity,unit\n牛奶,2,盒\n燕麦,1,袋\n'.encode())
    (mount / 'menu.json').write_bytes('{"breakfast":["牛奶","燕麦"],"count":2}\n'.encode())
    (mount / 'menu.md').write_bytes('# 早餐\n\n- 牛奶\n- 燕麦\n'.encode())
    products(repo, upload_root)
    return {name: (target / name).stat().st_size for name in names}
