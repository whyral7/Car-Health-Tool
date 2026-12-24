"""Builds an unbranded four-door sedan from formulas and renders it with Blender.

    pip install bpy numpy
    python sedan.py <view: hero|top|side> <lamps: 0|1> <width px> <samples> <out.png>

It also prints where each area and wheel lands in the picture, as fractions of its width and height.

Metres. x points forward, y to the car's left, z up.
"""
import math
import sys

import bpy
import numpy as np

FRONT, REAR, HALF = 2.23, -2.23, 0.885
AXLES, WHEEL_R, TRACK = (1.37, -1.30), 0.325, 0.775
curve = lambda x, *pts: np.interp(x, *zip(*sorted(pts)))


def smooth_curve(x, *pts):
    """A curve through the points, without corners."""
    xs, ys = map(np.array, zip(*sorted(pts)))
    m = np.gradient(ys, xs)
    x = np.clip(x, xs[0], xs[-1])
    i = np.clip(np.searchsorted(xs, x) - 1, 0, len(xs) - 2)
    h = xs[i + 1] - xs[i]
    t = (x - xs[i]) / h
    return ((2*t**3 - 3*t**2 + 1)*ys[i] + (t**3 - 2*t**2 + t)*h*m[i] + (-2*t**3 + 3*t**2)*ys[i+1] + (t**3 - t**2)*h*m[i+1])


def smin(a, b, k):
    h = np.clip(0.5 + 0.5*(b - a)/k, 0, 1)
    return b*(1 - h) + a*h - k*h*(1 - h)


smax = lambda a, b, k: -smin(-a, -b, k)
step = lambda x, a, b: (lambda t: t*t*(3 - 2*t))(np.clip((x - a)/(b - a), 0, 1))  # a may be above b
bump = lambda x, c, w: np.exp(-((x - c)/w)**2)


def half_width(x):
    """Plan outline: nearly straight sides with rounded corners."""
    f = np.clip((x - 1.50)/(FRONT - 1.50), 0, 1)
    r = np.clip((-1.45 - x)/(-1.45 - REAR), 0, 1)
    side = HALF - 0.012*(x/1.6)**2
    return side*np.clip(1 - f**2.7, 0, 1)**(1/3.7)*np.clip(1 - r**2.9, 0, 1)**(1/4.2)


shoulder = lambda x: smooth_curve(x, (2.23, .775), (2.05, .805), (1.7, .850), (1.0, .900), (0, .925), (-1.0, .955), (-1.7, .985), (-2.05, .985), (-2.23, .965))
ROUND = 0.055


def greenhouse(x, y, edge):
    """The four faces of the cabin as heights. The lowest one is the surface."""
    a = np.abs(y)
    wind = 0.955 + (1.13 - 0.20*(a/.75)**2.2 - x)*0.545
    wind = wind - 0.05*np.clip((1.13 - x)/.9, 0, 1)**2
    roof = smooth_curve(x, (.7, 1.375), (.25, 1.432), (-.25, 1.462), (-.8, 1.436), (-1.3, 1.36), (-1.8, 1.25)) - 0.055*(a/.6)**2.4
    rear = 0.985 + (x + 1.83 - 0.16*(a/.7)**2.2)*0.56
    base = smooth_curve(x, (1.3, .74), (.8, .80), (.2, .825), (-.5, .82), (-1.1, .785), (-1.7, .70), (-2.0, .64))
    base = np.minimum(base, edge - .004)
    side = shoulder(x) + (base - a)*1.72 + 0.05*np.clip((base - a)/.25, 0, 1)*(1 - np.clip((base - a)/.25, 0, 1))
    return wind, roof, rear, side


def outline(k):
    """Evenly spaced points around the car and the outward direction at each."""
    fine = np.linspace(0, 2*math.pi, 60000)
    fx = FRONT*np.sign(np.cos(fine))*np.abs(np.cos(fine))**.5*.9999999
    fy = half_width(fx)*np.where(np.sin(fine) >= 0, 1, -1)
    fy[0] = fy[-1] = 0
    d = np.concatenate([[0], np.cumsum(np.hypot(np.diff(fx), np.diff(fy)))])
    even = np.linspace(0, d[-1], k)
    ring = np.stack([np.interp(even, d, fx), np.interp(even, d, fy)], -1)
    loop = lambda p, n: np.roll(p, n, 0)
    pts = ring[:-1]
    tang = loop(pts, -1) - loop(pts, 1)
    normal = np.stack([tang[:, 1], -tang[:, 0]], -1)
    normal /= np.linalg.norm(normal, axis=1, keepdims=True)
    for _ in range(30): normal = (loop(normal, 1) + 2*normal + loop(normal, -1))/4
    normal /= np.linalg.norm(normal, axis=1, keepdims=True)
    return ring, np.concatenate([normal, normal[:1]])


def deck(x, y, edge):
    """Bonnet, cabin and boot as one height field inside the shoulder line."""
    n = np.clip(np.abs(y)/np.maximum(edge, 1e-4), 0, 1)
    top = smooth_curve(x, (2.23, .775), (2.12, .83), (1.8, .905), (1.4, .957), (.95, .990), (0, 1.0), (-1.4, 1.03), (-1.75, 1.062), (-2.1, 1.062), (-2.23, .98))
    low = shoulder(x)
    ends = step(x, x.max(), x.max() - .16)*step(x, x.min(), x.min() + .12)
    base = low + (top - low)*(1 - n**2.7)*ends
    base = base + 0.014*step(-np.abs(y), -.60, -.50)*step(x, 1.0, 1.3)*step(-x, -2.12, -1.9)
    wind, roof, rear, side = greenhouse(x, y, edge)
    cabin = smin(smin(wind, rear, .05), smin(roof, side, .055), .05)
    return smax(base, cabin, .018)


def grid_mesh(name, P, mats, index, closed=False):
    n, m = P.shape[:2]
    me = bpy.data.meshes.new(name)
    ids = np.arange(n*m).reshape(n, m)
    q = np.stack([ids[:-1, :-1], ids[1:, :-1], ids[1:, 1:], ids[:-1, 1:]], -1).reshape(-1, 4)
    keep = index.reshape(-1) >= 0
    q, idx = q[keep], index.reshape(-1)[keep]
    me.vertices.add(n*m); me.vertices.foreach_set('co', P.astype(np.float32).ravel())
    me.loops.add(len(q)*4); me.loops.foreach_set('vertex_index', q.astype(np.int32).ravel())
    me.polygons.add(len(q)); me.polygons.foreach_set('loop_start', np.arange(len(q), dtype=np.int32)*4)
    for mat in mats: me.materials.append(mat)
    me.polygons.foreach_set('material_index', idx.astype(np.int32))
    me.update(calc_edges=True); me.validate()
    me.polygons.foreach_set('use_smooth', np.ones(len(me.polygons), bool))
    ob = bpy.data.objects.new(name, me); bpy.context.collection.objects.link(ob)
    return ob


def material(name, color, metal=0., rough=.4, coat=0., emit=None, power=0., **kw):
    mat = bpy.data.materials.new(name); mat.use_nodes = True
    b = mat.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value = (*color, 1)
    b.inputs['Metallic'].default_value = metal; b.inputs['Roughness'].default_value = rough
    b.inputs['Coat Weight'].default_value = coat; b.inputs['Coat Roughness'].default_value = .03
    if emit: b.inputs['Emission Color'].default_value = (*emit, 1); b.inputs['Emission Strength'].default_value = power
    for k, v in kw.items(): b.inputs[k].default_value = v
    return mat


def build(lamps):
    M = dict(
        paint=material('paint', (.62, .67, .70), .70, .27, 1.0),
        glass=material('glass', (.006, .010, .013), 0, .10, .6),
        gap=material('gap', (.004, .004, .005), 0, .8),
        trim=material('trim', (.012, .013, .014), 0, .32),
        chrome=material('chrome', (.75, .77, .79), 1, .12),
        lens=material('lens', (.05, .06, .07), .3, .06, 1.0),
        lamp=material('lamp', (.8, .8, .8), .6, .12, 1.0, (1, .88, .66), 5*lamps),
        tail=material('tail', (.32, .008, .008), 0, .10, 1.0, (1, .03, .02), 1.5*lamps),
        rubber=material('rubber', (.012, .012, .013), 0, .75),
        alloy=material('alloy', (.58, .60, .62), 1, .24),
        plate=material('plate', (.75, .75, .73), 0, .4),
    )
    order = list(M); mats = [M[k] for k in order]; mid = order.index

    # Deck: stations along x, columns across y.
    ring, normal = outline(2600)
    seam = ring - normal*(ROUND + .03)
    left = seam[seam[:, 1] >= 0]; left = left[np.argsort(left[:, 0])]
    t = np.linspace(0, math.pi, 1500)
    hi, lo = left[-1, 0], left[0, 0]
    x = (hi + lo)/2 + (hi - lo)/2*np.cos(t)
    edge = np.interp(x, left[:, 0], left[:, 1])
    v = np.linspace(-1, 1, 1001)
    X = np.repeat(x[:, None], len(v), 1); Y = edge[:, None]*v[None]
    Eg = np.repeat(edge[:, None], len(v), 1)
    Z = deck(X, Y, Eg)
    a = np.abs(Y)
    idx = np.zeros(X.shape, int) + mid('paint')
    wind, roof, rear, side = greenhouse(X, Y, Eg)
    onto = np.minimum.reduce([wind, roof, rear, side]) - (shoulder(X))
    dw = np.minimum.reduce([roof, rear, side]) - wind
    dr = np.minimum.reduce([roof, wind, side]) - rear
    ds = np.minimum.reduce([roof, wind, rear]) - side
    frontscreen = (dw > .035) & (wind > 1.005) & (X > .1)
    idx[(dw > .012) & (wind > .985) & (X > .1)] = mid('trim')
    idx[frontscreen] = mid('glass')
    idx[(dr > .012) & (rear > 1.075) & (X < -.6)] = mid('trim')
    idx[(dr > .035) & (rear > 1.095) & (X < -.6)] = mid('glass')
    sill = side - shoulder(X)
    window = (ds > .045) & (sill > .035) & (X < .93) & (X > -1.50)
    idx[(ds > .028) & (sill > .012) & (X < .97) & (X > -1.54)] = mid('trim')
    idx[(sill > .004) & (sill < .020) & (X < 1.0) & (X > -1.56) & (a > .5)] = mid('chrome')
    idx[window & (np.abs(X + .06) > .035) & (np.abs(X + 1.16) > .012)] = mid('glass')
    # Shut lines: bonnet, boot lid and fuel flap side.
    def line(d, w=.0035): return np.abs(d) < w
    hood_side = .735 - .06*step(X, 1.2, 2.0)
    bonnet = (line(a - hood_side) & (X > 1.03) & (X < 2.03)) | (line(X - (2.045 - .16*(a/.7)**2.4)) & (a < .70))
    boot = (line(a - .665) & (X < -1.80) & (X > -2.13)) 
    idx[(bonnet | boot) & (idx == mid('paint'))] = mid('gap')
    grooves = bump(a - hood_side, 0, .006)*(X > 1.03)*(X < 2.03) + bump(X - (2.045 - .16*(a/.7)**2.4), 0, .006)*(a < .70)
    Z = Z - .006*grooves
    # Wipers' dark cowl.
    idx[(X < 1.16 - .20*(a/.75)**2.2) & (X > 1.085 - .20*(a/.75)**2.2) & (a < .70)] = mid('trim')
    P = np.stack([X, Y, Z], -1)
    grid_mesh('deck', P[::-1], mats, idx[:-1, :-1][::-1])

    # Wall: the outline swept from the sill to the shoulder.
    k = len(ring)
    h = np.concatenate([np.linspace(0, .86, 330), .86 + .14*np.sin(np.linspace(0, math.pi/2, 70))[1:]])
    H = np.repeat(h[None], k, 0)
    RX = np.repeat(ring[:, :1], len(h), 1); RY = np.repeat(ring[:, 1:], len(h), 1)
    top = shoulder(RX - normal[:, :1]*(ROUND + .03))
    low = .185 + .03*step(np.abs(RX), 1.7, 2.2)
    Z = low + (top - low)*H
    front = np.clip(normal[:, :1], 0, 1)**2; back = np.clip(-normal[:, :1], 0, 1)**2; flank = 1 - front - back
    # How far each height sits inside the outline.
    crease = .735 + .045*(-RX/2)
    flank_in = smooth_curve(Z, (.18, .075), (.27, .030), (.38, .012), (.52, 0), (.66, .006), (.80, .028), (.95, .045))
    flank_in = flank_in + .016*bump(Z, crease - .10, .075)*step(1.30 - np.abs(RX), 0, .5) - .008*bump(Z, crease, .022)
    flank_in = flank_in + .014*bump(Z, .34, .05)*step(1.0 - np.abs(RX), 0, .3)
    front_in = smooth_curve(Z, (.18, .10), (.26, .03), (.36, .008), (.46, 0), (.58, .006), (.70, .022), (.80, .050))
    back_in = smooth_curve(Z, (.18, .10), (.28, .02), (.45, 0), (.58, .008), (.64, .045), (.80, .055), (.93, .035), (.98, .03))
    inside = flank_in*flank + front_in*front + back_in*back
    # Round the top over towards the deck.
    q = np.clip((Z - (top - ROUND))/ROUND, 0, 1)
    round_in = 1 - np.sqrt(np.clip(1 - q**2, 0, 1))
    target = ROUND + .03
    inside = inside*(1 - round_in) + target*round_in
    # Wheel arches stand proud of the body.
    ay = np.abs(RY)
    for ax in AXLES:
        r = np.hypot(RX - ax, Z - WHEEL_R)
        inside = inside - .020*np.exp(-np.clip(r - .37, 0, 9)**2/.0035)*flank*(1 - round_in)
    # Door, bumper and boot shut lines on the wall.
    lines = [(RX - (.985 + .10*np.clip(.55 - Z, 0, 1)), (Z > .29)), (RX - (-.06), (Z > .29)),
             (RX - (-1.075 + .55*np.clip(Z - .62, 0, 1)**1.0 - .0*Z), (Z > .60)),
             ]
    side_mask = (flank > .8)
    gap = np.zeros(RX.shape, bool); groove = np.zeros(RX.shape)
    for dist, where in lines:
        gap |= (np.abs(dist) < .0042) & where & side_mask
        groove += bump(dist, 0, .007)*where*side_mask
    # The rear door follows the wheel arch.
    r = np.hypot(RX - AXLES[1], Z - WHEEL_R)
    door_arch = (Z > .29) & (Z <= .60) & (RX > AXLES[1]) & side_mask
    gap |= (np.abs(r - .43) < .0042) & door_arch; groove += bump(r, .43, .007)*door_arch
    bottom = side_mask & (RX < 1.0) & (RX > -.9)
    gap |= (np.abs(Z - .29) < .0035) & bottom; groove += bump(Z, .29, .006)*bottom
    inside = inside + .006*np.clip(groove, 0, 1)
    WX = RX - normal[:, :1]*inside; WY = RY - normal[:, 1:]*inside
    idx = np.zeros(RX.shape, int) + mid('paint')
    idx[gap] = mid('gap')
    # Black sill and lower bumpers.
    idx[(Z < .235)] = mid('trim')
    ay = np.abs(WY)
    nose = front > .25
    # Grille: a wide, low opening with slats, framed in chrome.
    def grille(grow):
        zz = Z - .632
        half = .44 + .55*zz
        return nose & (WX > 1.8) & (ay < half + grow) & (np.abs(zz) < .078 + grow)
    idx[grille(.010)] = mid('chrome')
    idx[grille(0)] = mid('gap')
    idx[grille(0) & (np.abs((Z*1000) % 26 - 13) < 4)] = mid('trim')
    # Lower intake and side vents.
    intake = nose & (WX > 1.7) & (ay < .56 - .5*(Z - .25)) & (Z > .27) & (Z < .40)
    idx[intake] = mid('gap'); idx[intake & (np.abs((Z*1000) % 30 - 15) < 5)] = mid('trim')
    vent = (WX > 1.7) & (np.hypot(np.clip(np.abs(ay - .735) - .055, 0, 1), Z - .365) < .024)
    idx[vent] = mid('trim')
    idx[(WX > 1.7) & (np.hypot(np.clip(np.abs(ay - .735) - .045, 0, 1), Z - .365) < .010)] = mid('chrome')
    # Headlamps: narrow by the grille, sweeping back along the wing.
    along = np.where(WX > 1.0, np.clip((ay - .50)/.34, 0, 1)*.55 + np.clip((2.08 - WX)/.42, 0, 1)*.45, 0)
    up = top - .026 - .034*(1 - along)
    down = .672 + .070*along**1.5
    head = (WX > 1.62) & (ay > .478 + .25*(Z - .67)) & (along < .97) & (Z < up) & (Z > down)
    idx[head] = mid('lens')
    drl = head & (Z < down + .009)
    idx[drl] = mid('lamp')
    mid_z = (up + down)/2 + .004
    for c in (.27, .50):
        rad = np.hypot((along - c)*.62, Z - mid_z)
        idx[head & (rad < .034)] = mid('chrome'); idx[head & (rad < .027)] = mid('lamp')
    # Tail lamps.
    ta = np.where(WX < -1.5, np.clip((ay - .42)/.38, 0, 1)*.6 + np.clip((WX + 2.12)/.32, 0, 1)*.4, -1)
    tail = (ta > 0) & (ta < .93) & (WX < -1.80) & (ay > .43) & (Z > .775 + .05*ta) & (Z < top - .028)
    idx[tail] = mid('tail')
    plate_r = (back > .5) & (ay < .26) & (Z > .66) & (Z < .77); idx[plate_r] = mid('plate')
    # Open the wheel arches.
    cell = idx[:-1, :-1].copy()
    cx, cz = WX[:-1, :-1], Z[:-1, :-1]
    for ax in AXLES: cell[(np.hypot(cx - ax, cz - WHEEL_R) < .362) & (np.abs(WY[:-1, :-1]) > .5)] = -1
    P = np.stack([WX, WY, Z], -1)
    grid_mesh('wall', P, mats, cell)

    # Floor and wheel wells.
    def box(name, loc, size, mat, bevel=0.):
        bpy.ops.mesh.primitive_cube_add(size=1, location=loc); o = bpy.context.object; o.name = name; o.scale = size
        bpy.ops.object.transform_apply(location=False, rotation=False, scale=True); o.data.materials.append(mat)
        if bevel:
            mod = o.modifiers.new('b', 'BEVEL'); mod.width = bevel; mod.segments = 5
            for p in o.data.polygons: p.use_smooth = True
        return o
    box('floor', (0, 0, .24), (3.9, 1.12, .10), M['gap'])
    for ax in AXLES:
        for sd in (1, -1):
            bpy.ops.mesh.primitive_cylinder_add(vertices=96, radius=.366, depth=.34, end_fill_type='NOTHING', location=(ax, sd*.70, WHEEL_R), rotation=(math.pi/2, 0, 0))
            well = bpy.context.object; well.data.materials.append(M['gap'])
            clip_below(well)
            bpy.ops.mesh.primitive_circle_add(vertices=96, radius=.366, fill_type='NGON', location=(ax, sd*.53, WHEEL_R), rotation=(math.pi/2, 0, 0))
            bpy.context.object.data.materials.append(M['gap']); clip_below(bpy.context.object)
            wheel(ax, sd, M)
    for sd in (1, -1):
        # Door mirrors.
        bpy.ops.mesh.primitive_uv_sphere_add(segments=64, ring_count=32, radius=1, location=(.77, sd*.965, 1.000)); o = bpy.context.object
        for vert in o.data.vertices:
            c = vert.co
            for i in range(3): c[i] = math.copysign(abs(c[i])**.72, c[i])
            if c.x < 0: c.x *= .35
        o.scale = (.085, .100, .062); o.rotation_euler = (0, sd*0, sd*-.22)
        o.data.materials.append(M['paint']); bpy.ops.object.shade_smooth()
        box('stalk', (.80, sd*.875, .955), (.07, .12, .045), M['trim'], .012)
        for hx in (.12, -.86):
            z = .775 + .02*(-hx)
            box('handle', (hx, sd*.878, z), (.19, .030, .026), M['paint'], .012)
    box('aerial', (-1.02, 0, 1.415), (.16, .034, .05), M['paint'], .017)
    return M


def clip_below(o, floor=.20):
    """Lifts everything under the sill, so a wheel well does not reach the ground."""
    bpy.context.view_layer.update(); inv = o.matrix_world.inverted()
    for vert in o.data.vertices:
        at = o.matrix_world @ vert.co
        if at.z < floor: at.z = floor; vert.co = inv @ at


def lathe(profile, seg, mat, loc, sd):
    a = np.linspace(0, 2*math.pi, seg)
    r, w = map(np.array, zip(*profile))
    P = np.stack([np.cos(a)[:, None]*r, sd*np.repeat(w[None], seg, 0), np.sin(a)[:, None]*r], -1) + np.array(loc)
    return grid_mesh('lathe', P, [mat], np.zeros((seg - 1, len(r) - 1), int))


def wheel(ax, sd, M):
    loc = (ax, sd*TRACK, WHEEL_R)
    lathe([(.215, -.095), (.29, -.105), (.318, -.09), (.325, -.06), (.325, .055), (.318, .082), (.300, .096), (.262, .100), (.232, .092), (.222, .078)], 160, M['rubber'], loc, sd)
    lathe([(.226, .080), (.226, .088), (.219, .090), (.210, .080), (.203, .02), (.200, -.09)], 160, M['alloy'], loc, sd)
    lathe([(.0, -.03), (.16, -.03), (.16, -.045)], 96, M['chrome'], loc, sd)   # brake disc
    lathe([(.0, .080), (.030, .078), (.050, .066), (.056, .02)], 64, M['alloy'], loc, sd)
    for i in range(5):
        for off in (-.17, .17):
            a = math.pi/2 + i*2*math.pi/5
            p0 = np.array([math.cos(a + off*.9)*.045, math.sin(a + off*.9)*.045]); p1 = np.array([math.cos(a + off)*.212, math.sin(a + off)*.212])
            mid_p = (p0 + p1)/2; ln = np.linalg.norm(p1 - p0)
            bpy.ops.mesh.primitive_cube_add(size=1, location=(ax + mid_p[0], sd*(TRACK + .058), WHEEL_R + mid_p[1]))
            o = bpy.context.object; o.scale = (ln, .030, .026)
            o.rotation_euler = (0, -math.atan2(*(p1 - p0)[::-1]), 0)
            bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
            o.data.materials.append(M['alloy']); m = o.modifiers.new('b', 'BEVEL'); m.width = .007; m.segments = 3
            for p in o.data.polygons: p.use_smooth = True


def softbox(loc, size, power, target=(0, 0, .6), color=(1, 1, 1)):
    from mathutils import Vector
    l = bpy.data.lights.new('l', 'AREA'); l.shape = 'RECTANGLE'; l.size, l.size_y = size; l.energy = power; l.color = color
    o = bpy.data.objects.new('l', l); o.location = loc
    o.rotation_euler = (Vector(target) - Vector(loc)).to_track_quat('-Z', 'Y').to_euler()
    bpy.context.collection.objects.link(o)


SPOTS = dict(LAMP_LEFT=(2.03, .62, .71), LAMP_RIGHT=(2.03, -.62, .71), COOLING=(1.95, 0, .80), ENGINE=(1.55, .22, .93), FUEL_AIR=(1.45, -.30, .93), ELECTRICAL=(1.20, -.50, .95), GEARBOX=(.62, 0, 1.22),
             BRAKES=(1.37, .88, .62), BODY=(-.35, .1, 1.47), EXHAUST=(-1.80, .85, .45),
             FRONT_LEFT=(1.37, .88, .33), FRONT_RIGHT=(1.37, -.88, .33), REAR_LEFT=(-1.3, .88, .33), REAR_RIGHT=(-1.3, -.88, .33))


def main(view, lamps, width, samples, out):
    from bpy_extras.object_utils import world_to_camera_view
    from mathutils import Vector
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    build(lamps)
    cam = bpy.data.cameras.new('c'); co = bpy.data.objects.new('c', cam); bpy.context.collection.objects.link(co); sc.camera = co
    if view == 'hero':
        target, eye, cam.lens, shape = Vector((.03, .02, .62)), Vector((9.0, 6.0, 2.7)), 92, (1.0, .60)
    elif view == 'top':
        target, eye, cam.lens, shape = Vector((0, 0, .5)), Vector((.0, 0, 14)), 92, (.52, 1.0)
    else:
        target, eye, cam.lens, shape = Vector((0, 0, .7)), Vector((0, 14, 1.2)), 92, (1.0, .45)
    co.location = eye
    co.rotation_euler = (0, 0, -math.pi/2) if view == 'top' else (target - eye).to_track_quat('-Z', 'Y').to_euler()
    sc.render.resolution_x, sc.render.resolution_y = (width, round(width*shape[1]/shape[0]))
    w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True
    w.node_tree.nodes['Background'].inputs[0].default_value = (.10, .13, .15, 1); w.node_tree.nodes['Background'].inputs[1].default_value = .35
    softbox((0.3, 0, 5.5), (5.5, 1.5), 360)
    softbox((1, 6.5, 2.6), (7, 1.1), 330)
    softbox((7.5, -1.5, 2.6), (2.2, 2.6), 240, color=(1, .96, .90))
    if view != 'top': softbox((-6, -4, 3.2), (4, 1.4), 330, color=(.80, .92, 1))
    bpy.ops.mesh.primitive_plane_add(size=30); floor = bpy.context.object
    floor.is_shadow_catcher = True; floor.data.materials.append(material('floor', (.02, .03, .035), 0, .6))
    r = sc.render; r.engine = 'CYCLES'; r.film_transparent = True; r.filepath = out
    r.image_settings.file_format = 'PNG'; r.image_settings.color_mode = 'RGBA'; r.image_settings.color_depth = '8'
    c = sc.cycles; c.samples = samples; c.use_denoising = True; c.max_bounces = 6; c.use_adaptive_sampling = True
    sc.view_settings.view_transform = 'AgX'; sc.view_settings.look = 'AgX - Medium High Contrast'
    bpy.context.view_layer.update()
    for name, at in SPOTS.items():
        p = world_to_camera_view(sc, co, Vector(at)); print(f'SPOT {name} {p.x:.3f} {1 - p.y:.3f}')
    bpy.ops.render.render(write_still=True)


if __name__ == '__main__':
    main(sys.argv[1], float(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), sys.argv[5])
