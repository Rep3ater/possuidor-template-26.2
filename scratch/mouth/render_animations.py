import bpy, os
from mathutils import Vector
p = r"C:\Mods developer\Requiem 1.21.1\.hermes\desktop-attachments\mouth.glb"
out = r"C:\Mods developer\Requiem 1.21.1\scratch\mouth\renders"
os.makedirs(out, exist_ok=True)
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=p)
arm = next(o for o in bpy.context.scene.objects if o.type == 'ARMATURE')
for o in list(bpy.context.scene.objects):
    if o.name == 'Icosphere':
        bpy.data.objects.remove(o, do_unlink=True)
# camera front
cam_data = bpy.data.cameras.new('cam'); cam = bpy.data.objects.new('cam', cam_data)
bpy.context.scene.collection.objects.link(cam)
cam.location = (0, -1.7, 0.0)
cam.rotation_euler = (1.5708, 0, 0)
cam.data.lens = 50
bpy.context.scene.camera = cam
# side camera
cam2_data = bpy.data.cameras.new('cam2'); cam2 = bpy.data.objects.new('cam2', cam2_data)
bpy.context.scene.collection.objects.link(cam2)
cam2.location = (2.2, 0, 0)
cam2.rotation_euler = (1.5708, 0, 1.5708)
cam2.data.lens = 50
# lights
light_data = bpy.data.lights.new('sun', 'SUN'); light = bpy.data.objects.new('sun', light_data)
bpy.context.scene.collection.objects.link(light)
light.location = (2, -3, 3); light.rotation_euler = (0.6, 0.3, 0.5)
light.data.energy = 3
light2_data = bpy.data.lights.new('fill', 'SUN'); light2 = bpy.data.objects.new('fill', light2_data)
bpy.context.scene.collection.objects.link(light2)
light2.location = (-3, -2, 1); light2.rotation_euler = (0.8, -0.4, -0.6)
light2.data.energy = 1.2
sc = bpy.context.scene
sc.render.engine = 'BLENDER_EEVEE'
sc.eevee.taa_render_samples = 16
sc.render.resolution_x = 420; sc.render.resolution_y = 420
sc.world = bpy.data.worlds.new('W'); sc.world.use_nodes = True
sc.world.node_tree.nodes['Background'].inputs[0].default_value = (0.02,0.02,0.02,1)
sc.world.node_tree.nodes['Background'].inputs[1].default_value = 1.0

def set_track(name):
    arm.animation_data.action = None
    for tr in arm.animation_data.nla_tracks:
        tr.mute = (tr.name != name)
    # ensure strips unmuted
    for tr in arm.animation_data.nla_tracks:
        if tr.name == name:
            for st in tr.strips:
                st.mute = False

def mute_all():
    arm.animation_data.action = None
    for tr in arm.animation_data.nla_tracks:
        tr.mute = True
        for st in tr.strips:
            st.mute = True

def render(tag, frame, cam_obj):
    sc.camera = cam_obj
    sc.frame_set(frame)
    bpy.context.view_layer.update()
    path = os.path.join(out, tag)
    sc.render.filepath = path
    bpy.ops.render.render(write_still=True)
    print('RENDERED', path)

tracks = [tr.name for tr in arm.animation_data.nla_tracks]
print('TRACKS', tracks)
for ti, track in enumerate(tracks):
    set_track(track)
    for frame in (1, 48, 96):
        render(f'anim{ti}_f{frame}_front.png', frame, cam)
        render(f'anim{ti}_f{frame}_side.png', frame, cam2)
# rest pose
mute_all()
for frame in (1, 48, 96):
    render(f'REST_f{frame}_front.png', frame, cam)
    render(f'REST_f{frame}_side.png', frame, cam2)
print('DONE')
