#!/bin/bash
# PIXEL check of the validation contract: screenshot the simulator and print the relative luminance
# of a 30×30 px patch (mean RGB) of empty page background. Dark < 0.25, light > 0.75.
#   pixel.sh <UDID> <out.png> [x y]   (default patch at x=24 y=1800 px, the left margin of the
#                                      Plants tab on iPhone 17; never run it while the key is on screen)
set -euo pipefail
UDID="$1"; OUT="$2"; X="${3:-24}"; Y="${4:-1800}"
xcrun simctl io "$UDID" screenshot "$OUT" > /dev/null 2>&1
python3 - "$OUT" "$X" "$Y" <<'PY'
import struct, sys, zlib
path, x0, y0 = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
data = open(path, "rb").read()
assert data[:8] == b"\x89PNG\r\n\x1a\n", "not a PNG"
pos, idat = 8, b""
while pos < len(data):
    n, kind = struct.unpack(">I4s", data[pos:pos + 8])
    body = data[pos + 8:pos + 8 + n]
    if kind == b"IHDR":
        w, h, depth, ctype = struct.unpack(">IIBB", body[:10])
    elif kind == b"IDAT":
        idat += body
    pos += 12 + n
assert depth == 8 and ctype in (2, 6), f"unsupported PNG depth={depth} type={ctype}"
if x0 + 30 > w or y0 + 30 > h:
    sys.exit(f"patch ({x0},{y0}) is outside the {w}x{h} screenshot: pass x y for this device")
bpp = 4 if ctype == 6 else 3
raw, stride = zlib.decompress(idat), w * bpp
rows, prev, i = [], bytearray(stride), 0
for _ in range(h):
    f, line = raw[i], bytearray(raw[i + 1:i + 1 + stride]); i += 1 + stride
    for k in range(stride):
        a = line[k - bpp] if k >= bpp else 0
        b = prev[k]; c = prev[k - bpp] if k >= bpp else 0
        if f == 1: line[k] = (line[k] + a) & 255
        elif f == 2: line[k] = (line[k] + b) & 255
        elif f == 3: line[k] = (line[k] + (a + b) // 2) & 255
        elif f == 4:
            p = a + b - c; pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
            line[k] = (line[k] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
    rows.append(line); prev = line
s = [0, 0, 0]; n = 0
for y in range(y0, y0 + 30):
    for x in range(x0, x0 + 30):
        for ch in range(3): s[ch] += rows[y][x * bpp + ch]
        n += 1
r, g, b = (v / n / 255 for v in s)
lin = lambda v: v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4
lum = 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
verdict = "dark" if lum < 0.25 else "light" if lum > 0.75 else "between"
print(f"{path}: {w}x{h} patch ({x0},{y0}) rgb=({r*255:.0f},{g*255:.0f},{b*255:.0f}) luminance={lum:.3f} {verdict}")
PY
