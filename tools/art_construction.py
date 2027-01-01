"""16 px steelwork. Use local UVs so a two-pixel lip stays two texels tall."""
from mi_style import (
    STEEL, STEEL_LT, GRAPHITE, GRAPHITE_DK, SAFETY, bevel, bolt, brushed,
    el, fill, hazard, new, plain_steel, plot, rot4, tint,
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
