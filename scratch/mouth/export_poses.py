import bpy, struct, math, os, json
from mathutils import Vector
p = r"C:\Mods developer\Requiem 1.21.1\.hermes\desktop-attachments\mouth.glb"
out = r"C:\Mods developer\Requiem 1.21.1\scratch\mouth\mouth.bin"
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=p)
arm = next(o for o in bpy.context.scene.objects if o.type == 'ARMATURE')
mesh = next(o for o in bpy.context.scene.objects if o.type == 'MESH' and o.name != 'Icosphere')
for tr in arm.animation_data.nla_tracks:
    tr.mute=True
    for st in tr.strips: st.mute=True
arm.animation_data.action = bpy.data.actions[0]  # MagicTrick

def extract(frame):
    bpy.context.scene.frame_set(frame)
    dg = bpy.context.evaluated_depsgraph_get()
    eo = mesh.evaluated_get(dg)
    em = eo.to_mesh()
    em.calc_loop_triangles()
    pts = [eo.matrix_world @ v.co for v in em.vertices]
    tris = [tuple(lt.vertices) for lt in em.loop_triangles]
    uv_layer = em.uv_layers.active
    uvs = [(0.5,0.5) for _ in pts]
    if uv_layer is not None:
        for li, loop in enumerate(em.loops):
            vi = loop.vertex_index
            if uvs[vi] == (0.5,0.5):
                uvs[vi] = tuple(uv_layer.data[li].uv)
    eo.to_mesh_clear()
    return pts, tris, uvs

wo, tri_o, uvo = extract(48)
wc, tri_c, uvc = extract(72)
print('verts', len(wo), len(wc), 'tris', len(tri_o), len(tri_c), 'same topology', tri_o == tri_c, 'uv same', uvo == uvc)
allp = wo + wc
minx = min(p.x for p in allp); maxx = max(p.x for p in allp)
miny = min(p.y for p in allp); maxy = max(p.y for p in allp)
minz = min(p.z for p in allp); maxz = max(p.z for p in allp)
print('bbox', tuple(round(v,4) for v in (minx,maxx,miny,maxy,minz,maxz)))
width = maxx-minx
S = 13.0 / width
open_min_z = min(p.z for p in wo)
closed_min_z = min(p.z for p in wc)
print('scale', S, 'open_min_z', open_min_z, 'closed_min_z', closed_min_z, 'height open', (maxz-open_min_z)*S, 'depth', (maxy-miny)*S)
center_x = (minx+maxx)/2.0
center_z = (miny+maxy)/2.0
def transform(v):
    return Vector(((-v.x - center_x) * S, (v.z - open_min_z) * S, (v.y - center_z) * S))

def make_data(pts_world, tris, uvs):
    tp = [transform(p) for p in pts_world]
    n = len(tp)
    normals = [Vector((0.0,0.0,0.0)) for _ in range(n)]
    out_tris = []
    for vi in tris:
        if len(vi) != 3: continue
        a,b,c = (tp[i] for i in vi)
        nrm = (b-a).cross(c-a)
        if nrm.length < 1e-9: continue
        nrm.normalize()
        for i in vi: normals[i] += nrm
        out_tris.append((vi[0],vi[1],vi[2]))
    for i in range(n):
        if normals[i].length < 1e-9: normals[i] = Vector((0,0,1))
        else: normals[i].normalize()
    return tp, normals, uvs, out_tris

to, no, uvo2, tri_o2 = make_data(wo, tri_o, uvo)
tc, nc, uvc2, tri_c2 = make_data(wc, tri_c, uvc)
print('final tris', len(tri_o2), len(tri_c2), 'same', tri_o2 == tri_c2, 'uv same', uvo2 == uvc2)
with open(out, 'wb') as f:
    f.write(b'MTHM'); f.write(struct.pack('<i', 1)); f.write(struct.pack('<i', len(to))); f.write(struct.pack('<i', len(tri_o2)*3))
    for arr in (to, tc):
        for v in arr: f.write(struct.pack('<fff', v.x, v.y, v.z))
    for arr in (no, nc):
        for v in arr: f.write(struct.pack('<fff', v.x, v.y, v.z))
    for uv in uvo2: f.write(struct.pack('<ff', uv[0], uv[1]))
    for tri in tri_o2: f.write(struct.pack('<iii', *tri))
print('wrote', out, os.path.getsize(out))
meta = {'vertices': len(to), 'triangles': len(tri_o2), 'scale': S, 'open_min_z': open_min_z, 'closed_min_z': closed_min_z,
        'width_blocks': width*S, 'height_open_blocks': (maxz-open_min_z)*S, 'depth_blocks': (maxy-miny)*S,
        'origin_at_open_min_z': True}
json.dump(meta, open(r'C:\Mods developer\Requiem 1.21.1\scratch\mouth\mouth_meta.json','w'), indent=1)
print(json.dumps(meta, indent=1))
