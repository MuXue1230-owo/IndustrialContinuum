"""环境、洁净室和多方块附件。模型的坐标、UV 都以 1/16 格为单位。"""

from art_utilities import BLACK, CERAMIC, IRON, emit_cube, mark, rivets
from mi_style import (
    GRAPHITE, GRAPHITE_DK, STEEL, STEEL_DK, STEEL_LT,
    bevel, brushed, circle, el, fill, groove, new, plain_steel, plot, rot4, tint,
)

WHITE = (219, 226, 229)
ENAMEL = (164, 180, 191)
RED = (182, 61, 42)


def stack_side(active):
    img = plain_steel((90, 83, 74), 39)
    for y, base in [(1, (76, 67, 62)), (5, (175, 62, 48)), (9, (198, 183, 159))]:
        for x in (1, 8):
            brushed(img, (x, y, x + 6, y + 3), base, y + x, var=5)
            bevel(img, (x, y, x + 6, y + 3), 12, -16)
    for y in (0, 13):
        fill(img, (0, y, 15, y + 2), IRON)
        bevel(img, (0, y, 15, y + 2))
        plot(img, [(2, y + 1), (13, y + 1)], STEEL_LT)
    fill(img, (5, 10, 10, 14), GRAPHITE_DK)
    bevel(img, (5, 10, 10, 14), 29, -14)
    fill(img, (7, 11, 8, 13), (255, 173, 50) if active else BLACK)
    return img


def chimney(w):
    # 排烟口凹入四格像素，底面封口。内外壁各自只提交可见面，避免共面闪烁。
    cap = plain_steel((119, 112, 105), 42)
    groove(cap, (2, 2, 13, 13))
    rivets(cap)
    neck = plain_steel((24, 21, 20), 43)
    for y in range(4):
        brushed(neck, (0, 3 - y, 15, 3 - y), tint((23, 21, 24), y * 13), 70 + y)
    tex = {"side": w.tex("chimney", stack_side(False)), "cap": w.tex("chimney_cap", cap),
           "soot": w.tex("chimney_soot", neck), "base": "mi:block/machine_casing"}
    model = [
        el((0, 0, 0), (16, 12, 16), "side", over={"up": "soot", "down": "base"}),
        el((0, 12, 0), (16, 16, 3), "side", faces=("north", "east", "west", "up", "south"),
           over={"up": "cap", "south": "soot"}),
        el((0, 12, 13), (16, 16, 16), "side", faces=("south", "east", "west", "up", "north"),
           over={"up": "cap", "north": "soot"}),
        el((0, 12, 3), (3, 16, 13), "side", faces=("west", "up", "east"),
           over={"up": "cap", "east": "soot"}),
        el((13, 12, 3), (16, 16, 13), "side", faces=("east", "up", "west"),
           over={"up": "cap", "west": "soot"}),
    ]
    ref = "mi:block/chimney"
    w.block("chimney", tex, model, states={"variants": {
        "powered=false": {"model": ref}, "powered=true": {"model": ref + "_on"}}})
    w.json("models/block/chimney_on.json", {
        "parent": ref, "textures": {"side": w.tex("chimney_on", stack_side(True)),
                                   "particle": "mi:block/chimney_on"}})


def outfall(flowing):
    img = plain_steel((85, 104, 115), 44)
    for radius, col in [(7.5, GRAPHITE_DK), (6.6, (137, 156, 163)), (5.5, IRON), (4.6, BLACK)]:
        circle(img, 7.5, 7.5, 0, radius, col)
    for x in (3, 7, 11):
        y = 3 if x == 7 else 5
        fill(img, (x, y, x + 1, 15 - y), GRAPHITE)
        fill(img, (x, y, x, 15 - y), STEEL_DK)
    for y, x in ((10, 4), (11, 5), (12, 6)):
        fill(img, (x, y, 15 - x, y), (41, 80, 94))
    if flowing:
        mark(img, 3, 8, ["...ab...a.", "bbacaabacb", "abbbcbabba", ".ababbaba.",
                         "..bacbab..", "..bbabba..", "..abbbab..", "..aabaab.."],
             {"a": (38, 96, 139), "b": (62, 163, 192), "c": (168, 225, 223)})
    rivets(img)
    return img


def drain_lid():
    img = plain_steel((100, 122, 131), 45)
    fill(img, (2, 2, 13, 13), (30, 49, 57))
    groove(img, (1, 1, 14, 14))
    for x in (3, 6, 9, 12):
        fill(img, (x, 2, x + 1, 13), (74, 91, 102))
        fill(img, (x, 2, x, 13), STEEL)
    fill(img, (2, 7, 13, 8), (96, 116, 127))
    fill(img, (2, 7, 13, 7), STEEL_LT)
    rivets(img)
    return img


def intake_screen():
    # 格栅连续铺满取水设施的 3×3 背面，底色和框架保留海晶石的蓝绿色。
    img = plain_steel((63, 135, 134), 46)
    brushed(img, (1, 1, 14, 14), (23, 56, 67), 47, 5)
    for y in (3, 7, 11):
        fill(img, (1, y, 14, y), (52, 99, 108))
    for x in (1, 4, 7, 10, 13):
        fill(img, (x, 1, x + 1, 14), (41, 106, 110))
        brushed(img, (x, 1, x, 14), (106, 182, 168), x, 13)
    for y in (0, 13):
        brushed(img, (0, y, 15, y + 2), (66, 142, 135), y, 7)
        bevel(img, (0, y, 15, y + 2), 36, -36)
        plot(img, [(2, y + 1), (13, y + 1)], (183, 226, 202))
    return img

def relief_valve(top):
    img = plain_steel(STEEL_DK, 48)
    if top:
        circle(img, 7.5, 7.5, 0, 7.5, GRAPHITE_DK)
        circle(img, 7.5, 7.5, 4.5, 6.5, RED)
        for y in (7, 8):
            fill(img, (2, y, 13, y), RED)
            fill(img, (y, 2, y, 13), RED)
        circle(img, 7.5, 7.5, 0, 2.4, CERAMIC)
        fill(img, (7, 7, 8, 8), GRAPHITE)
    else:
        fill(img, (3, 2, 12, 13), GRAPHITE_DK)
        groove(img, (2, 1, 13, 14))
        fill(img, (7, 2, 8, 12), STEEL_LT)
        for y in (4, 7, 10):
            for x in range(5, 11):
                plot(img, [(x, y - (x - 5) // 3)], (230, 159, 80))
                plot(img, [(x, y + 1 - (x - 5) // 3)], (135, 82, 50))
        for y in (1, 12):
            fill(img, (4, y, 11, y + 2), RED)
            bevel(img, (4, y, 11, y + 2), 45, -35)
        fill(img, (0, 6, 2, 9), RED)
        fill(img, (13, 6, 15, 9), RED)
    rivets(img)
    return img


def clean_panel():
    # 墙板大面积连续铺设，外缘只留一道窄压缝。
    img = plain_steel(WHITE, 50)
    bevel(img, (1, 1, 14, 14), 13, -13)
    for x in (2, 13):
        plot(img, [(x, 2), (x, 13)], (189, 201, 209))
    return img


def clean_screen(ready):
    img = clean_panel()
    fill(img, (1, 2, 14, 13), (57, 77, 85))
    groove(img, (1, 2, 14, 13))
    fill(img, (2, 3, 13, 10), (21, 43, 51))
    # 扇叶和通风栅指向室内。powered 只在真正得到洁净度加成时点亮。
    mark(img, 3, 3, [".xx....", "..xx..x", "...x.xx", "..xOxx.", ".xx.x..", ".x..xx.", ".....xx"],
         {"x": (94, 224, 205) if ready else (91, 124, 132), "O": WHITE})
    for y in (4, 6, 8):
        fill(img, (11, y, 12, y), (125, 244, 178) if ready else (53, 75, 79))
    fill(img, (2, 12, 8, 12), GRAPHITE_DK)
    fill(img, (10, 11, 12, 12), (96, 236, 146) if ready else (146, 91, 42))
    return img


def window():
    # cutout 材质需要真正透明的窗芯；低但非零的 alpha 在某些渲染路径下会变成整块实色。
    img = new()
    for y, col in ((0, (240, 244, 243)), (15, ENAMEL)):
        fill(img, (0, y, 15, y), col)
    for x, col in ((0, WHITE), (15, (190, 202, 213))):
        fill(img, (x, 1, x, 14), col)
    for x in (1, 14):
        plot(img, [(x, 1), (x, 14)], (158, 171, 184))
    for x, y, n in ((3, 6, 3), (5, 7, 2), (10, 12, 3)):
        plot(img, [(x + k, y - k) for k in range(n)], (205, 232, 238))
    return img


def cleanroom(w):
    w.tex("clean_glass", window())
    emit_cube(w, "clean_wall", clean_panel())
    body = clean_panel()
    for y in (5, 7, 9):
        fill(body, (4, y, 11, y), ENAMEL)
        fill(body, (4, y + 1, 11, y + 1), (239, 243, 244))
    name = "cleanroom_controller"
    ref = "mi:block/" + name
    w.json(f"models/block/{name}.json", {
        "parent": "minecraft:block/orientable",
        "textures": {"front": w.tex(name + "_front", clean_screen(False)), "top": "mi:block/clean_wall",
                     "side": w.tex(name, body)}})
    w.json(f"models/block/{name}_on.json", {
        "parent": ref, "textures": {"front": w.tex(name + "_front_on", clean_screen(True))}})
    variants = {direction + ",powered=" + power: rotation
                for power, suffix in (("false", ""), ("true", "_on"))
                for direction, rotation in rot4(ref + suffix).items()}
    w.json(f"blockstates/{name}.json", {"variants": variants})
    w.json(f"models/item/{name}.json", {"parent": ref})


def salvage():
    # 旧存档中仍须醒目。品红封签与警示三角标识待拆回收，保留原来的掉落行为。
    img = plain_steel((94, 78, 94), 51)
    fill(img, (1, 1, 14, 14), (46, 39, 53))
    for y in (1, 13):
        for x in range(1, 15):
            for dy in (0, 1):
                if (x + dy) % 6 < 3:
                    plot(img, [(x, y + dy)], (191, 78, 164))
    mark(img, 2, 3, [".....xx.....", "....xxxx....", "....x..x....", "...xx..xx...", "...xx..xx...",
                    "..xxx..xxx..", "..xxxxxxxx..", ".xxxx..xxxx.", "xxxxxxxxxxxx"], {"x": (241, 183, 66)})
    return img


def apply(w):
    chimney(w)
    emit_cube(w, "outfall", outfall(False), drain_lid(), state="powered", on=outfall(True))
    emit_cube(w, "intake_screen", intake_screen())
    emit_cube(w, "safety_valve", relief_valve(False), relief_valve(True))
    cleanroom(w)
    emit_cube(w, "legacy_placeholder", salvage())
