"""Renders the app's cars from CC0 models, repainted in one silver.

    pip install bpy numpy
    python cars.py <model.glb> <view: hero|top|side> <lamps: 0|1> <width px> <samples> <out.png> [paint: 1|0]

The models come from https://mint.gg/free-3d-models/<file name without .glb> and are in the public domain (CC0 1.0).
They face +y after import. Here x points forward, y to the car's left and z up, in metres.
"""
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Matrix, Vector

# Length of each car in metres, the heights where its windows start and end, and boxes around its headlamps:
# (x from, x to, |y| from, |y| to, z from, z to).
CARS = {
    'lime-green-hatchback-car': dict(name='hatchback', length=3.95, window=.92, roof=1.42, lamps=[(1.53, 9, .45, 9, .675, .785)]),
    'gold-sedan-car': dict(name='sedan', length=4.45, window=.92, roof=1.355, lamps=[(1.78, 9, .45, 9, .645, .755)]),
    'blue-crossover-suv': dict(name='suv5', length=4.30, window=1.02, roof=1.565, lamps=[(1.68, 9, .45, 9, .87, .985)]),
    'white-luxury-suv': dict(name='suv7', length=4.70, window=1.12, roof=1.68, lamps=[(1.92, 9, .55, 9, .975, 1.11)]),
}
SILVER = (.50, .53, .56)


def load(path, length):
    bpy.ops.import_scene.gltf(filepath=path)
    car = next(o for o in bpy.data.objects if o.type == 'MESH')
    bpy.context.view_layer.update()
    m = car.matrix_world.copy()
    p = np.array([(m @ v.co)[:] for v in car.data.vertices])
    lo, hi = p.min(0), p.max(0)
    mid = (lo + hi)/2
    scale = length/(hi[1] - lo[1])
    fix = Matrix.Scale(scale, 4) @ Matrix.Rotation(math.pi/2, 4, 'Z') @ Matrix.Translation((-mid[0], -mid[1], -lo[2]))
    car.parent = None
    car.matrix_world = fix @ m
    bpy.context.view_layer.update()
    return car


def paint_colour(car, pixels):
    """The colour most common on the doors."""
    h, w = pixels.shape[:2]
    me, m = car.data, car.matrix_world
    uv = me.uv_layers.active.data
    top = max((m @ v.co).z for v in me.vertices)
    found = []
    for f in me.polygons:
        c = m @ f.center; n = (m.to_3x3() @ f.normal).normalized()
        if abs(n.y) > .8 and .36*top < c.z < .56*top and -.9 < c.x < .7:
            u = sum((uv[i].uv for i in f.loop_indices), Vector((0, 0)))/len(f.loop_indices)
            found.append(pixels[int(u.y % 1*h) % h, int(u.x % 1*w) % w, :3])
    return np.median(np.array(found), 0)


def repaint(car, window, roof, lamps, lamp_boxes, repainted=True):
    mat = car.data.materials[0]
    t = mat.node_tree; N, L = t.nodes, t.links
    shader = next(n for n in N if n.type == 'BSDF_PRINCIPLED')
    base = shader.inputs['Base Color'].links[0].from_node
    while base.type != 'TEX_IMAGE': base = next(i.links[0].from_node for i in base.inputs if i.links)
    im = base.image; w, h = im.size
    px = np.array(im.pixels[:], np.float32).reshape(h, w, 4)
    ref = paint_colour(car, px)
    rgb = px[..., :3]
    light = rgb.mean(-1); ref_light = ref.mean()
    chroma = rgb - light[..., None]; ref_chroma = ref - ref_light
    strength = np.linalg.norm(ref_chroma)
    if strength > .035:     # a coloured car: paint is whatever shares its hue
        along = chroma @ (ref_chroma/strength)
        across = np.linalg.norm(chroma - along[..., None]*(ref_chroma/strength), axis=-1)
        paint = np.clip((along/np.maximum(light, .02)/(strength/ref_light) - .38)/.22, 0, 1)*np.clip(1.6 - across/np.maximum(along, .004)*2, 0, 1)
    else:                   # white or silver: paint is light and neutral
        paint = np.clip((light - ref_light*.62)/(ref_light*.14), 0, 1)*np.clip(2.0 - np.linalg.norm(chroma, axis=-1)/.05, 0, 1)
    ratio = np.clip(light/ref_light, .35, 1.25)**.8
    dark = np.clip((.60 - light)/.08, 0, 1)*(1 - paint)     # window glass, once limited to above the doors
    print('PAINT', ref, 'share', paint.mean())
    out = px.copy()
    if repainted:
        srgb = np.array(SILVER)**(1/2.2)
        # Lamps and trim lose the tint of the old paint. Red and amber lamps keep their colour.
        warm = np.clip((rgb[..., 0] - np.maximum(rgb[..., 1], rgb[..., 2]) - .10)/.08, 0, 1)
        if strength > .035 and ref_chroma[0] > 0: warm = warm*np.clip((rgb[..., 0] - .45)/.1, 0, 1)
        rgb = light[..., None] + chroma*(.12 + .88*warm[..., None])
        out[..., :3] = rgb*(1 - paint[..., None]) + np.clip(srgb*ratio[..., None], 0, 1)*paint[..., None]
    new = bpy.data.images.new('base', w, h); new.pixels.foreach_set(out.astype(np.float32).ravel()); new.pack(); base.image = new
    mask = bpy.data.images.new('mask', w, h, is_data=True)
    mask.pixels.foreach_set(np.stack([paint, dark, light, np.ones_like(light)], -1).astype(np.float32).ravel()); mask.pack()
    tex = N.new('ShaderNodeTexImage'); tex.image = mask
    if base.inputs['Vector'].links: L.new(base.inputs['Vector'].links[0].from_socket, tex.inputs['Vector'])
    split = N.new('ShaderNodeSeparateColor'); L.new(tex.outputs[0], split.inputs[0])
    where = N.new('ShaderNodeNewGeometry'); xyz = N.new('ShaderNodeSeparateXYZ'); L.new(where.outputs['Position'], xyz.inputs[0])

    def op(kind, a, b=None, c=None):
        n = N.new('ShaderNodeMath'); n.operation = kind
        for i, v in enumerate((a, b, c)):
            if v is None: continue
            if isinstance(v, (int, float)): n.inputs[i].default_value = v
            else: L.new(v, n.inputs[i])
        return n.outputs[0]

    def mix(name, factor, value):
        """Blends a shader input from its present value to [value]."""
        s = shader.inputs[name]
        n = N.new('ShaderNodeMix'); n.data_type = 'FLOAT'
        L.new(factor, n.inputs[0])
        if s.links: L.new(s.links[0].from_socket, n.inputs[2])
        else: n.inputs[2].default_value = s.default_value
        n.inputs[3].default_value = value
        L.new(n.outputs[0], s)

    up = xyz.outputs["Z"]
    glass = op('MULTIPLY', split.outputs[1], op('MULTIPLY', op('GREATER_THAN', up, window), op('LESS_THAN', up, roof)))
    # The models have smudges on the roof, which are painted over.
    smudge = op('MULTIPLY', split.outputs[1], op('GREATER_THAN', up, roof))
    coated = op('MAXIMUM', split.outputs[0], smudge)
    mix('Metallic', coated, .55); mix('Roughness', coated, .30); mix('Coat Weight', coated, 1.0)
    shader.inputs['Coat Roughness'].default_value = .10
    mix('Metallic', glass, 0); mix('Roughness', glass, .08); mix('Specular IOR Level', glass, .22)
    dim = N.new('ShaderNodeMix'); dim.data_type = 'RGBA'
    L.new(glass, dim.inputs[0]); L.new(base.outputs[0], dim.inputs[6]); dim.inputs[7].default_value = (.006, .010, .013, 1); 
    clean = N.new('ShaderNodeMix'); clean.data_type = 'RGBA'
    L.new(smudge, clean.inputs[0]); L.new(dim.outputs[2], clean.inputs[6]); clean.inputs[7].default_value = (*SILVER, 1); L.new(clean.outputs[2], shader.inputs['Base Color'])
    for n in N:
        if n.type == 'NORMAL_MAP': n.inputs['Strength'].default_value = .45
    if lamps and lamp_boxes:
        total = None; ay = op('ABSOLUTE', xyz.outputs['Y'])
        for x0, x1, y0, y1, z0, z1 in lamp_boxes:
            inside = 1.0
            for v, lo, hi in ((xyz.outputs['X'], x0, x1), (ay, y0, y1), (xyz.outputs['Z'], z0, z1)):
                inside = op('MULTIPLY', inside, op('MULTIPLY', op('GREATER_THAN', v, lo), op('LESS_THAN', v, hi)))
            total = inside if total is None else op('MAXIMUM', total, inside)
        bright = op('MULTIPLY', op('SUBTRACT', 1.15, split.outputs[0]), op('MULTIPLY', op('POWER', split.outputs[2], 2.2), 4.5*lamps))
        shader.inputs['Emission Color'].default_value = (1, .90, .70, 1)
        for l in list(shader.inputs['Emission Color'].links): L.remove(l)
        L.new(op('MAXIMUM', 0.0, op('MULTIPLY', total, bright)), shader.inputs['Emission Strength'])


def softbox(loc, size, power, target=(0, 0, .6), color=(1, 1, 1)):
    l = bpy.data.lights.new('l', 'AREA'); l.shape = 'RECTANGLE'; l.size, l.size_y = size; l.energy = power; l.color = color
    o = bpy.data.objects.new('l', l); o.location = loc
    o.rotation_euler = (Vector(target) - Vector(loc)).to_track_quat('-Z', 'Y').to_euler()
    bpy.context.collection.objects.link(o)


def places(sc, camera, car, length, height, lamp):
    """Prints where each problem area and wheel lands in the picture, as fractions of its width and height."""
    from bpy_extras.object_utils import world_to_camera_view
    deps = bpy.context.view_layer.depsgraph
    v = np.array([(car.matrix_world @ p.co)[:] for p in car.data.vertices])
    ground = v[v[:, 2] < .04]
    front, rear = ground[ground[:, 0] > 0][:, 0].mean(), ground[ground[:, 0] < 0][:, 0].mean()
    half = np.percentile(np.abs(v[v[:, 2] < .5*height][:, 1]), 99.5); end = length/2

    def above(x, y): return sc.ray_cast(deps, Vector((x, y, 9)), Vector((0, 0, -1)))[1]
    def beside(x, z): return sc.ray_cast(deps, Vector((x, 9, z)), Vector((0, -1, 0)))[1]
    at = dict(COOLING=above(.90*end, 0), ENGINE=above(.70*end, .24), FUEL_AIR=above(.66*end, -.30), ELECTRICAL=above(.56*end, -.52),
              GEARBOX=above(.26*end, 0), BRAKES=beside(front, .34), BODY=above(-.10*end, .1), EXHAUST=beside(-.94*end, .52*height),
              FRONT_LEFT=Vector((front, half, .3)), FRONT_RIGHT=Vector((front, -half, .3)), REAR_LEFT=Vector((rear, half, .3)), REAR_RIGHT=Vector((rear, -half, .3)))
    for name, side in (('LAMP_LEFT', 1), ('LAMP_RIGHT', -1)):
        at[name] = sc.ray_cast(deps, Vector((9, side*(lamp[2] + .16), (lamp[4] + lamp[5])/2)), Vector((-1, 0, 0)))[1]
    for name, p in at.items():
        q = world_to_camera_view(sc, camera, p); print(f'SPOT {name} {q.x:.3f} {1 - q.y:.3f}')


def main(path, view, lamps, width, samples, out, repainted=1.):
    name = os.path.basename(path)[:-4]
    cfg = CARS.get(name, dict(length=4.4, window=.95, roof=9, lamps=[]))
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    car = load(path, cfg['length'])
    repaint(car, cfg['window'], cfg['roof'], lamps, cfg['lamps'], repainted)
    cam = bpy.data.cameras.new('c'); co = bpy.data.objects.new('c', cam); sc.collection.objects.link(co); sc.camera = co
    height = max((car.matrix_world @ v.co).z for v in car.data.vertices)
    if view == 'hero':
        target, eye, cam.lens, shape = Vector((.03, .02, .74)), Vector((9.0, 6.0, 2.5)), 88, (1.0, .62)
    elif view == 'top':
        target, eye, cam.lens, shape = Vector((0, 0, .5)), Vector((0, 0, 16)), 100, (.52, 1.0)
    else:
        target, eye, cam.lens, shape = Vector((0, 0, .8)), Vector((0, 14, 1.2)), 92, (1.0, .45)
    if view != 'side':
        k = cfg['length']/4.4; target, eye = target*k, eye*k
    co.location = eye
    co.rotation_euler = (0, 0, -math.pi/2) if view == 'top' else (target - eye).to_track_quat('-Z', 'Y').to_euler()
    sc.render.resolution_x, sc.render.resolution_y = (width, round(width*shape[1]/shape[0]))
    w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True
    w.node_tree.nodes['Background'].inputs[0].default_value = (.10, .13, .15, 1); w.node_tree.nodes['Background'].inputs[1].default_value = .5
    softbox((-1.2, 0, 5.5), (4.0, 1.6), 380)
    softbox((1, 6.5, 2.6), (7, 1.1), 360)
    softbox((7.5, -2.5, 1.7), (2.4, 1.6), 260, color=(1, .97, .93))
    if view != 'top': softbox((-6, -4, 3.2), (4, 1.4), 330, color=(.80, .92, 1))
    bpy.ops.mesh.primitive_plane_add(size=30); floor = bpy.context.object; floor.is_shadow_catcher = True
    f = bpy.data.materials.new('floor'); f.use_nodes = True; f.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value = (.02, .03, .035, 1); floor.data.materials.append(f)
    r = sc.render; r.engine = 'CYCLES'; r.film_transparent = True; r.filepath = out; r.image_settings.color_mode = 'RGBA'
    sc.cycles.samples = samples; sc.cycles.use_denoising = True; sc.cycles.max_bounces = 6
    if os.environ.get('THREADS'): r.threads_mode = 'FIXED'; r.threads = int(os.environ['THREADS'])
    sc.view_settings.view_transform = 'AgX'; sc.view_settings.look = 'AgX - Medium High Contrast'
    bpy.context.view_layer.update()
    print('HEIGHT', round(height, 2))
    places(sc, co, car, cfg['length'], height, (cfg['lamps'] or [(0, 0, .4, 0, .6, .8)])[0])
    # Where a point of the picture lies on the car, for setting up lamps and problem spots.
    for pick in os.environ.get('PICK', '').split():
        u, v = map(float, pick.split(','))
        fr = [co.matrix_world @ c for c in cam.view_frame(scene=sc)]
        at = fr[3] + (fr[0] - fr[3])*u + (fr[2] - fr[3])*v
        hit = sc.ray_cast(bpy.context.view_layer.depsgraph, eye, (at - eye).normalized())
        print('PICK', pick, [round(c, 2) for c in hit[1]] if hit[0] else None)
    if samples: bpy.ops.render.render(write_still=True)


if __name__ == '__main__':
    a = sys.argv[1:]
    main(a[0], a[1], float(a[2]), int(a[3]), int(a[4]), a[5], *(float(x) for x in a[6:]))
