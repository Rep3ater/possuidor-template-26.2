import struct, json

p = ".hermes/desktop-attachments/mouth.glb"
data = open(p, "rb").read()
length = struct.unpack("<I", data[8:12])[0]
off = 12
chunks = []
while off < length:
    clen = struct.unpack("<I", data[off:off+4])[0]
    ctype = data[off+4:off+8]
    chunk = data[off+8:off+8+clen]
    chunks.append((ctype, chunk))
    off += 8 + clen

j = json.loads(next(c for t, c in chunks if t == b"JSON"))
bink = next(c for t, c in chunks if t == b"BIN\x00")

def read_vecs(ai):
    a = j["accessors"][ai]
    bv = j["bufferViews"][a["bufferView"]]
    start = a.get("byteOffset", 0) + bv.get("byteOffset", 0) + j["buffers"][0].get("byteOffset", 0)
    n = a["count"]
    typ = a["type"]
    fmt = "<%df" % ({'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4}[typ])
    stride = bv.get("byteStride", struct.calcsize(fmt))
    return [struct.unpack_from(fmt, bink, start + i*stride) for i in range(n)]

def mul(A, B):
    return [[sum(A[i][k]*B[k][j] for k in range(4)) for j in range(4)] for i in range(4)]

def mat_from(m):
    return [[m[0],m[4],m[8],m[12]],[m[1],m[5],m[9],m[13]],[m[2],m[6],m[10],m[14]],[m[3],m[7],m[11],m[15]]]

def node_mat(n):
    if "matrix" in n:
        return mat_from(n["matrix"])
    M = [[1,0,0,0],[0,1,0,0],[0,0,1,0],[0,0,0,1]]
    if "translation" in n:
        t = n["translation"]
        M = [[1,0,0,t[0]],[0,1,0,t[1]],[0,0,0,t[2]],[0,0,0,1]]
    if "rotation" in n:
        x,y,z,w = n["rotation"]
        R = [[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w),0],
             [2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w),0],
             [2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y),0],
             [0,0,0,1]]
        M = mul(M, R)
    if "scale" in n:
        s = n["scale"]
        S = [[s[0],0,0,0],[0,s[1],0,0],[0,0,s[2],0],[0,0,0,1]]
        M = mul(M, S)
    return M

roots = j["scenes"][j["scene"]]["nodes"]
world = {r: node_mat(j["nodes"][r]) for r in roots}
stack = list(roots)
while stack:
    i = stack.pop()
    n = j["nodes"][i]
    for c in n.get("children", []):
        world[c] = mul(world[i], node_mat(j["nodes"][c]))
        stack.append(c)

M = world[9]
pos = read_vecs(j["meshes"][0]["primitives"][0]["attributes"]["POSITION"])
wp = []
for x,y,z in pos:
    wp.append((M[0][0]*x+M[0][1]*y+M[0][2]*z+M[0][3],
               M[1][0]*x+M[1][1]*y+M[1][2]*z+M[1][3],
               M[2][0]*x+M[2][1]*y+M[2][2]*z+M[2][3]))
print("glb world first 5", wp[:5])
print("glb world min/max", [min(v[i] for v in wp) for i in range(3)], [max(v[i] for v in wp) for i in range(3)])

b = open("src/main/resources/assets/requiem/other/mouth/mouth.bin", "rb").read()
magic, ver, verts, idx = struct.unpack("<4sIii", b[:16])
off = 16
def floats(n):
    global off
    v = struct.unpack("<%df" % n, b[off:off+4*n])
    off += 4*n
    return v

op=[]; cp=[]; on=[]; cn=[]; uv=[]
for i in range(verts):
    op.append(floats(3)); cp.append(floats(3)); on.append(floats(3)); cn.append(floats(3)); uv.append(floats(2))
print("binary first vertex open", op[0], "closed", cp[0], "openNorm", on[0], "closedNorm", cn[0], "uv", uv[0])
for name, arr in [("open", op), ("closed", cp), ("openNorm", on), ("closedNorm", cn)]:
    mn = [min(v[i] for v in arr) for i in range(3)]
    mx = [max(v[i] for v in arr) for i in range(3)]
    print(name, "min", mn, "max", mx, "size", [mx[i]-mn[i] for i in range(3)])
print("uv min", [min(v[i] for v in uv) for i in range(2)], "max", [max(v[i] for v in uv) for i in range(2)])

print("vertex ratios (binary open / glb world):")
for i in range(10):
    g = wp[i]
    o = op[i]
    print(i, "glb", [round(v,4) for v in g], "bin", [round(v,4) for v in o],
          "ratio", [round(o[k]/g[k],3) if abs(g[k])>1e-6 else None for k in range(3)])