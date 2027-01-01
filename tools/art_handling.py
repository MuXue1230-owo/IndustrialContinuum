"""Bulk logistics. Zinc skins, enamel bands, inspection slots and directional markings."""
from mi_style import (
    GRAPHITE, GRAPHITE_DK, STEEL, STEEL_DK, STEEL_LT, el,
    fill, groove, plain_steel, plot, rot4, rot6, tint,
)

AMBER = (214, 146, 48)
TEAL = (57, 146, 150)
BLUE = (77, 126, 163)


def skin(c, seed, inset=True):
    img = plain_steel(c, seed)
    if inset:
        groove(img, (2, 2, 13, 13))
    for x in (1, 14):
        for y in (1, 14):
            plot(img, [(x, y)], tint(c, 50))
            plot(img, [(x, y + 1)], tint(c, -62))
    return img


def indicator(color):
    img = skin(STEEL_DK, 94)
    fill(img, (3, 3, 12, 12), GRAPHITE_DK)
    for i in range(5):
        x = 3 + i
        fill(img, (x, 7 - i, x, 9 - i), color)
        fill(img, (15-x, 7 - i, 15-x, 9 - i), color)
    fill(img, (7, 6, 8, 11), color)
    return img


def grille():
    img = skin((73, 101, 112), 91, False)
    for y in range(4, 13, 2):
        fill(img, (3, y, 12, y), GRAPHITE_DK)
        fill(img, (3, y+1, 12, y+1), STEEL)
    return img


def gauge():
    img = skin((146, 153, 147), 95, False)
    fill(img, (2, 3, 13, 9), GRAPHITE_DK)
    for x in (4, 7, 10):
        fill(img, (x, 5, x, 7), (128, 215, 180))
    fill(img, (3, 11, 5, 12), AMBER)
    fill(img, (8, 11, 12, 12), STEEL_DK)
    return img


def apply(w):
    def tex(suffix, image):
        return w.tex('bulk_silo_' + suffix, image)

    palette = dict(skin=tex('galvanized', skin(STEEL, 77, False)), base=tex('foot', skin(GRAPHITE, 78)),
                   dark=tex('rubber', plain_steel(GRAPHITE_DK, 79)), drive=tex('motor', grille()),
                   warn=tex('ochre', skin(AMBER, 80, False)), glass=tex('glass', gauge()),
                   blue=tex('pneumatic', skin(BLUE, 81, False)), arrow=tex('direction', indicator(AMBER)),
                   enamel=tex('enamel', skin(TEAL, 82, False)), pale=tex('pale', skin(STEEL_LT, 83)))
    def block(name, parts, rotation=rot4, extra=None):
        keys = {face['texture'][1:] for part in parts for face in part['faces'].values()}
        textures = {k: v for k, v in {**palette, **(extra or {})}.items() if k in keys}
        w.block(name, textures, parts, states={'variants': rotation('mi:block/' + name)} if rotation else None)

    for sign, name in ((1, 'inclined_conveyor'), (-1, 'declined_conveyor')):
        parts = []
        for n in range(4):
            z, y = n * 4, 12 - n * 4 if sign > 0 else n * 4
            parts.append(el((2, y, z), (14, y+4, z+4), 'belt'))
            for x in (0, 14):
                parts.append(el((x, y, z+1), (x+2, y+4, z+4), 'rail'))
                parts.append(el((x, y, z), (x+2, y+4, z+1), 'warn'))
        block(name, parts, extra={'belt': 'mi:block/conveyor_belt', 'rail': 'mi:block/conveyor_rail'})
    block('bucket_elevator', [
        el((0,0,0),(16,3,16),'base'), el((1,3,1),(15,16,13),'skin', over={'up':'arrow'}),
        el((2,4,13),(14,13,16),'drive'), el((2,6,0),(14,13,1),'base', over={'north':'drive'}),
        el((0,13,1),(16,15,13),'warn')])
    block('bucket_elevator_segment', [
        el((2,2,3),(14,14,13),'skin'), el((1,0,2),(15,2,14),'base'), el((1,14,2),(15,16,14),'base'),
        el((4,3,2),(12,13,3),'dark'), el((4,4,1),(12,6,3),'warn'), el((4,9,1),(12,11,3),'warn'),
        el((4,3,13),(12,13,14),'drive')], None)
    block('screw_conveyor', [
        el((1,0,1),(15,4,15),'base'), el((2,4,0),(14,14,16),'drive'),
        el((0,8,7),(16,15,15),'skin'), el((1,15,7),(15,16,15),'base', over={'up':'dark'}),
        el((4,14,0),(12,15,7),'arrow', uv_full=True), el((1,4,0),(15,6,2),'warn')])
    parts = [el((2,3,0),(14,8,16),'skin'), el((2,8,0),(4,14,16),'skin'),
             el((12,8,0),(14,14,16),'skin'), el((6,8,0),(10,11,16),'base')]
    for z in (1, 5, 9, 13):
        parts.extend([el((4,7,z),(12,12,z+2),'pale'), el((1,2,z),(15,4,z+2),'base')])
    for z in (1,13):
        parts.append(el((1,3,z),(15,15,z+2),'base'))
    block('screw_flight', parts, rot6)
    block('pneumatic_conveyor', [
        el((0,0,1),(16,3,15),'base'), el((1,3,2),(15,14,14),'blue'),
        el((4,4,0),(12,12,16),'skin'), el((3,3,0),(13,13,2),'base'),
        el((2,14,3),(14,15,13),'arrow', uv_full=True), el((0,5,4),(2,12,12),'drive', uv_full=True)])
    # One manually directed outlet, plus a physical inlet arm for every adjoining upstream pipe.
    hub = [el((3,3,3),(13,13,13),'blue'), el((3,3,0),(13,13,2),'warn'), el((4,4,2),(12,12,3),'base'),
           el((4,13,4),(12,14,12),'arrow', uv_full=True)]
    inlet = [el((4,4,0),(12,12,3),'skin'), el((3,3,0),(13,13,1),'base')]
    w.part('pneumatic_duct_inlet', palette, inlet)
    states = []
    for key, state in rot6('mi:block/pneumatic_duct').items():
        states.append({'when': {'facing': key.split('=')[1]}, 'apply': state})
    for key, state in rot6('mi:block/pneumatic_duct_inlet').items():
        d = key.split('=')[1]
        states.append({'when': {d: 'true'}, 'apply': state})
    w.block('pneumatic_duct', palette, hub, states={'multipart': states}, item='mi:block/pneumatic_duct_inventory')
    w.part('pneumatic_duct_inventory', palette, hub + [el((4,4,13),(12,12,16),'skin'), el((3,3,15),(13,13,16),'base')])
    block('weigh_feeder', [
        el((0,0,1),(16,3,15),'base'), el((2,3,4),(14,7,12),'warn'),
        el((0,7,0),(16,9,16),'enamel'), el((2,9,0),(14,11,16),'belt'),
        el((0,9,0),(2,11,16),'base'), el((14,9,0),(16,11,16),'base'),
        el((4,2,2),(12,7,4),'glass', uv_full=True)], extra={'belt': 'mi:block/conveyor_belt'})
    block('bulk_silo', [
        el((1,6,1),(15,14,15),'pale'), el((3,3,3),(13,6,13),'skin'), el((5,0,5),(11,3,11),'base'),
        el((0,14,0),(16,16,16),'enamel', over={'up':'drive'}),
        el((4,6,0),(12,13,1),'arrow', uv_full=True),
        *[el((x,0,z),(x+2,14,z+2),'base') for x in (0,14) for z in (0,14)]])
    block('loading_dock', [
        el((0,0,0),(16,3,16),'base'), el((1,3,1),(15,6,15),'skin'), el((0,6,0),(16,8,16),'drive'),
        el((1,8,1),(3,11,15),'warn'), el((13,8,1),(15,11,15),'warn'),
        el((5,3,0),(11,6,1),'glass', uv_full=True)])
    block('ladle_stand', [
        el((0,0,0),(16,3,16),'base'), el((2,3,2),(14,5,14),'refractory',over={'up':'dark'}),
        el((5,3,0),(11,7,2),'base', over={'north':'glass'}, uv_full=True),
        el((0,3,2),(2,13,14),'warn'), el((14,3,2),(16,13,14),'warn'),
        *[el((x,8,6),(x+2,9.5,10),'base') for x in (2,12)]],
        extra={'refractory':'mi:block/refractory_bricks'})
    for name, paint in [('bridge_crane','warn'), ('gantry_crane','enamel')]:
        block(name, [el((0,11,0),(16,16,16),paint,over={'up':'arrow'}),
                     el((1,5,1),(15,11,15),'drive',uv_full=True),
                     el((4,3,4),(12,5,12),'base'), el((0,6,2),(1,10,14),'base'),
                     el((15,6,2),(16,10,14),'base')])
    block('crane_rail', [el((2,12,0),(14,16,16),'warn'), el((4,7,0),(12,12,16),'skin'),
                         el((1,5,0),(15,7,16),'base')])
    block('gantry_leg', [el((2,0,2),(14,2,14),'base'), el((2,14,2),(14,16,14),'base'),
                         el((4,2,4),(12,14,12),'enamel')], None)
    w.part('crane_trolley', palette, [el((2,0,2),(14,3,14),'warn', cull=False),
            el((4,-1,4),(12,0,12),'base', cull=False),
            *[el((x,2,3),(x+2,5,13),'drive',cull=False) for x in (1,13)]])
    w.part('freight_crate', palette, [
        el((1,2,1),(15,13,15),'enamel'), el((0,0,0),(16,2,16),'base'), el((0,13,0),(16,15,16),'skin'),
        *[el((x,2,z),(x+2,13,z+2),'pale') for x in (0,14) for z in (0,14)],
        el((4,5,0),(12,11,1),'glass',uv_full=True)])
    w.part('molten_ladle', {**palette, 'brick':'mi:block/refractory_bricks'}, [
        el((4,0,4),(12,2,12),'base'), el((3,2,3),(13,4,13),'brick'),
        # Leave a real well for the measured fill level in the dock and on the crane.
        *[el((2,4,z),(14,11,z+1),'skin', over={'north':'brick'} if z==13 else {'south':'brick'}) for z in (2,13)],
        *[el((x,4,3),(x+1,11,13),'skin', over={'west':'brick'} if x==13 else {'east':'brick'}) for x in (2,13)],
        el((1,11,1),(15,13,3),'brick'), el((1,11,13),(15,13,15),'brick'),
        el((1,11,3),(3,13,13),'brick'), el((13,11,3),(15,13,13),'brick'),
        el((0,6,6),(2,10,10),'warn'), el((14,6,6),(16,10,10),'warn')])
    for id in ('freight_crate', 'molten_ladle'):
        w.json('models/item/' + id + '.json', {'parent': 'mi:block/' + id})

    # Red inlet, amber outlet and an isolated teal-to-blue secondary circuit.
    fan = skin(STEEL_DK, 177)
    for x in range(2,14):
        for y in range(2,14):
            u, v = x - 7.5, y - 7.5
            if u*u + v*v < 35:
                plot(fan, [(x,y)], GRAPHITE_DK if (abs(u) > abs(v)) == (u*v > 0) else STEEL)
    fill(fan, (6,6,9,9), STEEL_DK)
    jacket = skin((114, 122, 123), 174, False)
    for y in (3, 12):
        fill(jacket, (0,y,15,y), GRAPHITE)
        fill(jacket, (0,y+1,15,y+1), STEEL_LT)
    palette.update(copper=w.tex('steam_header_copper', skin((178,86,51), 176, False)),
                   weld=w.tex('steam_header_weld', jacket), fan=w.tex('cooling_tower_fan', fan))
    block('plate_heat_exchanger', [
        el((0, 0, 0), (16, 2, 16), 'base'),
        el((5, 5, 0), (11, 11, 2), 'warn'),
        el((5, 5, 14), (11, 11, 16), 'copper'),
        el((0, 5, 5), (2, 11, 11), 'blue'),
        el((14, 5, 5), (16, 11, 11), 'enamel'),
        el((2, 2, 2), (14, 13, 4), 'copper'),
        el((2, 2, 12), (14, 13, 14), 'copper'),
        el((2, 3, 4), (14, 12, 12), 'dark'),
        el((3, 2, 4), (13, 14, 5), 'skin'),
        el((3, 2, 6), (13, 14, 7), 'skin'),
        el((3, 2, 8), (13, 14, 9), 'skin'),
        el((3, 2, 10), (13, 14, 11), 'skin'),
        el((5, 13, 2), (11, 14, 4), 'arrow'),
    ])
    block('steam_header', [
        el((0, 0, 0), (16, 2, 16), 'base'),
        el((5, 5, 0), (11, 11, 2), 'warn'),
        el((5, 5, 14), (11, 11, 16), 'copper'),
        el((0, 5, 5), (2, 11, 11), 'warn'),
        el((14, 5, 5), (16, 11, 11), 'warn'),
        el((2, 4, 2), (14, 12, 14), 'weld'),
        el((3, 2, 3), (5, 4, 13), 'skin'),
        el((11, 2, 3), (13, 4, 13), 'skin'),
        el((3, 12, 4), (6, 15, 7), 'glass'),
        el((9, 12, 8), (12, 15, 11), 'drive'),
        el((6, 12, 2), (10, 13, 6), 'arrow'),
    ])
    block('surface_condenser', [
        el((0, 0, 0), (16, 2, 16), 'base'),
        el((5, 5, 0), (11, 11, 2), 'warn'),
        el((5, 5, 14), (11, 11, 16), 'copper'),
        el((0, 5, 5), (2, 11, 11), 'blue'),
        el((14, 5, 5), (16, 11, 11), 'enamel'),
        el((2, 2, 2), (14, 12, 14), 'pale'),
        el((3, 12, 3), (13, 13, 13), 'base'),
        el((3, 13, 3), (4, 15, 13), 'copper'),
        el((6, 13, 3), (7, 15, 13), 'copper'),
        el((9, 13, 3), (10, 15, 13), 'copper'),
        el((12, 13, 3), (13, 15, 13), 'copper'),
        el((5, 12, 1), (11, 13, 3), 'arrow'),
    ])
    block('cooling_tower', [
        el((0, 0, 0), (16, 2, 16), 'base'),
        el((5, 5, 0), (11, 11, 2), 'warn'),
        el((5, 5, 14), (11, 11, 16), 'copper'),
        el((2, 2, 2), (14, 6, 14), 'base'),
        el((3, 6, 2), (13, 11, 14), 'drive'),
        el((4, 11, 4), (12, 13, 12), 'skin'),
        el((2, 13, 2), (14, 15, 14), 'fan'),
        el((5, 11, 1), (11, 12, 4), 'arrow'),
    ])
    pumps = [
        el((0, 0, 0), (16, 2, 16), 'base'),
        el((5, 5, 0), (11, 11, 2), 'warn'),
        el((5, 5, 14), (11, 11, 16), 'copper'),
        el((0, 5, 5), (2, 11, 11), 'blue'),
        el((14, 5, 5), (16, 11, 11), 'enamel'),
        el((2, 2, 2), (14, 13, 14), 'skin'),
        el((3, 13, 3), (8, 15, 13), 'drive'),
        el((9, 13, 3), (13, 15, 13), 'copper'),
        el((5, 12, 1), (11, 13, 2), 'arrow'),
        el((11, 7, 1), (14, 11, 2), 'glass'),
    ]
    block('industrial_heat_pump', pumps)
    block('cascade_heat_pump', pumps, extra={'skin': palette['enamel'], 'copper': palette['pale'],
                                             'base': palette['dark']})
