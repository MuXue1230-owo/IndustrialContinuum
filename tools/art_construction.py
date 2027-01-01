"""16 px steelwork. Use local UVs so a two-pixel lip stays two texels tall."""
from PIL import Image

from mi_style import (
    STEEL, STEEL_LT, GRAPHITE, GRAPHITE_DK, SAFETY, bevel, bolt, brushed,
    el, fill, hazard, multipart_arms, new, plain_steel, plot, rot4, tint,
)


def channel(color, seed):
    img = new()
    brushed(img, (0, 0, 15, 15), color, seed, var=7)
    bevel(img, (0, 0, 15, 15))
    for y in (2, 12):
        fill(img, (1, y, 14, y), tint(color, -16))
        fill(img, (1, y + 1, 14, y + 1), tint(color, 12))
    for x in (2, 12):
        for y in (4, 10):
            bolt(img, x, y)
    return img


def tread():
    img = plain_steel((101, 117, 124), 51)
    for y in range(1, 16, 4):
        for x in range(1, 15, 4):
            p = x + (y // 4 % 2) * 2
            plot(img, [(p, y), (p+1, y-1)], STEEL_LT)
            plot(img, [(p, y+1), (p+1, y)], GRAPHITE)
    return img


def enamel():
    img = plain_steel((212, 151, 47), 53)
    for y in (0, 3, 7, 10, 14):
        fill(img, (0, y, 15, y), tint(SAFETY, 12))
    plot(img, [(4, 1), (13, 14), (12, 14), (6, 9), (9, 3)], STEEL)
    return img


def apply(w):
    def tex(name, img):
        return w.tex('works_' + name, img)

    stripes = plain_steel(GRAPHITE_DK, 56)
    hazard(stripes, (0, 0, 15, 15))
    bevel(stripes, (0, 0, 15, 15), hi=12, lo=-20)
    palette = dict(web=tex('web', channel((68, 85, 96), 50)), plate=tex('plate', channel(STEEL, 52)),
                   tread=tex('tread', tread()), yellow=tex('enamel', enamel()),
                   shoe=tex('shoe', channel(GRAPHITE, 54)), stripe=tex('stripe', stripes))

    def used(parts):
        keys = {face['texture'][1:] for part in parts for face in part['faces'].values()}
        return {k: v for k, v in palette.items() if k in keys}

    def block(name, parts, turn=True):
        w.block(name, used(parts), parts, states={'variants': rot4('mi:block/' + name)} if turn else None)

    grating = [el((x, 13, 0), (x+2, 16, 16), 'web', over={'up': 'plate'}) for x in (0, 14)]
    grating += [el((2, 14, z), (14, 16, min(16, z+2)), 'plate', over={'up': 'tread'})
                for z in (0, 4, 8, 12, 15)]
    grating.append(el((7, 2, 0), (9, 14, 16), 'web'))
    grating.append(el((5, 0, 0), (11, 2, 16), 'shoe'))
    block('steel_walkway', grating, False)

    steps = [el((0, y, z), (16, y+2, z+8), 'web', over={'up': 'tread', 'north': 'yellow'})
             for y, z in ((6, 0), (14, 8))]
    for x in (1, 13):
        steps += [el((x, 0, 0), (x+2, 6, 8), 'web'), el((x, 0, 8), (x+2, 14, 16), 'web')]
    steps.append(el((3, 10, 14), (13, 12, 16), 'shoe'))
    block('steel_steps', steps)

    rail = [el((x, 0, 13), (x+2, 14, 15), 'plate') for x in (0, 14)]
    rail += [el((0, 14, 13), (16, 16, 15), 'yellow'), el((2, 7, 13), (14, 9, 15), 'yellow'),
             el((2, 0, 13), (14, 3, 15), 'web')]
    block('safety_railing', rail)
    posts = [el((x, 0, 12), (x+2, 16, 16), 'web') for x in (0, 14)]
    shut = posts + [el((2, 2, 13), (14, 4, 15), 'yellow'), el((2, 13, 13), (14, 15, 15), 'stripe'),
                    el((12, 4, 13), (14, 13, 15), 'yellow')]
    swung = posts + [el((0, 2, 0), (2, 4, 12), 'yellow'), el((0, 13, 0), (2, 15, 12), 'stripe'),
                     el((0, 4, 0), (2, 13, 2), 'yellow')]
    variants = {}
    for flag, suffix in (('false', ''), ('true', '_open')):
        for facing, model in rot4('mi:block/safety_gate' + suffix).items():
            variants[f'{facing},open={flag}'] = model
    w.block('safety_gate', used(shut), shut, states={'variants': variants})
    w.part('safety_gate_open', used(swung), swung)

    block('pipe_rack_post', [
        el((2, 0, 2), (14, 2, 14), 'shoe'), el((4, 2, 4), (12, 14, 6), 'plate'),
        el((4, 2, 10), (12, 14, 12), 'plate'), el((7, 2, 6), (9, 14, 10), 'web'),
        el((0, 14, 3), (16, 16, 13), 'plate')], False)
    block('steel_girder', [
        el((0, 14, 3), (16, 16, 13), 'plate'), el((0, 7, 7), (16, 14, 9), 'web'),
        el((0, 5, 3), (16, 7, 13), 'plate'), el((7, 7, 4), (9, 14, 7), 'shoe'),
        el((7, 7, 9), (9, 14, 12), 'shoe')])
    block('wall_bracket', [
        el((3, 0, 14), (13, 16, 16), 'web'), el((3, 14, 0), (13, 16, 14), 'plate'),
        el((5, 11, 2), (11, 14, 14), 'web'), el((6, 8, 5), (10, 11, 14), 'web'),
        el((6, 5, 8), (10, 8, 14), 'web'), el((6, 2, 11), (10, 5, 14), 'web')])

    # Keep fittings interchangeable with their bare conduits, including vertical branches.
    def fitting(name, housing, arm, alternative=None):
        base = 'mi:block/' + name
        parts = multipart_arms(base, base + '_arm')
        if alternative is not None:
            parts[0]['when'] = {'open': 'false'}
            parts.append({'when': {'open': 'true'}, 'apply': {'model': base + '_open'}})
            w.part(name + '_open', used(alternative), alternative)
        w.block(name, used(housing), housing, states={'multipart': parts})
        w.part(name + '_arm', used(arm), arm)

    jacket = plain_steel((46, 54, 56), 57)
    for coord in (5, 10):
        fill(jacket, (coord, 0, coord, 15), (30, 38, 41))
    for coord in (6, 9):
        fill(jacket, (0, coord, 15, coord), (173, 100, 44))
    palette['jacket'] = tex('jacket', jacket)
    fitting('lv_cable_tray', [
        el((6, 6, 6), (10, 10, 10), 'jacket'), el((3, 4, 3), (13, 6, 13), 'plate'),
        el((4, 0, 4), (5, 4, 12), 'web'), el((11, 0, 4), (12, 4, 12), 'web')], [
        el((6, 6, 0), (10, 10, 6), 'jacket'), el((3, 4, 0), (13, 6, 3), 'plate'),
        el((3, 6, 0), (4, 8, 3), 'yellow'), el((12, 6, 0), (13, 8, 3), 'yellow')])

    blue = channel((50, 101, 135), 58)
    fill(blue, (4, 4, 11, 5), (26, 52, 69))
    plot(blue, [(5, 4), (6, 4), (8, 4)], (135, 207, 196))
    for x in (4, 11):
        bolt(blue, x, 10)
    palette['blue'] = tex('port', blue)
    fitting('data_junction_box', [el((3, 3, 3), (13, 13, 13), 'blue')],
            [el((6, 6, 0), (10, 10, 3), 'shoe')])

    door = plain_steel((148, 165, 164), 59)
    bevel(door, (2, 1, 13, 14))
    fill(door, (3, 4, 6, 10), GRAPHITE_DK)
    fill(door, (4, 5, 5, 9), (42, 52, 58))
    fill(door, (8, 3, 11, 4), (220, 221, 204))
    plot(door, [(9, 4), (10, 4)], GRAPHITE)
    for y in (9, 11):
        fill(door, (8, y, 11, y), (61, 71, 77))
        fill(door, (8, y+1, 11, y+1), (175, 185, 179))
    hazard(door, (3, 13, 12, 13))
    # North faces use 16-x for u, placing all handles on the right of their doors.
    door = door.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    palette['door'] = tex('door', door)

    def enclosure(y, handle):
        return [
            el((2, 1, 2), (14, 15, 14), 'door', over={'up': 'plate', 'down': 'web'}),
            el((2, 0, 3), (4, 1, 13), 'shoe'), el((12, 0, 3), (14, 1, 13), 'shoe'),
            el((4, y, 1), (6, y+2, 2), handle), el((10, y, 14), (12, y+2, 15), handle),
            el((1, y, 10), (2, y+2, 12), handle), el((14, y, 4), (15, y+2, 6), handle)]

    palette['red'] = tex('red', plain_steel((166, 50, 36), 61))
    fitting('lv_switch_cabinet', enclosure(10, 'red'),
            [el((6, 6, 0), (10, 10, 2), 'shoe')], enclosure(6, 'yellow'))

    # All three lenses are physical. Only the selected lens receives light from the LV lamp.
    housings = [el((3, 0, 3), (13, 2, 13), 'shoe'), el((6, 2, 6), (10, 4, 10), 'plate')]
    for y in (7, 11, 15):
        housings.append(el((5, y, 5), (11, y+1, 11), 'web'))
    variants = {'lit=false': {'model': 'mi:block/stack_light'}}
    for i, color in enumerate(('green', 'amber', 'red')):
        variants[f'lit=true,band={i}'] = {'model': 'mi:block/stack_light_' + color}
    for active in range(-1, 3):
        glass = new()
        beacons = [((30, 70, 56), (90, 244, 134)), ((98, 73, 40), (255, 187, 37)),
                   ((99, 41, 41), (255, 80, 54))]
        lenses = []
        for i, colors in enumerate(beacons):
            y = 4 + i * 4
            bright = i == active
            color = colors[int(bright)]
            brushed(glass, (0, 13-y, 15, 15-y), color, 70+i, var=4)
            fill(glass, (5, 15-y, 10, 15-y), tint(color, -20))
            fill(glass, (6, 13-y, 6, 14-y), tint(color, 26))
            if bright:
                fill(glass, (7, 14-y, 9, 14-y), tint(color, 58))
            lenses.append(el((5, y, 5), (11, y+3, 11), 'lens', over={'up': 'plate', 'down': 'plate'}))
        name = 'stack_light' + ('', '_green', '_amber', '_red')[active+1]
        palette['lens'] = tex(name, glass)
        parts = housings + lenses
        if active < 0:
            w.block(name, used(parts), parts, states={'variants': variants})
        else:
            w.part(name, used(parts), parts)

    # The inventory has a baked arrow. In-world lettering is drawn with the local light map.
    arrow = new()
    fill(arrow, (1, 6, 11, 9), (255, 255, 255))
    for k in range(6):
        fill(arrow, (9+k, 2+k, 9+k, 13-k), (255, 255, 255))
    tex('arrow', arrow)
    variants = {}
    for wall, suffix in [('false', ''), ('true', '_wall')]:
        for facing, model in rot4('mi:block/route_plate' + suffix).items():
            variants[f'{facing},wall={wall}'] = model

    def panel(low, key):
        face = plain_steel((54, 65, 72), 77)
        bevel(face, (0, low, 15, low+8))
        fill(face, (1, low+1, 14, low+7), (30, 38, 44))
        for x in (0, 15):
            plot(face, [(x, low+2), (x, low+6)], STEEL_LT)
        palette[key] = tex(key, face)
        return face

    front = panel(1, 'route')
    panel(3, 'route_wall')
    sign = [el((0, 6, 7), (16, 15, 9), 'plate', over={'north': 'route'}),
            el((7, 1, 7), (9, 6, 9), 'web'), el((4, 0, 5), (12, 1, 11), 'shoe')]
    mount = [el((0, 4, 13), (16, 13, 15), 'plate', over={'north': 'route_wall'}),
             el((2, 6, 15), (14, 11, 16), 'shoe')]
    w.block('route_plate', used(sign), sign, states={'variants': variants}, item='mi:block/route_plate_inventory')
    w.part('route_plate_wall', used(mount), mount)
    fill(front, (3, 5, 10, 5), SAFETY)
    for k in range(3):
        fill(front, (9+k, 3+k, 9+k, 7-k), SAFETY)
    w.part('route_plate_inventory', dict(used(sign), route=tex('route_item', front)), sign)
