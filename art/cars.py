"""Renders the app's cars from CC BY 4.0 models made by Sketchfab artists (credits in README.md).

    pip install bpy numpy
    python cars.py <model.glb> <body: hatchback|sedan|suv5|suv7> <view: hero|top> <lamps: 0|1> <width px> <samples> <out.png>

The models are repainted in one paint, their makers' badges, number plates and stickers are left out, and each is mirrored
for right-hand drive. Here x points forward, y to the car's left and z up, in metres.
"""
import math
import os
import re
import sys

import bpy  # before bmesh, which comes with it
import bmesh
import numpy as np
from mathutils import Matrix, Vector

# Every rule is (material, object, finish), both patterns; the first match wins. Finish None leaves the part out.
# only: keep parts between these x, for a file with several cars. track: brings the wheels in under the arches.
# weld: joins two overlapping halves of a panel at y = seam; each is moved by +/- shift and cut there. badge: a blank badge (x, y, z, size) over the hole where the maker's was.
CARS = {
    'hatchback': dict(length=3.96, rules=[
        ('^plate|^logo', '', None), ('', r'_(112|155|158|161)$', None),
        ('^silver', '_121$', 'black'), ('^silver', '', 'rim'),
        ('^red_l', '', 'red'), ('^szyby', r'_(175|294|297)$', 'lens'), ('^szyby', '', 'glass'),
        ('^chrome', r'_(185|188|191|192|198)$', 'lamp'), ('^chrome', '_255$', 'trim'), ('^chrome', '', 'chrome'),
        ('^material$', r'_(51|52|64|65|71|72|81|82)$', 'tyre'), ('^material$', r'_(128|134|275|278)$', 'paint'),
        ('^material$', r'_(240|243|249|272)$', 'cabin'), ('^material_8|^whield|^yellow', '', 'cabin'),
        ('^Material__65', r'_(259|263)$', 'paint'), ('^body', '_291$', 'black'), ('^body', '', 'paint'), ('', '', 'black')]),
    'sedan': dict(length=4.45, weld=dict(left='^mmGroup5_', right='^mmGroup112_', seam=.0385, shift=.0065), badge=(2.150, -.004, .578, .092), rules=[
        ('', r'^mmGroup(71|72)_', None), ('^wire_008008136_3', '', 'paint'), ('^wire_006134006', r'^mmGroup(110|173)_', 'lens'),
        ('^wire_006134006', '', 'glass'), ('^wire_028089177_14', '', 'red'), ('^wire_008008136_2', r'^mmGroup(162|164)_', 'lamp'),
        ('^wire_008008136_2', '', 'chrome'), ('^sentra', r'^mmGroup(82|83|84|89)_', 'chrome'), ('^sentra', '^mmGroup106_', 'cabin'), ('^sentra', '', 'rim'),
        ('^wire_028089177_1', r'^mmGroup1[1-4]\d_', 'tyre'),
        ('^wire_143224087', r'^mmGroup(73|98|99|10\d)_', 'cabin'), ('', '', 'black')]),
    'suv5': dict(length=4.32, track=.92, rules=[
        ('^MP_Logo|^dacia', '', None), ('', r'_(140|187)$', None), ('^Lack', '', 'paint'),
        ('^Reifen', '', 'tyre'), ('^Eisen', r'_(197|198|199|200)$', 'rim'), ('^Chrome$', r'_(189|190|191)$', 'rim'),
        ('^Hecklicht', '', 'red'), ('^Scheinwerfer|^Rifflglas', '', 'lens'), ('^LichtWeiss', '', 'lamp'), ('^Eisen', '_131$', 'lamp'),
        ('^Glas', '_152$', 'lens'), ('^Glas', '', 'glass'), ('^Chrome_Licht|^Spiegel', '', 'chrome'), ('^Eisen', r'_(143|153)$', 'chrome'),
        ('^Velvet|^Bodenstoff', '', 'cabin'), ('', '', 'black')]),
    'suv7': dict(length=4.70, only=(-99, -4), rules=[
        ('^X_MAN', '', None), ('', r'_MAN|020\.\d+_', None), ('^X_UCR_CARPAINT', '', 'paint'), ('^X_UCR_TIRES', 'WHEEL', 'tyre'), ('^X_UCR_TIRES', '', 'black'),
        ('^X_UCR_CHROME', 'WHEEL', 'rim'), ('^X_UCR_CHROME', '', 'chrome'), ('^X_UCR_LIGHT', '', 'lamp'), ('^X_UCR_GLASS_RED', '', 'red'),
        ('^X_UCR_GLASS', r'ZYX0_(033|2SBD\.014)', 'lens'), ('^X_UCR_GLASS', '', 'glass'), ('^X_UCR_LEATHER', '', 'cabin'), ('^X_UCR_WHITE', '', None), ('', '', 'black')]),
}
#             colour             metal rough coat  clear  (clear: how much of what is behind shows through)
FINISHES = {
    'paint':  ((.25, .27, .29), .40, .32, 1.0, 0),
    'glass':  ((.010, .012, .014), 0, .02, 0, 0),
    'lens':   ((.75, .77, .80), 0, .03, 0, .82),
    'red':    ((.30, .008, .008), 0, .10, 1.0, 0),
    'lamp':   ((.78, .79, .80), 1.0, .20, 0, 0),
    'chrome': ((.70, .71, .72), 1.0, .16, 0, 0),
    'trim':   ((.45, .46, .47), 1.0, .28, 0, 0),
    'rim':    ((.42, .43, .45), .85, .32, 0, 0),
    'tyre':   ((.014, .014, .015), 0, .75, 0, 0),
    'black':  ((.013, .013, .014), 0, .50, 0, 0),
    'cabin':  ((.035, .035, .037), 0, .75, 0, 0),
}


def finish(name, lamps):
    colour, metal, rough, coat, clear = FINISHES[name]
    m = bpy.data.materials.new(name); m.use_nodes = True
    n = m.node_tree.nodes; s = n['Principled BSDF']
    s.inputs['Base Color'].default_value = (*colour, 1); s.inputs['Metallic'].default_value = metal
    s.inputs['Roughness'].default_value = rough; s.inputs['Coat Weight'].default_value = coat; s.inputs['Coat Roughness'].default_value = .03
    if name == 'glass': s.inputs['Specular IOR Level'].default_value = .13     # tinted: a soft reflection
    if name == 'lamp' and lamps:
        s.inputs['Emission Color'].default_value = (1, .93, .80, 1); s.inputs['Emission Strength'].default_value = 0.7*lamps
    if clear:
        link = m.node_tree.links; mix = n.new('ShaderNodeMixShader'); see = n.new('ShaderNodeBsdfTransparent')
        mix.inputs[0].default_value = clear
        link.new(s.outputs[0], mix.inputs[1]); link.new(see.outputs[0], mix.inputs[2]); link.new(mix.outputs[0], n['Material Output'].inputs[0])
    return m


def points(o):
    a = np.empty(len(o.data.vertices)*3, np.float32); o.data.vertices.foreach_get('co', a)
    m = np.array(o.matrix_world); return a.reshape(-1, 3) @ m[:3, :3].T + m[:3, 3]


def load(path, cfg, lamps):
    """Imports a model, sorts its parts by finish, and puts it on the ground, facing +x."""
    bpy.ops.import_scene.gltf(filepath=path)
    bpy.context.view_layer.update()
    made, parts = {}, []
    for o in [o for o in bpy.context.scene.objects if o.type == 'MESH']:
        material = o.material_slots[0].material.name if o.material_slots and o.material_slots[0].material else ''
        kind = next(k for m, n, k in cfg['rules'] if re.search(m, material) and re.search(n, re.sub(r'\.\d{3}$', '', o.name) if '_ZYX' not in o.name else o.name))
        x = points(o)[:, 0].mean(); lo, hi = cfg.get('only', (-1e9, 1e9))
        if kind is None or not lo < x < hi: bpy.data.objects.remove(o); continue
        if kind not in made: made[kind] = finish(kind, lamps)
        o.data.materials.clear(); o.data.materials.append(made[kind]); o['finish'] = kind; parts.append(o)
    p = np.concatenate([points(o) for o in parts if o['finish'] in ('paint', 'tyre')])
    lo, hi = p.min(0), p.max(0); mid = (lo + hi)/2; k = cfg['length']/(hi[0] - lo[0])
    fix = Matrix.Diagonal((-k, k, k, 1)) @ Matrix.Translation((-mid[0], -mid[1], -lo[2]))     # turned to +x and mirrored in one step
    where = {o: fix @ o.matrix_world for o in parts}
    for o in parts: o.parent = None
    for o, m in where.items():
        wide = cfg.get('track', 1) if o['finish'] in ('tyre', 'rim') else 1
        o.matrix_world = Matrix.Diagonal((1, wide, 1, 1)) @ m
    for o in list(bpy.context.scene.objects):
        if o.type != 'MESH': bpy.data.objects.remove(o)
    if 'weld' in cfg:
        w = cfg['weld']
        halves = [next(o for o in parts if re.search(w[k], o.name)) for k in ('left', 'right')]; panel = halves[0]
        for o, side in zip(halves, (1, -1)):
            o.data.transform(Matrix.Translation((0, side*w['shift'], 0)) @ o.matrix_world); o.matrix_world = Matrix()
            b = bmesh.new(); b.from_mesh(o.data)
            bmesh.ops.delete(b, geom=[f for f in b.faces if (f.calc_center_median().y - w['seam'])*side < .0005], context='FACES')
            b.to_mesh(o.data); b.free()
        with bpy.context.temp_override(active_object=panel, object=panel, selected_editable_objects=halves, selected_objects=halves): bpy.ops.object.join()
        parts = [o for o in parts if o not in halves[1:]]
        for a in [a.name for a in panel.data.attributes if a.name in ('custom_normal', 'sharp_edge', 'sharp_face')]: panel.data.attributes.remove(panel.data.attributes[a])
        b = bmesh.new(); b.from_mesh(panel.data); bmesh.ops.remove_doubles(b, verts=b.verts, dist=.003); bmesh.ops.recalc_face_normals(b, faces=b.faces)
        for f in b.faces: f.smooth = True
        for e in b.edges: e.smooth = not e.is_manifold or e.calc_face_angle() < math.radians(40)
        b.to_mesh(panel.data); b.free()
    if 'badge' in cfg:
        x, y, z, size = cfg['badge']
        bpy.ops.mesh.primitive_uv_sphere_add(segments=48, ring_count=24, location=(x, y, z), scale=(size*.2, size, size*.72)); o = bpy.context.object
        bpy.ops.object.shade_smooth(); o.data.materials.append(made['chrome']); o['finish'] = 'chrome'; parts.append(o)
    bpy.context.view_layer.update()
    return parts


def softbox(loc, size, power, target=(0, 0, .6), color=(1, 1, 1)):
    l = bpy.data.lights.new('l', 'AREA'); l.shape = 'RECTANGLE'; l.size, l.size_y = size; l.energy = power; l.color = color
    o = bpy.data.objects.new('l', l); o.location = loc
    o.rotation_euler = (Vector(target) - Vector(loc)).to_track_quat('-Z', 'Y').to_euler()
    bpy.context.collection.objects.link(o)


def places(sc, camera, parts, length):
    """Prints where each problem area, wheel and headlamp lands in the picture, as fractions of its width and height."""
    from bpy_extras.object_utils import world_to_camera_view
    deps = bpy.context.view_layer.depsgraph
    tyres = np.concatenate([points(o) for o in parts if o['finish'] == 'tyre'])
    front, rear = (np.ptp(t[:, 0])/2 + t[:, 0].min() for t in (tyres[tyres[:, 0] > 0], tyres[tyres[:, 0] < 0]))
    height = max(points(o)[:, 2].max() for o in parts if o['finish'] == 'paint')
    half = np.abs(tyres[:, 1]).max(); end = length/2
    lamps = np.concatenate([points(o) for o in parts if o['finish'] == 'lamp']); lamps = lamps[(lamps[:, 0] > .6*end) & (lamps[:, 2] > .30*height)]

    def above(x, y): return sc.ray_cast(deps, Vector((x, y, 9)), Vector((0, 0, -1)))[1]
    def beside(x, z):
        while not (hit := sc.ray_cast(deps, Vector((x, 9, z)), Vector((0, -1, 0))))[0]: x *= .98     # past the end of the car: come in
        return hit[1]
    at = dict(COOLING=above(.90*end, 0), ENGINE=above(.70*end, .24), FUEL_AIR=above(.66*end, -.30), ELECTRICAL=above(.56*end, -.52),
              GEARBOX=above(.26*end, 0), BRAKES=beside(front, .34), BODY=above(-.10*end, .1), EXHAUST=beside(-.88*end, .50*height),
              FRONT_LEFT=Vector((front, half, .3)), FRONT_RIGHT=Vector((front, -half, .3)), REAR_LEFT=Vector((rear, half, .3)), REAR_RIGHT=Vector((rear, -half, .3)))
    for name, side in (('LAMP_LEFT', lamps[lamps[:, 1] > 0]), ('LAMP_RIGHT', lamps[lamps[:, 1] < 0])): at[name] = Vector(((side.min(0) + side.max(0))/2).tolist())
    for name, p in at.items():
        q = world_to_camera_view(sc, camera, p); print(f'SPOT {name} {q.x:.3f} {1 - q.y:.3f}')


def main(path, body, view, lamps, width, samples, out):
    cfg = CARS[body]
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    parts = load(path, cfg, lamps)
    cam = bpy.data.cameras.new('c'); co = bpy.data.objects.new('c', cam); sc.collection.objects.link(co); sc.camera = co
    if view == 'hero': target, eye, cam.lens, shape = Vector((.03, .02, .74)), Vector((9.0, 6.0, 2.5)), 88, (1.0, .62)
    else: target, eye, cam.lens, shape = Vector((0, 0, .5)), Vector((0, 0, 16)), 100, (.52, 1.0)
    k = cfg['length']/4.4; target, eye = target*k, eye*k
    co.location = eye
    co.rotation_euler = (0, 0, -math.pi/2) if view == 'top' else (target - eye).to_track_quat('-Z', 'Y').to_euler()
    sc.render.resolution_x, sc.render.resolution_y = (width, round(width*shape[1]/shape[0]))
    # A white studio: an even sky, one large light above, and a long one down each side for the lines on the doors.
    w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True
    w.node_tree.nodes['Background'].inputs[0].default_value = (.80, .82, .85, 1); w.node_tree.nodes['Background'].inputs[1].default_value = .45
    softbox((-.6, 0, 6.5), (6.5, 4.2), 520)
    softbox((1.5, 7.0, 3.6), (8, 1.6), 330)
    softbox((8.0, -3.0, 3.0), (3.4, 2.2), 260)
    bpy.ops.mesh.primitive_plane_add(size=30); floor = bpy.context.object; floor.is_shadow_catcher = True
    f = bpy.data.materials.new('floor'); f.use_nodes = True; f.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value = (.45, .45, .46, 1); floor.data.materials.append(f)
    r = sc.render; r.engine = 'CYCLES'; r.film_transparent = True; r.filepath = out; r.image_settings.color_mode = 'RGBA'
    sc.cycles.samples = samples; sc.cycles.use_denoising = True; sc.cycles.max_bounces = 8; sc.cycles.transparent_max_bounces = 16
    if os.environ.get('THREADS'): r.threads_mode = 'FIXED'; r.threads = int(os.environ['THREADS'])
    sc.view_settings.view_transform = 'AgX'; sc.view_settings.look = 'AgX - Medium High Contrast'
    bpy.context.view_layer.update()
    places(sc, co, parts, cfg['length'])
    if samples: bpy.ops.render.render(write_still=True)


if __name__ == '__main__':
    a = sys.argv[1:]
    main(a[0], a[1], a[2], float(a[3]), int(a[4]), int(a[5]), a[6])
