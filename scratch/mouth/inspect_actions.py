import bpy
from mathutils import Vector
p = r"C:\Mods developer\Requiem 1.21.1\.hermes\desktop-attachments\mouth.glb"
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=p)
arm = next(o for o in bpy.context.scene.objects if o.type == 'ARMATURE')
print('ARM', arm.name, 'anim_data', arm.animation_data)
if arm.animation_data:
    print(' action', arm.animation_data.action, 'nla', len(arm.animation_data.nla_tracks))
    for tr in arm.animation_data.nla_tracks:
        print('  track', tr.name, 'mute', tr.mute, 'strips', len(tr.strips))
        for st in tr.strips:
            print('   strip', st.name, st.frame_start, st.frame_end, st.action)
print('ACTIONS')
for a in bpy.data.actions:
    print('ACTION', repr(a.name), 'frames', tuple(a.frame_range), 'layers', len(a.layers))
    for li,layer in enumerate(a.layers):
        for si,strip in enumerate(layer.strips):
            print('  layer',li,'strip',si,strip.frame_start,strip.frame_end)
            try:
                cb = strip.channelbag(0)
                print('   fcurves', len(cb.fcurves) if cb else None)
                if cb:
                    for fc in cb.fcurves[:8]:
                        print('    ', fc.data_path, fc.array_index, len(fc.keyframe_points))
            except Exception as e:
                print('   err', e)
# clear icosphere
for o in list(bpy.context.scene.objects):
    if o.name == 'Icosphere':
        bpy.data.objects.remove(o, do_unlink=True)
# camera front
cam_data = bpy.data.cameras.new('cam'); cam = bpy.data.objects.new('cam', cam_data)
bpy.context.scene.collection.objects.link(cam)
cam.location = (0, -6, 0.02)
cam.rotation_euler = (1.5708, 0, 0)
bpy.context.scene.camera = cam
light_data = bpy.data.lights.new('sun', 'SUN'); light = bpy.data.objects.new('sun', light_data)
bpy.context.scene.collection.objects.link(light)
light.location = (2, -4, 4); light.rotation_euler = (0.6, 0.3, 0.5)
sc = bpy.context.scene
sc.render.engine = 'BLENDER_EEVEE_NEXT'
sc.eevee.taa_render_samples = 16
sc.render.resolution_x = 512; sc.render.resolution_y = 512
sc.render.film_transparent = False
sc.world = bpy.data.worlds.new('W'); sc.world.use_nodes = True
sc.render.filepath = r'C:\Mods developer\Requiem 1.21.1\scratch\mouth\rest_front.png'
bpy.context.scene.frame_set(1)
bpy.ops.render.render(write_still=True)
print('RENDERED')
