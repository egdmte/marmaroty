# Rewrites an 8-bit RGB PNG as RGBA (alpha 255) with the same pixels. Google Play asks for a 32-bit PNG icon,
# and Edge saves fully opaque screenshots as 24-bit. Pure standard library (no imaging package needed).
# Usage: py -3 png_rgba.py <in.png> <out.png>
import struct
import sys
import zlib


def chunks(data):
    i = 8
    while i < len(data):
        n = struct.unpack(">I", data[i:i + 4])[0]
        yield data[i + 4:i + 8], data[i + 8:i + 8 + n]
        i += 12 + n


def paeth(a, b, c):
    p = a + b - c
    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
    return a if pa <= pb and pa <= pc else (b if pb <= pc else c)


src, dst = sys.argv[1], sys.argv[2]
data = open(src, "rb").read()
assert data[:8] == b"\x89PNG\r\n\x1a\n", "not a PNG"
ihdr = idat = None
idat = b""
for kind, body in chunks(data):
    if kind == b"IHDR":
        ihdr = body
    elif kind == b"IDAT":
        idat += body
w, h, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", ihdr)
if ctype == 6:
    open(dst, "wb").write(data)
    print("already RGBA")
    sys.exit(0)
assert depth == 8 and ctype == 2 and interlace == 0, (depth, ctype, interlace)
raw, bpp, stride = zlib.decompress(idat), 3, w * 3
rows, prev, pos = [], bytearray(stride), 0
for _ in range(h):
    f = raw[pos]
    line = bytearray(raw[pos + 1:pos + 1 + stride])
    pos += 1 + stride
    for x in range(stride):
        a = line[x - bpp] if x >= bpp else 0
        b = prev[x]
        c = prev[x - bpp] if x >= bpp else 0
        if f == 1:
            line[x] = (line[x] + a) & 255
        elif f == 2:
            line[x] = (line[x] + b) & 255
        elif f == 3:
            line[x] = (line[x] + (a + b) // 2) & 255
        elif f == 4:
            line[x] = (line[x] + paeth(a, b, c)) & 255
    rows.append(line)
    prev = line
out = bytearray()
for line in rows:
    out.append(0)
    for x in range(w):
        out += line[x * 3:x * 3 + 3] + b"\xff"


def chunk(kind, body):
    return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body) & 0xFFFFFFFF)


png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
    + chunk(b"IDAT", zlib.compress(bytes(out), 9)) + chunk(b"IEND", b"")
open(dst, "wb").write(png)
print(f"{w}x{h} RGB -> RGBA, {len(png)} bytes")
