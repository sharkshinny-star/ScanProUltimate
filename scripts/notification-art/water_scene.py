import bpy, math, random, sys, bmesh
from mathutils import Vector
args = sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []
kind, shape, out = args[0], args[1], args[2]   # kind: morning|midday|later|last ; shape: banner|icon
random.seed(7)
bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene
sc.render.engine = 'CYCLES'; sc.cycles.device = 'CPU'
sc.cycles.samples = int(args[3]) if len(args) > 3 else 96
sc.cycles.use_denoising = True
sc.cycles.max_bounces = 24; sc.cycles.transmission_bounces = 24; sc.cycles.glossy_bounces = 12
sc.cycles.caustics_refractive = True
sc.view_settings.view_transform = 'AgX'; sc.view_settings.look = 'AgX - Punchy'
sc.view_settings.exposure = float(args[4]) if len(args) > 4 else -0.6
if shape == 'banner': sc.render.resolution_x, sc.render.resolution_y = 1024, 512
else: sc.render.resolution_x, sc.render.resolution_y = 384, 384
sc.render.film_transparent = False

def mat(name, build):
    m = bpy.data.materials.new(name); m.use_nodes = True
    nt = m.node_tree; nt.nodes.clear()
    o = nt.nodes.new('ShaderNodeOutputMaterial'); build(nt, o); return m
def principled(nt, o, **kw):
    p = nt.nodes.new('ShaderNodeBsdfPrincipled')
    for k, v in kw.items(): p.inputs[k].default_value = v
    nt.links.new(p.outputs[0], o.inputs[0]); return p

TH = {
 'morning': dict(bg=(1.0,0.62,0.35), table=(0.96,0.84,0.70), key=(1.0,0.82,0.6), keyE=6.0, keyRot=(55,0,-60), world=0.9, accent='mint'),
 'midday':  dict(bg=(0.30,0.68,1.0), table=(0.85,0.92,0.98), key=(1.0,0.98,0.95), keyE=7.5, keyRot=(35,0,-30), world=1.1, accent='lemon'),
 'later':   dict(bg=(0.95,0.45,0.30), table=(0.72,0.52,0.36), key=(1.0,0.66,0.38), keyE=6.5, keyRot=(70,0,-75), world=0.7, accent='lemon'),
 'last':    dict(bg=(0.16,0.20,0.38), table=(0.42,0.30,0.22), key=(1.0,0.72,0.45), keyE=4.0, keyRot=(60,0,70), world=0.35, accent='none'),
}[kind]

# World: soft gradient light of the time of day
w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True
bgn = w.node_tree.nodes['Background']; bgn.inputs[0].default_value = (*TH['bg'], 1); bgn.inputs[1].default_value = TH['world']

# Table and backdrop (one curved sweep)
bpy.ops.mesh.primitive_plane_add(size=40, location=(0,0,0)); table = bpy.context.object
tm = mat('table', lambda nt,o: principled(nt,o,**{'Base Color':(*TH['table'],1),'Roughness':0.45}))
if kind in ('later','last'):
    def wood(nt,o):
        p = principled(nt,o,**{'Roughness':0.5})
        n = nt.nodes.new('ShaderNodeTexWave'); n.inputs['Scale'].default_value = 1.6; n.inputs['Distortion'].default_value = 6; n.bands_direction='X'
        r = nt.nodes.new('ShaderNodeValToRGB'); c=TH['table']
        r.color_ramp.elements[0].color=(c[0]*0.6,c[1]*0.6,c[2]*0.6,1); r.color_ramp.elements[1].color=(*c,1)
        nt.links.new(n.outputs[1], r.inputs[0]); nt.links.new(r.outputs[0], p.inputs['Base Color'])
    tm = mat('wood', wood)
table.data.materials.append(tm)
bpy.ops.mesh.primitive_plane_add(size=60, location=(0,14,10), rotation=(math.radians(90),0,0)); back = bpy.context.object
back.data.materials.append(mat('back', lambda nt,o: principled(nt,o,**{'Base Color':(*TH['bg'],1),'Roughness':0.9})))

# Glass: tapered tumbler via a lathe profile
def lathe(profile, segs=96, name='obj'):
    bm = bmesh.new(); rings=[]
    for (r,z) in profile:
        ring=[bm.verts.new((r*math.cos(2*math.pi*i/segs), r*math.sin(2*math.pi*i/segs), z)) for i in range(segs)]; rings.append(ring)
    for a,b in zip(rings, rings[1:]):
        for i in range(segs): bm.faces.new((a[i],a[(i+1)%segs],b[(i+1)%segs],b[i]))
    bm.faces.new(rings[0][::-1])
    me = bpy.data.meshes.new(name); bm.to_mesh(me); ob = bpy.data.objects.new(name, me); sc.collection.objects.link(ob)
    for p in me.polygons: p.use_smooth = True
    return ob
H=4.2; rb=1.25; rt=1.6; t=0.07
outer=[(0,0.0),(rb-0.08,0.0),(rb,0.08)] + [(rb+(rt-rb)*k/20, 0.08+(H-0.08)*k/20) for k in range(1,21)]
inner=[(rt-t, H)] + [(rb-t+(rt-rb)*(20-k)/20, 0.45+(H-0.45)*(20-k)/20) for k in range(1,21)] + [(rb-t-0.08,0.45),(0,0.45)]
glass = lathe(outer+inner[:-1]+[(0,0.45)], name='glass')
def glassm(nt,o):
    g = nt.nodes.new('ShaderNodeBsdfPrincipled'); g.inputs['Base Color'].default_value=(1,1,1,1)
    g.inputs['Roughness'].default_value=0.0; g.inputs['IOR'].default_value=1.5; g.inputs['Transmission Weight'].default_value=1.0
    nt.links.new(g.outputs[0], o.inputs[0])
glass.data.materials.append(mat('glass', glassm))
# Water: slightly smaller than the inside, with a gently curved surface
WL = H*0.72
water = lathe([(0,0.47),(rb-t-0.06,0.47)] + [(rb-t-0.005+(rt-rb)*k/20*((WL-0.47)/(H-0.45)), 0.47+(WL-0.47)*k/20) for k in range(1,21)] + [(0.0,WL-0.03)], name='water')
def waterm(nt,o):
    g = nt.nodes.new('ShaderNodeBsdfPrincipled'); g.inputs['Base Color'].default_value=(0.9,0.97,1,1)
    g.inputs['Roughness'].default_value=0.0; g.inputs['IOR'].default_value=1.333; g.inputs['Transmission Weight'].default_value=1.0
    nt.links.new(g.outputs[0], o.inputs[0])
    v = nt.nodes.new('ShaderNodeVolumeAbsorption'); v.inputs['Color'].default_value=(0.55,0.85,1.0,1); v.inputs['Density'].default_value=0.12
    nt.links.new(v.outputs[0], o.inputs['Volume'])
water.data.materials.append(mat('water', waterm))
# Ice cubes, rounded
icem = mat('ice', lambda nt,o: principled(nt,o,**{'Base Color':(0.95,0.98,1,1),'Roughness':0.08,'IOR':1.31,'Transmission Weight':1.0}))
for (x,y,z,rx,rz) in [(0.25,0.1,WL-0.25,12,20),(-0.45,-0.2,WL-0.35,-18,55),(0.1,-0.5,WL-0.75,30,-10)]:
    bpy.ops.mesh.primitive_cube_add(size=0.85, location=(x,y,z), rotation=(math.radians(rx),math.radians(8),math.radians(rz)))
    c = bpy.context.object; bv = c.modifiers.new('b','BEVEL'); bv.width=0.12; bv.segments=4
    c.data.materials.append(icem); bpy.ops.object.shade_smooth()
# Condensation droplets on the outside below the water line
dm = mat('drop', lambda nt,o: principled(nt,o,**{'Base Color':(1,1,1,1),'Roughness':0.0,'IOR':1.333,'Transmission Weight':1.0}))
bpy.ops.mesh.primitive_uv_sphere_add(segments=16, ring_count=8, radius=1); proto = bpy.context.object; proto.data.materials.append(dm); bpy.ops.object.shade_smooth()
for i in range(260):
    z = random.uniform(0.3, WL-0.1); a = random.uniform(-2.2, 1.0)  # mostly the side facing the camera
    r = rb + (rt-rb)*(z-0.08)/(H-0.08) + 0.01
    s = random.choice([0.025,0.03,0.035,0.045,0.06,0.075]) * (1.0 if random.random()<0.85 else 1.6)
    d = proto.copy(); d.data = proto.data; sc.collection.objects.link(d)
    d.location = (r*math.cos(a-math.pi/2), r*math.sin(a-math.pi/2), z); d.scale=(s,s*0.5,s*1.15)
    d.rotation_euler = (0,0,a)
proto.hide_render = True
# Accent
if TH['accent']=='lemon':
    bpy.ops.mesh.primitive_cylinder_add(vertices=64, radius=0.75, depth=0.12, location=(rt-0.15,-0.2,H-0.05), rotation=(math.radians(80),math.radians(-15),math.radians(-20)))
    l = bpy.context.object
    def lemon(nt,o):
        p = principled(nt,o,**{'Roughness':0.3,'Subsurface Weight':0.5,'Subsurface Radius':(1.0,0.8,0.2)})
        tc = nt.nodes.new('ShaderNodeTexCoord'); sep = nt.nodes.new('ShaderNodeSeparateXYZ'); nt.links.new(tc.outputs['Object'], sep.inputs[0])
        def put(sock, v):
            if isinstance(v, (int, float)): sock.default_value = v
            else: nt.links.new(v, sock)
        def m(op, a, b=None):
            n = nt.nodes.new('ShaderNodeMath'); n.operation = op
            put(n.inputs[0], a)
            if b is not None: put(n.inputs[1], b)
            return n.outputs[0]
        r = m('DIVIDE', m('SQRT', m('ADD', m('MULTIPLY', sep.outputs[0], sep.outputs[0]), m('MULTIPLY', sep.outputs[1], sep.outputs[1]))), 0.75)
        ang = m('ARCTAN2', sep.outputs[1], sep.outputs[0])
        seg = m('ABSOLUTE', m('SINE', m('MULTIPLY', ang, 5.0)))          # 10 segments
        pith_line = m('LESS_THAN', seg, m('MULTIPLY', 0.10, m('DIVIDE', 0.25, m('ADD', r, 0.05))))
        rind = m('GREATER_THAN', r, 0.90); pith_ring = m('GREATER_THAN', r, 0.82); core = m('LESS_THAN', r, 0.12)
        def mix(fac, c1, c2):
            n = nt.nodes.new('ShaderNodeMix'); n.data_type = 'RGBA'
            nt.links.new(fac, n.inputs['Factor'])
            if isinstance(c1, tuple): n.inputs['A'].default_value = c1
            else: nt.links.new(c1, n.inputs['A'])
            n.inputs['B'].default_value = c2
            return n.outputs['Result']
        flesh = (1.0, 0.80, 0.10, 1); pith = (1.0, 0.97, 0.80, 1); peel = (0.95, 0.70, 0.02, 1)
        c = mix(pith_line, flesh, pith); c = mix(core, c, pith); c = mix(pith_ring, c, pith); c = mix(rind, c, peel)
        nt.links.new(c, p.inputs['Base Color'])
    l.data.materials.append(mat('lemon', lemon)); bpy.ops.object.shade_smooth()
if TH['accent']=='mint':
    leaf = mat('leaf', lambda nt,o: principled(nt,o,**{'Base Color':(0.12,0.45,0.10,1),'Roughness':0.4,'Subsurface Weight':0.3}))
    for (x,y,z,rx,rz) in [(0.2,0.0,WL+0.02,10,30),(-0.3,0.25,WL+0.04,-12,110)]:
        bpy.ops.mesh.primitive_uv_sphere_add(segments=24, ring_count=12, radius=0.4, location=(x,y,z), rotation=(math.radians(rx),0,math.radians(rz)))
        lf = bpy.context.object; lf.scale=(1.0,0.5,0.05); lf.data.materials.append(leaf); bpy.ops.object.shade_smooth()
# Lights
bpy.ops.object.light_add(type='SUN', rotation=tuple(math.radians(a) for a in TH['keyRot'])); sun = bpy.context.object
sun.data.energy = TH['keyE']; sun.data.color = TH['key']; sun.data.angle = math.radians(3)
bpy.ops.object.light_add(type='AREA', location=(-5,-6,7)); fill = bpy.context.object
fill.data.energy = 900 if kind!='last' else 350; fill.data.size = 6; fill.rotation_euler = (math.radians(50),0,math.radians(-40))
fill.data.color = (1,1,1) if kind!='last' else (0.6,0.7,1.0)
bpy.ops.object.light_add(type='AREA', location=(4,9,5)); rim = bpy.context.object
rim.data.energy = 600; rim.data.size = 4; rim.rotation_euler = (math.radians(-60),0,math.radians(160))
# Camera
if shape=='banner': loc, tgt, lens, shift = (0,-17,5.0), (0,0,2.15), 56, -0.0
else: loc, tgt, lens, shift = (0,-13,4.6), (0,0,2.25), 58, 0
bpy.ops.object.camera_add(location=loc); cam = bpy.context.object; sc.camera = cam
cam.data.lens = lens
d = Vector(tgt) - cam.location; cam.rotation_euler = d.to_track_quat('-Z','Y').to_euler()
if shape=='banner':
    # glass off centre to the right, room for the system's text on the left in a wide crop
    cam.data.shift_x = 0.0
cam.data.dof.use_dof = True; cam.data.dof.focus_distance = (Vector(tgt)-cam.location).length; cam.data.dof.aperture_fstop = 4.0
sc.render.filepath = out; sc.render.image_settings.file_format='PNG'
bpy.ops.render.render(write_still=True)
print('rendered', out)
