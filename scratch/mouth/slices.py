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
arm.animation_data.action = bpy.data.actions[0]
for frame in (1,24,48,72,96):
    bpy.context.scene.frame_set(frame)
    dg = bpy.context.evaluated_depsgraph_get()
    eo = mesh.evaluated_get(dg); em = eo.to_mesh()
    pts = [eo.matrix_world @ v.co for v in em.vertices]
    print('\nFRAME', frame)
    for thr in (0.0,0.05,0.10,0.15,0.20):
        sel=[p for p in pts if p.y > thr]
        if not sel: continue
        print('  Y>',thr,'n',len(sel),'X',round(min(p.x for p in sel),3),round(max(p.x for p in sel),3),
              'Z',round(min(p.z for p in sel),3),round(max(p.z for p in sel),3),
              'Y',round(min(p.y for p in sel),3),round(max(p.y for p in sel),3))
    # posed bones
    for bname in ('MouthUp_01','MouthDown_04'):
        pb = arm.pose.bones.get(bname)
        if pb:
            h = arm.matrix_world @ pb.head; t = arm.matrix_world @ pb.tail
            print('  pose bone', bname, 'head', tuple(round(v,3) for v in h), 'tail', tuple(round(v,3) for v in t))
    eo.to_mesh_clear()
