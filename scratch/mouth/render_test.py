import bpy, os
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.mesh.primitive_uv_sphere_add(radius=1, location=(0,0,0))
obj = bpy.context.object
obj.data.materials.append(bpy.data.materials.new('red'))
obj.data.materials[0].diffuse_color = (1,0,0,1)
cam_data = bpy.data.cameras.new('cam')
cam = bpy.data.objects.new('cam', cam_data)
bpy.context.collection.objects.link(cam)
cam.location = (4,-6,3)
cam.rotation_euler = (1.1, 0, 0.8)
bpy.context.scene.camera = cam
light_data = bpy.data.lights.new('light', 'SUN')
light = bpy.data.objects.new('light', light_data)
bpy.context.collection.objects.link(light)
light.location = (3,-4,5)
light.rotation_euler = (0.6,0.4,0.5)
sc = bpy.context.scene
sc.render.engine = 'BLENDER_WORKBENCH'
sc.display.shading.light = 'STUDIO'
sc.display.shading.color_type = 'MATERIAL'
sc.render.resolution_x = 640
sc.render.resolution_y = 480
sc.render.filepath = '/c/Mods developer/Requiem 1.21.1/scratch/mouth/test.png'
bpy.ops.render.render(write_still=True)
print('RENDER_DONE')
