"""Render the offline FITMango training stickers. Run Blender in background:
blender -b --factory-startup -t 4 -P tools/render_sport_clay.py
Then convert the transparent PNG renders in /tmp/fitmango-clay to 144px WebP.
"""
from pathlib import Path
import math
import bpy
from mathutils import Vector

OUT = Path("/tmp/fitmango-clay")
OUT.mkdir(exist_ok=True)

def mat(name, hex_color):
    value = bpy.data.materials.new(name)
    value.use_nodes = True
    shader = value.node_tree.nodes.get("Principled BSDF")
    srgb = [int(hex_color[i:i+2], 16) / 255 for i in (0, 2, 4)]
    shader.inputs["Base Color"].default_value = tuple(
        x / 12.92 if x < .04045 else ((x + .055) / 1.055) ** 2.4 for x in srgb
    ) + (1,)
    shader.inputs["Roughness"].default_value = .65
    return value

def finish(obj, material, bevel=0):
    obj.data.materials.append(material)
    if bevel:
        b = obj.modifiers.new("Soft clay edges", "BEVEL")
        b.width, b.segments = bevel, 5
        normals = obj.modifiers.new("Weighted normals", "WEIGHTED_NORMAL")
        normals.keep_sharp = True
    for face in obj.data.polygons:
        face.use_smooth = True
    return obj

def box(pos, dims, material, bevel):
    bpy.ops.mesh.primitive_cube_add(size=1, location=pos)
    obj = bpy.context.object
    obj.dimensions = dims
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    return finish(obj, material, bevel)

def ellipsoid(pos, dims, material):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=40, ring_count=24, location=pos)
    obj = bpy.context.object
    obj.scale = dims
    return finish(obj, material)

def rod(a, b, radius, material, vertices=40, bevel=.035):
    start, end = Vector(a), Vector(b)
    d = end - start
    bpy.ops.mesh.primitive_cylinder_add(vertices=vertices, radius=radius, depth=d.length, location=(start+end)*.5)
    obj = bpy.context.object
    obj.rotation_euler = d.to_track_quat('Z', 'Y').to_euler()
    return finish(obj, material, bevel)

def begin(target, view, scale):
    bpy.ops.object.select_all(action='SELECT')
    bpy.ops.object.delete(use_global=False)
    s = bpy.context.scene
    s.render.engine = 'CYCLES'
    s.cycles.samples = 96
    s.cycles.use_denoising = False
    s.render.film_transparent = True
    s.render.resolution_x = s.render.resolution_y = 288
    s.render.resolution_percentage = 100
    s.render.image_settings.file_format = 'PNG'
    s.render.image_settings.color_mode = 'RGBA'
    s.view_settings.view_transform = 'AgX'
    s.world.use_nodes = True
    s.world.node_tree.nodes.get("Background").inputs[0].default_value = (.70, .75, .88, 1)
    s.world.node_tree.nodes.get("Background").inputs[1].default_value = .48
    position = Vector(target) + Vector(view)
    bpy.ops.object.camera_add(location=position)
    s.camera = bpy.context.object
    s.camera.rotation_euler = (Vector(target)-position).to_track_quat('-Z','Y').to_euler()
    s.camera.data.type = 'ORTHO'
    s.camera.data.ortho_scale = scale
    for location, strength, size, color in [
        ((-4,-4,7), 550, 4.2, (1,.88,.74)),
        ((4,1,4), 330, 3.8, (.85,.92,1)),
        ((-1,5,5), 260, 3.4, (1,.94,.84)),
    ]:
        bpy.ops.object.light_add(type='AREA', location=location)
        light = bpy.context.object
        light.rotation_euler = (Vector(target)-light.location).to_track_quat('-Z','Y').to_euler()
        light.data.energy, light.data.size, light.data.color = strength, size, color

def render(name):
    bpy.context.scene.render.filepath = str(OUT / f"sport_clay_{name}.png")
    bpy.ops.render.render(write_still=True)

begin((0,0,0), (3,-6,7), 3.65)
orange, amber, cream, cocoa = [mat(n,c) for n,c in [
    ("Mango","FF8629"), ("Amber","FDAB48"), ("Cream","FFE4BE"), ("Cocoa","563A47")]]
rod((-1.15,0,0),(1.15,0,0),.16,cocoa)
for side in (-1,1):
    rod((side*.81,0,0),(side*1.25,0,0),.59,orange,8,.095)
    rod((side*.64,0,0),(side*.9,0,0),.48,amber,8,.065)
    rod((side*1.22,0,0),(side*1.30,0,0),.22,cream,40,.035)
for i in range(-3,4):
    x = i*.074
    rod((x-.016,0,0),(x+.016,0,0),.17,cocoa,32,.012)
render("strength")

begin((0,0,.45), (2,-6,6), 3.6)
mint, fern, milk, dark = [mat(n,c) for n,c in [
    ("Mint","74DBC0"), ("Fern","408D83"), ("Milk","FFF4DD"), ("Ink","225552")]]
def shoe_shell(sections, material, sub=2):
    verts, faces = [], []
    steps = 20
    for x,w,b,t in sections:
        for j in range(steps):
            angle = 2*math.pi*j/steps
            verts.append((x,w*math.cos(angle), (b+t)/2 + (t-b)/2 * math.sin(angle)))
    for i in range(len(sections)-1):
        for j in range(steps):
            a=i*steps+j
            b=i*steps+(j+1)%steps
            faces.append((a,b,b+steps,a+steps))
    faces.append(tuple(range(steps-1,-1,-1)))
    faces.append(tuple((len(sections)-1)*steps+j for j in range(steps)))
    mesh=bpy.data.meshes.new("Sneaker profile")
    mesh.from_pydata(verts, [], faces)
    mesh.update()
    ob=bpy.data.objects.new("Sneaker",mesh)
    bpy.context.collection.objects.link(ob)
    smooth=ob.modifiers.new("Clay surface","SUBSURF")
    smooth.levels, smooth.render_levels = sub, sub
    finish(ob,material)
shoe_shell([(-1.37,.28,.08,.33),(-1.22,.47,.02,.35),(-.72,.47,.02,.37),
            (-.10,.44,.02,.37),(.6,.54,.02,.34),(1.21,.47,.05,.40),(1.46,.20,.20,.43)],milk)
shoe_shell([(-1.34,.15,.25,1.00),(-1.23,.35,.21,1.19),(-.73,.43,.22,1.10),
            (-.28,.43,.22,.88),(.22,.46,.23,.59),(.72,.52,.24,.53),(1.25,.42,.27,.47),(1.41,.17,.31,.43)],mint)
ellipsoid((-.94,0,1.0),(.34,.235,.12),dark)
for x,z in [(-.67,1.034),(-.49,.975),(-.31,.881),(-.13,.786)]:
    rod((x-.055,-.26,z),(x+.035,.25,z+.014),.045,milk,24,.022)
rod((-.55,-.41,.59),(-.09,-.44,.41),.045,fern,24,.018)
rod((-.09,-.44,.41),(.37,-.47,.50),.045,fern,24,.018)
render("run")

begin((0,0,.10), (2,-5,8), 3.62)
lav, lilac, deep, peach, ice = [mat(n,c) for n,c in [
    ("Lavender","9E8BE9"), ("Lilac","C2B2F7"), ("Deep plum","364062"),
    ("Peach","F5B295"), ("Ice","B6F1DC")]]
strap=box((0,0,-.02),(1.02,2.93,.28),lav,.135)
for y in (-1.24,-1.03,1.08,1.27):
    box((0,y,.125),(.57,.068,.037),lilac,.017)
box((0,0,.18),(1.67,1.76,.47),lilac,.21)
box((0,0,.424),(1.43,1.50,.095),deep,.043)
rod((.81,.30,.20),(1.0,.30,.20),.13,lav,32,.026)
for i in range(12):
    a=math.tau*i/12
    ellipsoid((math.sin(a)*.49,math.cos(a)*.52,.477),(.038,.038,.025),ice)
rod((0,0,.489),(.24,.16,.489),.042,peach,24,.025)
rod((0,0,.493),(-.13,.33,.493),.042,ice,24,.025)
ellipsoid((0,0,.509),(.071,.071,.038),peach)
render("watch")
