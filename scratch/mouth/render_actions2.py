import bpy, os
from mathutils import Vector
p = r"C:\Mods developer\Requiem 1.21.1\.hermes\desktop-attachments\mouth.glb"
out = r"C:\Mods developer\Requiem 1.21.1\scratch\mouth\actions2"
os.makedirs(out, exist_ok=True)
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=p)
arm = next(o for o in bpy.context.scene.objects if o.type == 'ARMATURE')
for o in list(bpy.context.scene.objects):
    if o.name == 'Icosphere':
        bpy.data.objects.remove(o, do_unlink=True)
def make_cam(name, loc, target):
    cd=bpy.data.cameras.new(name); cam=bpy.data.objects.new(name,cd); bpy.context.scene.collection.objects.link(cam)
    cam.location=loc; d=Vector(target)-Vector(loc); cam.rotation_euler=d.to_track_quat('-Z','Y').to_euler(); cd.lens=50; return cam
cams={'front':make_cam('cf',(0,2.0,0.05),(0,0,0)),'side':make_cam('cs',(2.0,0,0),(0,0,0))}
ld=bpy.data.lights.new('sun','SUN'); l=bpy.data.objects.new('sun',ld); bpy.context.scene.collection.objects.link(l)
l.location=(2,-3,3); l.rotation_euler=(0.6,0.3,0.5); l.data.energy=3
ld2=bpy.data.lights.new('fill','SUN'); l2=bpy.data.objects.new('fill',ld2); bpy.context.scene.collection.objects.link(l2)
l2.location=(-3,-2,1); l2.rotation_euler=(0.8,-0.4,-0.6); l2.data.energy=1.2
sc=bpy.context.scene; sc.render.engine='BLENDER_EEVEE'; sc.eevee.taa_render_samples=16
sc.render.resolution_x=320; sc.render.resolution_y=320
sc.world=bpy.data.worlds.new('W'); sc.world.use_nodes=True
sc.world.node_tree.nodes['Background'].inputs[0].default_value=(0.02,0.02,0.02,1)
sc.world.node_tree.nodes['Background'].inputs[1].default_value=1.0
# mute nla, use active action
for tr in arm.animation_data.nla_tracks:
    tr.mute=True
    for st in tr.strips: st.mute=True
print('ACTIONS')
for i,a in enumerate(bpy.data.actions):
    print(i, repr(a.name), tuple(a.frame_range))
# set action helper
def set_action(a):
    arm.animation_data.action=a
def render(tag, frame, cam):
    sc.camera=cam; sc.frame_set(frame); bpy.context.view_layer.update()
    path=os.path.join(out,tag); sc.render.filepath=path; bpy.ops.render.render(write_still=True)
# rest
arm.animation_data.action=None
for frame in (1,48,96):
    for cn,cam in cams.items(): render(f'REST_{frame}_{cn}.png',frame,cam)
# actions by suffix
for a in bpy.data.actions:
    suffix=a.name.split('|')[-1]
    set_action(a)
    for frame in (1,24,48,72,96):
        for cn,cam in cams.items(): render(f'{suffix}_{frame}_{cn}.png',frame,cam)
print('DONE')
