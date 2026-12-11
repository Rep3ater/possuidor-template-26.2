import bpy, os, math
from mathutils import Vector
p = r"C:\Mods developer\Requiem 1.21.1\.hermes\desktop-attachments\mouth.glb"
out = r"C:\Mods developer\Requiem 1.21.1\scratch\mouth\views"
os.makedirs(out, exist_ok=True)
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=p)
arm = next(o for o in bpy.context.scene.objects if o.type == 'ARMATURE')
for o in list(bpy.context.scene.objects):
    if o.name == 'Icosphere':
        bpy.data.objects.remove(o, do_unlink=True)

def make_cam(name, loc, target):
    cd = bpy.data.cameras.new(name); cam = bpy.data.objects.new(name, cd)
    bpy.context.scene.collection.objects.link(cam)
    cam.location = loc
    d = Vector(target) - Vector(loc)
    cam.rotation_euler = d.to_track_quat('-Z','Y').to_euler()
    cd.lens = 50
    return cam

cams = {
 'front_minus_y': make_cam('cam_fm', (0,-2.0,0.05), (0,0,0)),
 'front_plus_y': make_cam('cam_fp', (0,2.0,0.05), (0,0,0)),
 'side_plus_x': make_cam('cam_sx', (2.0,0,0), (0,0,0)),
 'side_minus_x': make_cam('cam_mx', (-2.0,0,0), (0,0,0)),
}
light_data = bpy.data.lights.new('sun','SUN'); light = bpy.data.objects.new('sun', light_data)
bpy.context.scene.collection.objects.link(light)
light.location = (2,-3,3); light.rotation_euler = (0.6,0.3,0.5); light.data.energy=3
light2_data = bpy.data.lights.new('fill','SUN'); light2 = bpy.data.objects.new('fill', light2_data)
bpy.context.scene.collection.objects.link(light2)
light2.location = (-3,-2,1); light2.rotation_euler = (0.8,-0.4,-0.6); light2.data.energy=1.2
sc = bpy.context.scene
sc.render.engine='BLENDER_EEVEE'; sc.eevee.taa_render_samples=16
sc.render.resolution_x=360; sc.render.resolution_y=360
sc.world = bpy.data.worlds.new('W'); sc.world.use_nodes=True
sc.world.node_tree.nodes['Background'].inputs[0].default_value=(0.02,0.02,0.02,1)
sc.world.node_tree.nodes['Background'].inputs[1].default_value=1.0

def set_track(name):
    arm.animation_data.action=None
    for tr in arm.animation_data.nla_tracks:
        tr.mute = (tr.name != name)
        for st in tr.strips: st.mute=False

def mute_all():
    arm.animation_data.action=None
    for tr in arm.animation_data.nla_tracks:
        tr.mute=True
        for st in tr.strips: st.mute=True

def render(tag, frame, cam):
    sc.camera=cam; sc.frame_set(frame); bpy.context.view_layer.update()
    path=os.path.join(out,tag); sc.render.filepath=path; bpy.ops.render.render(write_still=True)
    print('RENDERED',path)

tracks=[tr.name for tr in arm.animation_data.nla_tracks]
print('TRACKS', tracks)
# anim0 (Up-Down) frames 1,48,96 all views
set_track(tracks[2])  # Up-Down last
for frame in (1,48,96):
    for cn,cam in cams.items():
        render(f'anim0_f{frame}_{cn}.png', frame, cam)
# rest
mute_all()
for frame in (1,48,96):
    for cn,cam in cams.items():
        render(f'REST_f{frame}_{cn}.png', frame, cam)
print('DONE')
