import bpy
from mathutils import Vector
p = r"C:\Mods developer\Requiem 1.21.1\.hermes\desktop-attachments\mouth.glb"
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=p)
arm = next(o for o in bpy.context.scene.objects if o.type == 'ARMATURE')
mesh = next(o for o in bpy.context.scene.objects if o.type == 'MESH' and o.name != 'Icosphere')
for tr in arm.animation_data.nla_tracks:
    tr.mute=True
    for st in tr.strips: st.mute=True
arm.animation_data.action = bpy.data.actions[0]  # MagicTrick
# ensure action assigned
print('ACTION', arm.animation_data.action.name)
for frame in (1,24,48,72,96):
    bpy.context.scene.frame_set(frame)
    dg = bpy.context.evaluated_depsgraph_get()
    eo = mesh.evaluated_get(dg)
    em = eo.to_mesh()
    pts = [eo.matrix_world @ v.co for v in em.vertices]
    mn = Vector((min(p.x for p in pts), min(p.y for p in pts), min(p.z for p in pts)))
    mx = Vector((max(p.x for p in pts), max(p.y for p in pts), max(p.z for p in pts)))
    print('\nFRAME', frame, 'mesh bbox min', tuple(round(v,4) for v in mn), 'max', tuple(round(v,4) for v in mx), 'size', tuple(round(v,4) for v in (mx-mn)))
    # front vertices (max Y side): use Y > 0.15*maxY
    ymax = max(p.y for p in pts); front = [p for p in pts if p.y > ymax - 0.05]
    if front:
        print('  front n', len(front), 'X', round(min(p.x for p in front),4), round(max(p.x for p in front),4),
              'Z', round(min(p.z for p in front),4), round(max(p.z for p in front),4),
              'Y', round(min(p.y for p in front),4), round(max(p.y for p in front),4))
    for bname in ('MouthUp_01','MouthDown_04','Tongue_05'):
        b = arm.data.bones.get(bname)
        if b:
            h = arm.matrix_world @ b.head_local; t = arm.matrix_world @ b.tail_local
            print('  bone', bname, 'head', tuple(round(v,4) for v in h), 'tail', tuple(round(v,4) for v in t))
    eo.to_mesh_clear()
