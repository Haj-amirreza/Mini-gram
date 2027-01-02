"""Optional private packaging step. Input backup.json, output profiles.json and photos/.
Use only for permitted public handles. Dependencies: Pillow, beautifulsoup4.
"""
import datetime
import io
import json
import os
import re
import subprocess
import time
from pathlib import Path
from urllib.parse import urlsplit

from bs4 import BeautifulSoup
from PIL import Image

os.umask(0o077)


def fetch(url):
    time.sleep(1)
    result = subprocess.run(
        ["curl", "-q", "-s", "--max-time", "14", "--max-filesize", "2500000",
         "--write-out", "%{http_code}", url], capture_output=True)
    status = result.stdout[-3:]
    if status == b"429":
        raise SystemExit("Rate limit reached. Stop and try later.")
    if result.returncode or status != b"200":
        return b""
    return result.stdout[:-3]


def public_profile(peer):
    handle = peer[1:]
    url = "https://t.me/" + handle
    page = BeautifulSoup(fetch(url), "html.parser")

    def field(name):
        node = page.select_one(".tgme_page_" + name)
        if not node:
            return ""
        for br in node.select("br"):
            br.replace_with("\n")
        return node.get_text().strip()

    if not any(a["href"].lower() == "tg://resolve?domain=" + handle
               for a in page.select("a[href]")) or "subscribers" not in field("extra"):
        return None
    profile = dict(title=field("title"), count=field("extra"), bio=field("description"),
                   source=url, observed=datetime.datetime.now(datetime.timezone.utc).date().isoformat())
    node = page.select_one("img.tgme_page_photo_image")
    src = node.get("src", "") if node else ""
    endpoint = urlsplit(src)
    if endpoint.scheme != "https" or not re.fullmatch(
            r"cdn[0-9]*[.](cdn-telegram[.]org|telesco[.]pe)", endpoint.netloc):
        return profile
    try:
        with Image.open(io.BytesIO(fetch(src))) as image:
            if max(image.size) <= 2048:
                image.thumbnail((160, 160))
                path = Path("photos", handle + ".jpg")
                image.convert("RGB").save(path, quality=84)
                profile["photo"] = path.name
    except (OSError, Image.DecompressionBombError):
        pass
    return profile


if __name__ == "__main__":
    source = json.loads(Path("backup.json").read_text())
    out = Path("profiles.json")
    cache = json.loads(out.read_text()) if out.exists() else {}
    Path("photos").mkdir(exist_ok=True)
    for peer in sorted({k for group in source["index"].values() for k in group}):
        if not re.fullmatch("@[a-z0-9_]{3,32}", peer):
            continue
        if cache.get(peer, {}).get("photo") and Path("photos", peer[1:] + ".jpg").exists():
            continue
        item = public_profile(peer)
        if item:
            cache[peer] = item
            tmp = out.with_suffix(".tmp")
            tmp.write_text(json.dumps(cache, ensure_ascii=False))
            tmp.replace(out)
    print("Profiles:", len(cache), "photos:", sum("photo" in x for x in cache.values()))
