import math, struct, zlib, sys

W = 512
SS = 4  # supersample per axis

BG = (0x23, 0x23, 0x2E)
GOLD = (0xFF, 0xC4, 0x6B)

SC = 2.4
TX = 25.2
TY = 25.2


def to108(p):
    return (p[0] * SC + TX, p[1] * SC + TY)


def seg(p, a, b):
    ax, ay = a; bx, by = b; px, py = p
    vx, vy = bx - ax, by - ay
    wx, wy = px - ax, py - ay
    t = 0.0 if (vx == 0 and vy == 0) else max(0.0, min(1.0, (wx * vx + wy * vy) / (vx * vx + vy * vy)))
    dx, dy = px - (ax + t * vx), py - (ay + t * vy)
    return math.hypot(dx, dy)


# shapes in 24-space units; each is a distance function returning "inside if < 0"
def circle(c, r):
    return lambda p: math.hypot(p[0] - c[0], p[1] - c[1]) - r


def rect(x0, y0, x1, y1):
    def f(p):
        dx = max(x0 - p[0], 0.0, p[0] - x1)
        dy = max(y0 - p[1], 0.0, p[1] - y1)
        return math.hypot(dx, dy) if (dx or dy) else -min(p[0] - x0, x1 - p[0], p[1] - y0, y1 - p[1])
    return f


def bar(a, b, w):
    return lambda p: seg(p, a, b) - w / 2.0


SHAPES = [
    circle((12, 12), 3.8),
    rect(11.2, 1.5, 12.8, 4.8),
    rect(11.2, 19.2, 12.8, 22.5),
    rect(1.5, 11.2, 4.8, 12.8),
    rect(19.2, 11.2, 22.5, 12.8),
    bar((4.75, 5.05), (7.05, 7.35), 1.55),
    bar((16.95, 16.65), (19.25, 18.95), 1.55),
    bar((18.05, 7.45), (15.75, 9.75), 1.55),
    bar((5.85, 18.95), (3.55, 21.25), 1.55),
    bar((4.4, 19.6), (19.6, 4.4), 1.7),
]

cov = [[0.0] * W for _ in range(W)]
inv = 108.0 / W
for py in range(W):
    for px in range(W):
        hits = 0
        for sy in range(SS):
            for sx in range(SS):
                p = ((px + (sx + 0.5) / SS) * inv, (py + (sy + 0.5) / SS) * inv)
                q = to108(p)
                if any(f(q) < 0 for f in SHAPES):
                    hits += 1
        cov[py][px] = hits / (SS * SS)

raw = bytearray()
for py in range(W):
    raw.append(0)
    for px in range(W):
        a = cov[py][px]
        rgb = [int(BG[i] * (1 - a) + GOLD[i] * a) for i in range(3)]
        raw += bytes(rgb)


def chunk(tag, data):
    return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff)


png = b'\x89PNG\r\n\x1a\n'
png += chunk(b'IHDR', struct.pack('>IIBBBBB', W, W, 8, 2, 0, 0, 0))
png += chunk(b'IDAT', zlib.compress(bytes(raw), 9))
png += chunk(b'IEND', b'')

out = sys.argv[1] if len(sys.argv) > 1 else 'icon_preview.png'
open(out, 'wb').write(png)
print('wrote', out, len(png))
