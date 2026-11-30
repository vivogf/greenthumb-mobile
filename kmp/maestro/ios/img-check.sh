#!/bin/bash
# IMG-CHECK of the validation contract: downloads one image URL and prints the format, the pixel size
# and the APP1 segments (EXIF / XMP). Usage: img-check.sh <url>
set -euo pipefail
F=$(mktemp /tmp/gt-img.XXXXXX)
trap 'rm -f "$F"' EXIT
curl -sS -o "$F" "${1:?url}"
sips -g format -g pixelWidth -g pixelHeight "$F" | tail -3
python3 - "$F" <<'PY'
import sys
b = open(sys.argv[1], "rb").read()
print("SOI", b[:2].hex())
i, app1 = 2, []
while i < len(b) - 4 and b[i] == 0xFF:
    marker = b[i + 1]
    if marker in (0xD9, 0xDA):  # end of image / start of scan: no more header segments
        break
    length = int.from_bytes(b[i + 2:i + 4], "big")
    if marker == 0xE1:
        app1.append(b[i + 4:i + 4 + 30].split(b"\0")[0].decode("latin1"))
    i += 2 + length
print("APP1 segments:", len(app1), app1)
print("Exif header anywhere:", b"Exif\x00\x00" in b, "| XMP anywhere:", b"http://ns.adobe.com/xap" in b)
PY
