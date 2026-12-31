"""仪表和射频天线。仪表没有朝向，四面同样可读；天线的波束指向模型北面。"""

from art_utilities import BLACK, CERAMIC, IRON, mark, rivets
from mi_style import (
    COPPER, GRAPHITE, GRAPHITE_DK, STEEL, STEEL_DK, STEEL_LT, WHITE,
    bevel, circle, el, fill, groove, plain_steel, plot, rot6, tint,
)

MINT = (87, 190, 142)
ICE = (106, 213, 222)
BLUE = (54, 109, 158)
PANEL = (198, 205, 209)
SIDES = ("north", "east", "south", "west")


def housing(base, accent):
    img = plain_steel(base, 56)
    for y in (1, 13):
        fill(img, (0, y, 15, y + 1), tint(accent, -26))
        fill(img, (0, y, 15, y), accent)
    return img


def sampler():
    # 气、水、土三种取样通道，颜色表示介质，不伪造污染量或风向。
    img = plain_steel((61, 102, 85), 57)
    fill(img, (2, 6, 13, 12), (27, 47, 45))
    groove(img, (2, 6, 13, 12))
    for x, color in ((4, (167, 216, 219)), (7, (56, 155, 230)), (10, (197, 139, 83))):
        fill(img, (x, 8, x + 1, 10), color)
        fill(img, (x, 8, x, 9), tint(color, 35))
        fill(img, (x, 7, x + 1, 7), STEEL)
        fill(img, (x, 11, x + 1, 11), tint(color, -66))
    return img


def roof(base):
    img = plain_steel(base, 58)
    for y in (3, 5, 10, 12):
        fill(img, (4, y, 11, y), tint(base, -77))
        fill(img, (4, y + 1, 11, y + 1), tint(base, 20))
    rivets(img)
    return img


def environment(w):
    # 百叶式防雨罩。相邻薄片相距一格像素，内芯封住四面，禁止从正面看到背面贴图。
    tex = {"case": w.tex("environment_monitor", sampler()),
           "foot": w.tex("environment_monitor_skirt", housing(IRON, MINT)),
           "lid": w.tex("environment_monitor_lid", roof(PANEL)),
           "louver": w.tex("environment_monitor_slats", plain_steel(PANEL, 59)),
           "inlet": w.tex("environment_monitor_inlet", plain_steel(GRAPHITE_DK, 60))}
    parts = [
        el((0, 0, 0), (16, 3, 16), "foot"),
        el((1, 3, 1), (15, 10, 15), "case", faces=SIDES),
        el((0, 14, 0), (16, 16, 16), "louver", over={"up": "lid", "down": "inlet"}),
    ]
    for y in (10, 12):
        faces = (*SIDES, "up") if y == 10 else (*SIDES, "up", "down")
        parts.append(el((1, y, 1), (15, y + 1, 15), "louver", faces=faces))
        parts.append(el((3, y + 1, 3), (13, y + 2, 13), "inlet", faces=SIDES))
    w.block("environment_monitor", tex, parts)


def phasor():
    img = plain_steel((58, 91, 113), 61)
    fill(img, (1, 4, 14, 12), (15, 35, 49))
    groove(img, (1, 4, 14, 12))
    # 参考轴与相量箭头作为面板图标。真正的 PHASE 读数来自右键界面或 PLC。
    fill(img, (3, 8, 12, 8), (45, 87, 104))
    fill(img, (7, 5, 7, 11), (45, 87, 104))
    plot(img, [(7, 8), (8, 8), (9, 7), (10, 6), (11, 5), (9, 5), (10, 5), (11, 6), (11, 7)], ICE)
    plot(img, [(4, 6), (5, 7), (6, 7), (7, 8), (6, 9), (5, 10), (4, 10)], (250, 177, 65))
    plot(img, [(7, 8)], WHITE)
    return img


def feeder(w):
    panel = plain_steel(GRAPHITE_DK, 193)
    for x, phase in [(3, (228, 164, 63)), (7, MINT), (11, (199, 73, 55))]:
        fill(panel, (x, 2, x + 1, 4), phase)
        fill(panel, (x, 5, x + 1, 7), tint(phase, -40))
        fill(panel, (x, 8, x + 1, 9), STEEL_LT)
    fill(panel, (3, 11, 12, 12), BLACK)
    fill(panel, (3, 11, 9, 11), ICE)
    tex = {"case": w.tex("feeder_panel", housing(STEEL, BLUE)),
           "lid": w.tex("feeder_panel_lid", roof(GRAPHITE)),
           "meter": w.tex("feeder_panel_meters", panel),
           "trim": w.tex("feeder_panel_trim", plain_steel(GRAPHITE_DK, 194)),
           "red": w.tex("feeder_panel_lever", plain_steel((183, 64, 46), 195))}
    parts = [
        el((1, 0, 1), (15, 2, 15), "trim"),
        el((1, 2, 2), (15, 15, 14), "case", faces=SIDES),
        el((0, 15, 1), (16, 16, 15), "trim", over={"up": "lid"}),
        el((3, 6, 1), (13, 14, 2), "trim", over={"north": "meter"}),
        el((11, 3, 0), (13, 6, 2), "red"),
    ]
    w.block("feeder_panel", tex, parts)


def pmu(w):
    tex = {"case": w.tex("phasor_measurement_unit", phasor()),
           "skirt": w.tex("phasor_measurement_unit_skirt", housing(GRAPHITE, BLUE)),
           "cover": w.tex("phasor_measurement_unit_lid", roof(STEEL_DK)),
           "terminal": w.tex("phasor_measurement_unit_terminal", plain_steel(COPPER, 62)),
           "ceramic": w.tex("phasor_measurement_unit_ceramic", plain_steel(CERAMIC, 63))}
    parts = [
        el((0, 0, 0), (16, 3, 16), "skirt"),
        el((1, 3, 1), (15, 13, 15), "case", faces=SIDES),
        el((0, 13, 0), (16, 14, 16), "skirt", over={"up": "cover"}),
    ]
    for x in (2, 7, 12):
        parts.append(el((x - 1, 14, 6), (x + 3, 15, 10), "ceramic", faces=(*SIDES, "up")))
        parts.append(el((x, 15, 7), (x + 2, 16, 9), "terminal", faces=(*SIDES, "up")))
    w.block("phasor_measurement_unit", tex, parts)


def reflector():
    # 内圈比外圈低一级；保留左上高光，让碟面与中心突出的馈源有明显的明暗差。
    img = plain_steel(PANEL, 64)
    for r, col in ((7.6, (212, 218, 222)), (6.4, (98, 116, 133)), (5.5, (143, 164, 178)),
                   (4.5, (186, 201, 209)), (2.8, (89, 109, 123))):
        circle(img, 7.5, 7.5, 0, r, col)
    for x, y in ((3, 4), (4, 3), (5, 2), (6, 2), (7, 2), (2, 5), (2, 6), (2, 7)):
        plot(img, [(x, y)], WHITE)
    return img


def array_panel():
    img = plain_steel(IRON, 65)
    for x in (1, 8):
        for y in (1, 8):
            fill(img, (x, y, x + 6, y + 6), (183, 220, 223))
            bevel(img, (x, y, x + 6, y + 6), 31, -78)
            for dx in (1, 4):
                for dy in (1, 4):
                    fill(img, (x + dx, y + dy, x + dx + 1, y + dy + 1), (42, 109, 117))
                    plot(img, [(x + dx, y + dy)], (89, 165, 178))
    return img


def rear_socket():
    img = plain_steel(STEEL_DK, 66)
    fill(img, (4, 4, 11, 11), BLACK)
    bevel(img, (3, 3, 12, 12))
    fill(img, (6, 5, 9, 5), COPPER)
    fill(img, (6, 10, 9, 10), ICE)
    return img


def antenna(w, fast):
    name = "fast_wireless_bridge" if fast else "microwave_relay"
    tex = {"case": w.tex(name, plain_steel((65, 98, 113) if fast else (118, 128, 144), 67)),
           "face": w.tex(name + "_front", array_panel() if fast else reflector()),
           "socket": "mi:block/microwave_relay_socket", "band": "mi:block/antenna_cyan" if fast else "mi:block/antenna_copper",
           "rim": "mi:block/antenna_rim"}
    parts = [
        el((1, 1, 14), (15, 15, 16), "case", over={"south": "socket"}),
        el((3, 3, 12), (13, 13, 14), "band", faces=("west", "east", "up", "down")),
        el((2, 2, 9), (14, 14, 12), "case", faces=("south", "west", "east", "up", "down")),
    ]
    if fast:
        # 四片平板阵列，青色防护包角与铜色普通中继区分。
        parts.append(el((0, 0, 6), (16, 16, 9), "rim", over={"south": "case"}))
        parts.append(el((1, 1, 4), (15, 15, 6), "case", over={"north": "face"},
                        faces=("north", "up", "down", "west", "east")))
        for x in (0, 13):
            for y in (0, 13):
                parts.append(el((x, y, 3), (x + 3, y + 3, 4), "band"))
    else:
        # 正面中央的铜馈源、反射板和八段台阶形外缘。外侧不会伸到相邻方块里。
        parts.append(el((2, 2, 6), (14, 14, 9), "rim", over={"north": "face"},
                        faces=("north", "up", "down", "west", "east")))
        for lo, hi, side in [
                ((4, 14, 4), (12, 16, 8), "down"), ((4, 0, 4), (12, 2, 8), "up"),
                ((0, 4, 4), (2, 12, 8), "east"), ((14, 4, 4), (16, 12, 8), "west")]:
            parts.append(el(lo, hi, "rim", over={"north": "face", side: "case"}))
        for x in (2, 12):
            for y in (2, 12):
                parts.append(el((x, y, 4), (x + 2, y + 2, 6), "rim", over={"north": "face"}))
        parts.extend([
            el((7, 7, 2), (9, 9, 6), "case", faces=("up", "down", "east", "west")),
            el((6, 6, 0), (10, 10, 2), "band"),
        ])
    w.block(name, tex, parts, states={"variants": rot6("mi:block/" + name)})


def compressor_dial():
    # 南侧曲轴箱上的机械压力表。红弧标出量程末端，不表示实时压力。
    img = plain_steel(IRON, 73)
    for radius, color in ((7.5, BLACK), (6.7, STEEL_LT), (5.9, CERAMIC)):
        circle(img, 7.5, 7.5, 0, radius, color)
    plot(img, [(3, 9), (3, 7), (4, 5), (5, 4), (7, 3), (8, 3)], GRAPHITE_DK)
    plot(img, [(10, 4), (11, 5), (12, 6), (12, 7), (12, 9)], (199, 62, 38))
    plot(img, [(5, 6), (6, 7), (7, 8), (8, 9), (9, 10)], BLACK)
    fill(img, (7, 8, 8, 9), GRAPHITE_DK)
    return img


def controls():
    # 小型机床共用的小面板，用色块区分显示窗与按钮。
    img = plain_steel(STEEL_DK, 71)
    groove(img, (2, 2, 13, 8))
    fill(img, (3, 3, 12, 7), BLACK)
    fill(img, (4, 6, 11, 6), (29, 74, 62))
    for x, y in ((4, 5), (6, 4), (8, 4), (10, 5)):
        fill(img, (x, y, x, 6), MINT)
    for x, color in ((2, (229, 74, 55)), (7, STEEL_LT), (11, (236, 165, 60))):
        fill(img, (x, 10, x + 2, 13), GRAPHITE_DK)
        fill(img, (x, 10, x + 2, 12), color)
        plot(img, [(x, 10), (x + 1, 10)], tint(color, 38))
    return img


def service_hatch():
    img = plain_steel(GRAPHITE, 72)
    bevel(img, (1, 1, 14, 14))
    for y in (1, 13):
        for x in (1, 5, 9, 13):
            fill(img, (x, y, x + 1, y + 1), (208, 128, 44))
    mark(img, 3, 3, (
        "......WW..",
        ".....WW...",
        ".....WW..W",
        ".....WWWWW",
        "....WWWWWs",
        "...WWs.ss.",
        ".WWWs.....",
        "WWWW......",
        "W.Ws......",
        "WWs.......",
    ), {"W": WHITE, "s": STEEL_LT})
    return img


def apply(w):
    w.tex("gas_compressor_front", compressor_dial())
    w.tex("machine_tool_panel", controls())
    w.tex("maintenance_port_conn", service_hatch())
    environment(w)
    pmu(w)
    feeder(w)
    w.tex("microwave_relay_socket", rear_socket())
    w.tex("antenna_rim", plain_steel(PANEL, 68))
    w.tex("antenna_copper", plain_steel(COPPER, 69))
    w.tex("antenna_cyan", plain_steel(ICE, 70))
    antenna(w, False)
    antenna(w, True)
