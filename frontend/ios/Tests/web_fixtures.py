"""Generate local, non-executable ZIP fixtures for the native iOS reader."""

from pathlib import Path
import stat
import sys
import zipfile


root = Path(sys.argv[1])
root.mkdir(parents=True, exist_ok=True)
for case in ("valid", "paths", "link", "duplicate", "missing"):
    with zipfile.ZipFile(root / (case + ".zip"), "w", zipfile.ZIP_DEFLATED) as z:
        if case != "missing":
            z.writestr("index.html", "test", zipfile.ZIP_STORED)
        z.writestr("assets/网页.txt", "测试" * 2000)
        if case == "paths":
            z.writestr("../outside", "invalid")
        if case == "link":
            link = zipfile.ZipInfo("shortcut")
            link.external_attr = (stat.S_IFLNK | 0o777) << 16
            z.writestr(link, "index.html")
        if case == "duplicate":
            z.writestr("INDEX.html", "duplicate")
