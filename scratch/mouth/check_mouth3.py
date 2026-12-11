import struct, math

p = "src/main/resources/assets/requiem/other/mouth/mouth.bin"
b = open(p, "rb").read()
magic, ver, nverts, nidx = struct.unpack("<4sIii", b[:16])
print("header", magic, ver, nverts, nidx, "size", len(b))

off = 16
def read_floats(n):
    global off
    vals = struct.unpack("<%df" % n, b[off:off+4*n])
    off += 4*n
    return vals

open_pos = [read_floats(3) for _ in range(nverts)]
closed_pos = [read_floats(3) for _ in range(nverts)]
open_norm = [read_floats(3) for _ in range(nverts)]
closed_norm = [read_floats(3) for _ in range(nverts)]
uv = [read_floats(2) for _ in range(nverts)]
indices = list(struct.unpack("<%dI" % nidx, b[off:off+4*nidx]))
off += 4*nidx

print("consumed", off, "of", len(b))
for name, arr in [("open_pos", open_pos), ("closed_pos", closed_pos), ("open_norm", open_norm), ("closed_norm", closed_norm)]:
    mn = [min(v[i] for v in arr) for i in range(3)]
    mx = [max(v[i] for v in arr) for i in range(3)]
    print(name, "min", [round(x,4) for x in mn], "max", [round(x,4) for x in mx], "size", [round(mx[i]-mn[i],4) for i in range(3)])
print("uv min", [round(min(v[i] for v in uv),6) for i in range(2)], "max", [round(max(v[i] for v in uv),6) for i in range(2)])
print("first vertex", open_pos[0], closed_pos[0], open_norm[0], closed_norm[0], uv[0])
print("first index tris", len(indices)//3, "index range", min(indices), max(indices))
print("degenerate", sum(1 for i in range(0, nidx, 3) if len({indices[i], indices[i+1], indices[i+2]}) < 3))
# normal lengths
lens = [math.sqrt(sum(c*c for c in v)) for v in open_norm]
print("open normal length min/max", min(lens), max(lens))
lens = [math.sqrt(sum(c*c for c in v)) for v in closed_norm]
print("closed normal length min/max", min(lens), max(lens))