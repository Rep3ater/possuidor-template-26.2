import bpy, json, math
from mathutils import Vector
p = r"C:\Mods developer\Requiem 1.21.1\.hermes\desktop-attachments\mouth.glb"
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=p)
sc = bpy.context.scene
print("SCENE", sc.name, "objects", len(sc.objects))
for o in sc.objects:
    print("OBJ", o.name, "type", o.type, "parent", o.parent.name if o.parent else None,
          "loc", tuple(round(v,4) for v in o.location), "scale", tuple(round(v,4) for v in o.scale),
          "rot", tuple(round(v,4) for v in o.rotation_euler))
    if o.type == 'MESH':
        print("   mesh", o.data.name, "verts", len(o.data.vertices), "polys", len(o.data.polygons),
              "dims_world", tuple(round(v,4) for v in o.dimensions),
              "mats", [m.name if m else None for m in o.data.materials],
              "vg", [v.name for v in o.vertex_groups])
        # world bbox
        pts=[o.matrix_world @ Vector(c) for c in o.bound_box]
        mn=Vector((min(p.x for p in pts), min(p.y for p in pts), min(p.z for p in pts)))
        mx=Vector((max(p.x for p in pts), max(p.y for p in pts), max(p.z for p in pts)))
        print("   bbox_min", tuple(round(v,4) for v in mn), "bbox_max", tuple(round(v,4) for v in mx))
    if o.type == 'ARMATURE':
        print("   armature bones", len(o.data.bones))
        for b in o.data.bones:
            print("     bone", b.name, "head", tuple(round(v,3) for v in b.head_local), "tail", tuple(round(v,3) for v in b.tail_local), "parent", b.parent.name if b.parent else None)
print("ACTIONS", len(bpy.data.actions))
for a in bpy.data.actions:
    print("ACTION", a.name, "frame_range", tuple(a.frame_range), "fcurves", len(a.fcurves))
    for fc in a.fcurves:
        print("   fc", fc.data_path, fc.array_index, "keys", len(fc.keyframe_points))
print("IMAGES", [(i.name, tuple(i.size), i.filepath, i.packed_file is not None) for i in bpy.data.images])
print("TEXTS", [(t.name) for t in bpy.data.textures])
