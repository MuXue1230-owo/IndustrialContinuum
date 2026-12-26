"""独立能源设备。沿用方块原有的 lit / powered 位，物品栏显示断电状态。"""

from mi_style import (
    COPPER, GRAPHITE, GRAPHITE_DK, LV_C, MV_C, STEEL, STEEL_DK, STEEL_LT,
    bevel, brushed, circle, fill, groove, plain_steel, plot, tint,
)

IRON = (74, 80, 88)
BLACK = (27, 30, 37)
CERAMIC = (213, 211, 194)


def mark(img, x, y, rows, colors):
    """点阵只占面板的一部分，空白处露出底板。"""
    for dy, row in enumerate(rows):
        for dx, key in enumerate(row):
            if key != ".":
                img.putpixel((x + dx, y + dy), (*colors[key], 255))


def rivets(img, inset=1):
    for x in (inset, 15 - inset):
        for y in (inset, 15 - inset):
            plot(img, [(x, y)], (208, 211, 210))
            plot(img, [(x, y + 1)], GRAPHITE_DK)


def emit_cube(w, name, face, top=None, bottom="mi:block/machine_casing", *, state=None, on=None, on_top=None):
    """满方块复用原版剔除规则；运行变体只换变化的面，不重复定义模型。"""
    side = w.tex(name, face)
    if top is None:
        parent, key, textures = "cube_all", "all", {"all": side}
    else:
        top_ref = top if isinstance(top, str) else w.tex(name + "_top", top)
        parent, key = "cube_bottom_top", "side"
        textures = {"side": side, "top": top_ref, "bottom": bottom}
    w.json(f"models/block/{name}.json", {"parent": "minecraft:block/" + parent, "textures": textures})
    ref = "mi:block/" + name
    variants = {"": {"model": ref}}
    if state is not None:
        active = {key: w.tex(name + "_on", on)}
        if on_top is not None:
            active["top"] = w.tex(name + "_top_on", on_top)
        w.json(f"models/block/{name}_on.json", {"parent": ref, "textures": active})
        variants = {state + "=false": {"model": ref}, state + "=true": {"model": ref + "_on"}}
    w.json(f"blockstates/{name}.json", {"variants": variants})
    w.json(f"models/item/{name}.json", {"parent": ref})


def led(lit):
    # 四块磨砂扩散片，断电后还能辨认细密的灯珠阵列。
    img = plain_steel((72, 81, 88), 20)
    for x in (1, 8):
        for y in (1, 8):
            frame = (x, y, x + 6, y + 6)
            fill(img, frame, (222, 202, 154) if lit else (82, 89, 98))
            groove(img, frame, -30)
            for dx in range(1, 6):
                for dy in range(1, 6):
                    dot = dx % 2 and dy % 2
                    color = ((255, 255, 248) if dot else (255, 241, 191)) if lit else (
                        (196, 201, 200) if dot else (139, 152, 159))
                    plot(img, [(x + dx, y + dy)], color)
    for x, y in ((1, 1), (13, 1), (1, 13), (13, 13)):
        fill(img, (x, y, x + 1, y + 1), GRAPHITE)
        plot(img, [(x, y)], STEEL_LT)
    return img


def heater_lid(electric):
    img = plain_steel(STEEL_DK if electric else (94, 86, 80), 21)
    for radius, color in [(7, GRAPHITE_DK), (6, COPPER), (5, (111, 63, 43)), (4, (56, 39, 34))]:
        circle(img, 7.5, 7.5, 0, radius, color)
    for y in (6, 8, 10):
        fill(img, (5, y, 10, y), tint(COPPER, 20 - y * 4))
    rivets(img)
    return img


def combustion(lit):
    # 弧形炉门、炉箅、灰斗。暖色从炉箅透出，停火时保持深色。
    img = plain_steel((90, 78, 71), 22)
    for y in (1, 5, 9):
        for x in range(1 - (y // 4 % 2) * 4, 15, 8):
            brick = (max(x, 1), y, min(x + 6, 14), y + 2)
            brushed(img, brick, (159, 92, 59), y + x, var=7)
            bevel(img, brick, 21, -19)
    for y, pad in enumerate([5, 3, 2, 1, 1, 1, 1, 1, 1, 1], 2):
        fill(img, (pad, y, 15 - pad, y), BLACK)
    for y, pad in enumerate([5, 3, 2, 2, 2, 2, 2, 2], 3):
        fill(img, (pad, y, 15 - pad, y), IRON if y < 5 else GRAPHITE)
    fill(img, (3, 5, 12, 10), (40, 29, 28))
    if lit:
        mark(img, 3, 5, ["...r..o...", ".r.o.ry.r.", ".o.y.oy.or", "ryoyrywoyo", "oywywywyyw", "yrrooyoroy"],
             {"r": (157, 45, 21), "o": (249, 105, 20), "y": (255, 192, 47), "w": (255, 245, 153)})
    for x in (4, 7, 10):
        fill(img, (x, 5, x, 10), (110, 53, 31) if lit else (69, 62, 61))
        plot(img, [(x, 5)], (116, 101, 86))
    fill(img, (2, 12, 13, 14), IRON)
    bevel(img, (2, 12, 13, 14), 38, -30)
    fill(img, (5, 13, 10, 13), BLACK)
    plot(img, [(2, 7), (13, 7)], STEEL_LT)
    return img


def electric(lit):
    img = plain_steel(STEEL_DK, 23)
    fill(img, (2, 2, 13, 13), (101, 46, 34) if lit else (49, 48, 51))
    groove(img, (1, 1, 14, 14))
    for y in (3, 7, 11):
        fill(img, (2, y, 13, y + 1), (232, 86, 22) if lit else (110, 60, 46))
        fill(img, (3, y, 12, y), (255, 222, 98) if lit else (196, 111, 73))
    for x, y in ((12, 4), (2, 8)):
        fill(img, (x, y, x + 1, y + 2), (245, 118, 36) if lit else (146, 77, 52))
        fill(img, (x, y, x, y + 2), (255, 202, 90) if lit else COPPER)
    for x, y in ((1, 2), (12, 10)):
        fill(img, (x, y, x + 2, y + 3), CERAMIC)
        bevel(img, (x, y, x + 2, y + 3), 22, -60)
        fill(img, (x + 1, y + 1, x + 1, y + 2), MV_C)
    rivets(img)
    return img


def capacitor(mv, charged):
    # 电压等级同时用色带和罐体数量表示。小灯只表示电量超过 1%。
    img = plain_steel(GRAPHITE, 25)
    band = MV_C if mv else LV_C
    fill(img, (1, 1, 14, 14), BLACK)
    for x in ((2, 6, 10) if mv else (2, 9)):
        right = x + (3 if mv else 4)
        fill(img, (x + 1, 2, right - 1, 12), STEEL)
        for dx, col in enumerate([48, 8, -32, -63] if mv else [0, 46, 12, -12, -57]):
            fill(img, (x + dx, 4, x + dx, 11), tint((76, 133, 160), col))
        for y in (3, 10):
            fill(img, (x, y, right, y), STEEL_DK)
            fill(img, (x, y, x + 1, y), STEEL_LT)
    fill(img, (0, 12, 15, 14), GRAPHITE)
    fill(img, (1, 13, 8, 13), band)
    fill(img, (11, 13, 13, 13), (117, 255, 137) if charged else (32, 48, 46))
    fill(img, (2, 1, 13, 1), COPPER)
    rivets(img, 1)
    return img


def terminals(mv):
    img = plain_steel(IRON, 24)
    for x in (4, 11):
        circle(img, x, 7, 0, 3.5, GRAPHITE_DK)
        circle(img, x, 7, 0, 2.7, (204, 71, 54) if x == 4 else (102, 122, 139))
        fill(img, (x - 1, 6, x + 1, 8), COPPER)
        bevel(img, (x - 1, 6, x + 1, 8), 42, -43)
        fill(img, (x - 1, 12, x + 1, 12), CERAMIC)
    fill(img, (4, 11, 4, 13), CERAMIC)
    fill(img, (4, 2, 11, 2), MV_C if mv else LV_C)
    rivets(img)
    return img


def thermoelectric():
    # 温差片夹在铜制集热器和铝制散热片之间。热源可以贴任意一面。
    side = plain_steel(GRAPHITE, 26)
    for x in range(1, 15, 3):
        fill(side, (x, 1, x + 1, 5), STEEL_DK)
        fill(side, (x, 1, x, 5), (176, 197, 209))
    for y, color in [(6, STEEL), (7, CERAMIC), (10, CERAMIC), (11, COPPER), (12, (122, 65, 42))]:
        fill(side, (1, y, 14, y), color)
    for x in range(1, 15, 2):
        fill(side, (x, 8, x, 9), (76, 166, 193) if x % 4 == 1 else (230, 112, 49))
    fill(side, (0, 13, 15, 14), (157, 85, 54))
    rivets(side)
    lid = plain_steel(GRAPHITE_DK, 27)
    for x in range(1, 15, 3):
        fill(lid, (x, 0, x + 1, 15), STEEL_DK)
        fill(lid, (x, 0, x, 15), (176, 197, 209))
    return side, lid

def chunk_loader(active, top=False):
    # 面板上的九格对应保活的 3×3 区块，中间一格是本机。
    img = plain_steel((65, 90, 94), 28)
    fill(img, (1, 1, 14, 14), (24, 43, 51))
    groove(img, (1, 1, 14, 14))
    if top:
        for x in (2, 6, 10):
            for y in (2, 6, 10):
                col = (59, 178, 152) if active else (60, 92, 92)
                if x == y == 6:
                    col = (161, 255, 208) if active else (98, 133, 126)
                fill(img, (x, y, x + 2, y + 2), col)
                bevel(img, (x, y, x + 2, y + 2), 16, -29)
    else:
        for y, w in ((2, 2), (3, 4), (4, 6), (5, 8), (6, 10), (7, 8), (8, 6), (9, 4), (10, 2)):
            col = (44, 136, 121) if active else (53, 76, 80)
            fill(img, (8 - w // 2, y, 7 + w // 2, y), col)
        for y in (6, 9, 12):
            for x in range(3, 13):
                step = min(x - 3, 12 - x) // 2
                plot(img, [(x, y - 1 + step)], (119, 246, 186) if active else (96, 134, 132))
        fill(img, (7, 4, 8, 5), (216, 255, 228) if active else STEEL)
    rivets(img)
    return img


def builder():
    # 黄黑门架吊着一块砌块，上盖是放样网格。它从邻接库存取料，没有指定的输入面。
    ochre = (191, 123, 40)
    side = plain_steel(ochre, 29)
    fill(side, (2, 2, 13, 13), (42, 49, 55))
    groove(side, (1, 1, 14, 14))
    fill(side, (3, 3, 12, 3), STEEL)
    fill(side, (5, 2, 10, 4), (228, 160, 46))
    bevel(side, (5, 2, 10, 4), 46, -53)
    fill(side, (7, 5, 8, 7), STEEL_DK)
    fill(side, (4, 7, 11, 7), STEEL_LT)
    for x in (4, 11):
        fill(side, (x, 8, x, 10), (236, 178, 62))
    fill(side, (5, 8, 10, 11), (156, 171, 181))
    bevel(side, (5, 8, 10, 11), 48, -45)
    for x in (1, 5, 9, 13):
        plot(side, [(x, 13), (x + 1, 13), (x - 1, 14), (x, 14)], GRAPHITE_DK)
    rivets(side)
    top = plain_steel(ochre, 30)
    fill(top, (2, 2, 13, 13), (37, 72, 100))
    for n in (3, 6, 9, 12):
        fill(top, (3, n, 12, n), (66, 112, 141))
        fill(top, (n, 3, n, 12), (66, 112, 141))
    mark(top, 4, 4, ["XXXXXXXX", "X......X", "X......X", "X..XXXXX", "X..X....", "X..X....", "X..X....", "XXXX...."],
         {"X": (179, 221, 228)})
    rivets(top)
    return side, top


def apply(w):
    emit_cube(w, "industrial_led_lamp", led(False), state="lit", on=led(True))
    for name, heater in (("electric_heater", electric), ("combustion_heater", combustion)):
        emit_cube(w, name, heater(False), heater_lid(heater is electric), state="lit", on=heater(True))
    for mv, grade in ((False, "lv"), (True, "mv")):
        emit_cube(w, grade + "_supercapacitor", capacitor(mv, False), terminals(mv),
                  state="powered", on=capacitor(mv, True))
    emit_cube(w, "thermoelectric_generator", *thermoelectric())
    emit_cube(w, "chunk_loader", chunk_loader(False), chunk_loader(False, True), state="powered",
              on=chunk_loader(True), on_top=chunk_loader(True, True))
    emit_cube(w, "auto_builder", *builder())
