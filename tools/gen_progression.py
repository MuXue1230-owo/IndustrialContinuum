"""进度、战利品（难度曲线规格 4.7 / 阶段 5）：原版进度当手册里程碑，原版宝箱只新增不覆盖。

- 进度：7 个时代根节点（T0–T6），触发器只用「物品进入物品栏」和 mi:structure_formed（结构成型），不给奖励、不锁内容。
  写 data/mi/advancement/<时代>/<节点>.json、语言 advancements.mi.<时代>.<节点>.title / .description，
  以及手册 manual.md / manual.en.md 里 milestones 标记之间的里程碑列表（一处数据两种显示）。
- 战利品：NeoForge 全局战利品修饰器 neoforge:add_table，只往原版宝箱里追加一张 MI 的小表。
"""
import argparse
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import add_lang  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "mi-machines", "src", "main", "resources")
DATA = os.path.join(RES, "data")
STRUCTURES = os.path.join(DATA, "mi", "mi", "structure")


CHECK = False
STALE = []


def output(path, text):
    if os.path.isfile(path):
        with open(path, encoding="utf-8") as f:
            if f.read() == text:
                return
    if CHECK:
        STALE.append(os.path.relpath(path, ROOT))
        return
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def write(path, data):
    output(path, json.dumps(data, ensure_ascii=False, indent=2) + "\n")


def has(kind, x):
    """物品（mi:xxx / #标签 / minecraft:xxx）或结构 id 存在。"""
    if kind == "structure":
        return os.path.exists(os.path.join(STRUCTURES, x.split(":")[1] + ".json"))
    if x.startswith("#") or x.startswith("minecraft:"):
        return True
    name = x.split(":")[1]
    for mod in os.listdir(ROOT):
        if os.path.exists(os.path.join(ROOT, mod, "src", "main", "resources", "assets", "mi", "models", "item", name + ".json")):
            return True
    return False


# 时代 → (根节点, [节点])。节点：(id, 图标, 触发, 目标, 英文标题, 中文标题, 英文说明, 中文说明[, 框])
# 触发：item = 物品进入物品栏（物品 id 或 #标签）；structure = 结构成型
ERAS = {
    "t0": ("root", "mi:hand_crusher", "minecraft:textures/block/bricks.png", [
        ("root", "mi:hand_crusher", "item", ["mi:hand_crusher", "mi:brick_furnace_controller", "mi:coke_oven_bricks"],
         "Industrial Continuum: Before Power", "Industrial Continuum：通电之前",
         "Get a hand crusher, a brick furnace controller or coke oven bricks. Set aside clay and coal.", "取得手摇破碎台、砖砌熔炉控制器或焦炉砖，留足黏土和煤炭。"),
        ("hand_crush", "mi:crushed_iron_ore", "item", ["mi:crushed_iron_ore"],
         "Crank It", "摇起来", "Get crushed iron ore. Crank the hand crusher eight times with an empty hand.", "取得碎铁矿。在手摇破碎台放入粗铁，空手转八次。"),
        ("brick_furnace", "mi:brick_furnace_controller", "structure", "mi:brick_furnace",
         "Brick by Brick", "一砖一瓦", "Form a brick furnace. Add coal first and check that the empty furnace warms up.", "搭成砖砌熔炉。只放煤炭，先观察空炉升温。"),
        ("coke_oven", "mi:coke_oven_controller", "structure", "mi:coke_oven",
         "Dry Distillation", "干馏", "Form a coke oven. Leave separate outlets for tar and gas.", "搭成焦炉。为煤焦油和煤气各留一个出口。"),
        ("coke", "mi:coke", "item", ["mi:coke"], "Better Than Coal", "比煤更好", "Get coke. Keep extra for warming the blast furnace.", "取得焦炭，给高炉预热多留一些。"),
    ]),
    "t1": ("root", "mi:blast_furnace_controller", "minecraft:textures/block/smooth_stone.png", [
        ("root", "mi:blast_furnace_controller", "item", ["mi:blast_furnace_controller", "mi:small_boiler_controller"],
         "Iron and Steam", "钢铁与蒸汽", "Get a blast furnace or boiler controller. Both can run on solid fuel.", "取得高炉或小型燃煤锅炉控制器，先用固体燃料起步。"),
        ("blast_furnace", "mi:blast_furnace_controller", "structure", "mi:blast_furnace",
         "Hot Metal", "铁水", "Form a blast furnace. For the first heat, add raw iron, coke and limestone.", "搭成高炉。首炉投粗铁、焦炭和石灰石。", "goal"),
        ("steam_turbine", "mi:steam_turbine_controller", "structure", "mi:steam_turbine",
         "Let There Be Power", "通电了", "Form a steam turbine. Use iron rotors until you can make steel.", "搭成汽轮发电机组。炼出钢以前可以先装铁转子。", "goal"),
        ("steam_engine", "mi:steam_engine_controller", "structure", "mi:steam_engine",
         "Full Steam Ahead", "蒸汽动力", "Form a steam engine. Run low-pressure steam to the inlet and pipe away condensate.", "搭成小型蒸汽机。接入低压蒸汽，引出冷凝水。"),
        ("substation", "mi:substation_controller", "structure", "mi:substation",
         "Step Down", "降压", "Form a substation. Put a breaker on the LV output.", "搭成变电站。低压出线先接断路器。"),
        ("flotation", "mi:flotation_plant_controller", "structure", "mi:flotation_plant",
         "Froth", "泡沫", "Form a flotation plant. Try pine oil before you have other reagents.", "搭成磨矿浮选机组，早期可用松油作药剂。"),
    ]),
    "t2": ("root", "mi:converter_controller", "minecraft:textures/block/iron_block.png", [
        ("root", "mi:converter_controller", "item", ["#c:ingots/steel"],
         "The Steel Age", "钢铁时代", "Get a steel ingot. You can now upgrade the turbine rotors.", "取得钢锭。接下来可以升级汽轮机转子。"),
        ("converter", "mi:converter_controller", "structure", "mi:converter",
         "Air and Iron", "送风吹炼", "Form a converter. Give the blower and pig iron their own inlets.", "搭成转炉，压缩空气和铁水分口进料。"),
        ("caster", "mi:caster_controller", "structure", "mi:caster",
         "Continuous", "连铸", "Form a continuous caster. Supply LV power and a separate cooling water inlet.", "搭成连铸机。接低压电，给冷却水留独立进液口。"),
        ("machining_center", "mi:machining_center_controller", "structure", "mi:machining_center",
         "Chips Fly", "铁屑纷飞", "Form a machining center. Check tool wear before starting a long job.", "搭成机加工中心。长批次开工前检查刀具磨损。"),
        ("copper_zinc", "mi:copper_zinc_plant_controller", "structure", "mi:copper_zinc_plant",
         "Nonferrous", "有色", "Form a copper-zinc plant. Leave a route to collect sulfur dioxide.", "搭成铜锌冶炼厂，留出二氧化硫收集管路。"),
        ("petrochemical", "mi:petrochemical_plant_controller", "structure", "mi:petrochemical_plant",
         "Crack It", "裂解", "Form a petrochemical plant. Give each fraction its own tank.", "搭成基础石化装置。为不同馏分分别备罐。"),
        ("aluminum", "mi:aluminum_smelter_controller", "item", ["#c:ingots/aluminum"],
         "Solid Electricity", "固态的电", "Get an aluminum ingot. Save scrap for the electric arc furnace.", "取得铝锭。废铝可以留给电弧炉回收。"),
    ]),
    "t3": ("root", "mi:rock_wool", "minecraft:textures/block/nether_bricks.png", [
        ("root", "mi:rock_wool", "item", ["mi:rock_wool"],
         "A Reason to Go to the Nether", "进入下界的理由", "Get rock wool. Look for basalt when planning insulation.", "取得岩棉。准备隔热材料时留心玄武岩。"),
        ("direct_reduction", "mi:direct_reduction_furnace_controller", "structure", "mi:direct_reduction_furnace",
         "No Coke Needed", "不用焦炭", "Form a direct reduction furnace. Buffer the reducing gas before starting.", "搭成直接还原竖炉，开炉前先储备还原气。"),
        ("hv_substation", "mi:hv_substation_controller", "structure", "mi:hv_substation",
         "High Voltage", "高压", "Form an HV substation. Check the rating at both cable ends.", "搭成高压变电站，核对两端电缆的额定电压。", "goal"),
    ]),
    "t4": ("root", "mi:silicon_wafer", "minecraft:textures/block/quartz_block_side.png", [
        ("root", "mi:silicon_wafer", "item", ["mi:silicon_wafer"],
         "Wafer Thin", "薄如晶圆", "Get a silicon wafer. Plan a clean room for the next step.", "取得硅晶圆。给下一步加工准备洁净室。"),
        ("crystal_puller", "mi:crystal_puller_controller", "structure", "mi:crystal_puller",
         "Grow a Crystal", "长一根晶体", "Form a crystal puller. Check the purity of your feedstock.", "搭成单晶炉，确认进料纯度。"),
        ("integrated_circuit", "mi:integrated_circuit", "item", ["mi:integrated_circuit"],
         "Chip Off the Old Block", "芯片", "Get an integrated circuit. Set one aside for a control board.", "取得集成电路，留一块制作控制板。", "goal"),
        ("battery_bank", "mi:battery_bank_controller", "structure", "mi:battery_bank",
         "Stored Away", "存起来", "Form a battery bank. Check the charge before starting large loads.", "搭成储能站。启动大负荷前先看电量。"),
        ("programmable_controller", "mi:programmable_controller", "item", ["mi:programmable_controller"],
         "Automate Everything", "全都自动化", "Get a PLC. Label a machine and read its data points before writing outputs.", "取得可编程控制器。给设备命名，先读数据点再写输出。"),
    ]),
    "t5": ("root", "mi:industrial_diamond", "minecraft:textures/block/diamond_block.png", [
        ("root", "mi:industrial_diamond", "item", ["mi:industrial_diamond"],
         "Pressure Makes Diamonds", "压力造钻石", "Get an industrial diamond. Reserve one for precision tooling.", "取得工业金刚石，给精密加工备一颗。"),
        ("cubic_press", "mi:cubic_press_controller", "structure", "mi:cubic_press",
         "Six Anvils", "六面顶", "Form a cubic press. Watch temperature while the press warms up.", "搭成六面顶压机，预热时观察温度。"),
        ("gas_turbine", "mi:gas_turbine_controller", "structure", "mi:gas_turbine",
         "Combined Cycle", "联合循环", "Form a gas turbine. Route its exhaust to a heat recovery boiler.", "搭成燃气轮机，把高温尾气引到余热锅炉。", "goal"),
        ("precision_casting", "mi:precision_casting_controller", "structure", "mi:precision_casting",
         "Single Crystal Blades", "精铸叶片", "Form a precision casting furnace. Prepare ceramic shells for the turbine blades.", "搭成精密铸造炉，为铸造叶片准备陶瓷型壳。"),
        ("reverse_engineering_lab", "mi:reverse_engineering_lab_controller", "structure", "mi:reverse_engineering_lab",
         "Failure Analysis", "失效分析", "Form a reverse engineering lab. Check cleanliness before sacrificing a sample.", "搭成逆向工程实验室。消耗样品前先看洁净度。"),
        ("technical_dossier", "mi:technical_dossier", "item", ["mi:technical_dossier"],
         "What Was It Made Of?", "它是怎么做的？", "Obtain a technical dossier. Keep the original when making copies.", "取得一份技术资料。复印时保留原件。", "challenge"),
    ]),
    "t6": ("root", "mi:factory_controller", "minecraft:textures/block/polished_blackstone.png", [
        ("root", "mi:factory_controller", "item", ["mi:factory_controller"],
         "Plant Manager", "厂长", "Get a factory controller. Choose a processor and matching ROM image.", "取得工厂中控，选择处理器和匹配的 ROM 镜像。"),
        ("telemetry_board", "mi:telemetry_board", "item", ["mi:telemetry_board"],
         "Control Room", "中控室", "Get a telemetry board. Connect it to the data network.", "取得遥测看板，接入数据网。"),
    ]),
}
# A parent is a line in the vanilla screen, never an additional criterion.
# Keep the old identifiers and the original c0, c1 ... requirements intact for existing worlds.
PARENTS = {
    "t0": {"brick_furnace": "hand_crush", "coke_oven": "first_steel_plan", "coke": "coke_oven"},
    "t1": {"steam_engine": "small_boiler", "steam_turbine": "small_boiler", "substation": "steam_turbine",
           "flotation": "jaw_crusher"},
    "t2": {"caster": "converter", "aluminum": "aluminum_smelter", "petrochemical": "oil_pump"},
    "t3": {}, "t4": {"integrated_circuit": "wafer_fab", "programmable_controller": "integrated_circuit"},
    "t5": {"technical_dossier": "reverse_engineering_lab", "gas_turbine": "precision_casting"},
    "t6": {"telemetry_board": "network_monitor"},
}


def step(era, parent, name, title, zh, tip, hint, *, item=False, goal=False):
    """One build or pickup. Tips explain the next physical hand-off on the line."""
    tid = "t" + str(era)
    kind = "item" if item else "structure"
    target = "mi:" + name
    icon = target if item else target + "_controller"
    ERAS[tid][3].append((name, icon, kind, target, title, zh, tip, hint, "goal" if goal else "task"))
    PARENTS[tid][name] = parent


step(0, "root", "prospector", "Pick a Site", "先看地下",
     "Get a prospector. Mark iron and limestone before you lay foundations.",
     "取得勘探仪，先标出铁矿和石灰石，再选厂址。", item=True)
step(0, "root", "first_steel_plan", "Room for a Furnace", "第一张厂图",
     "Get a First Steel Plan. Face a 16×16 pad and click its near left corner.",
     "取得首炉钢图纸，面朝 16×16 场地，右击近处左角的顶面。", item=True)
step(0, "hand_crush", "engineering_blueprint", "Layer by Layer", "逐层验收",
     "Get an engineering blueprint. Use it on a controller to project the missing blocks.",
     "取得工程蓝图，用它右击控制器，看看还缺哪些方块。", item=True)
step(0, "brick_furnace", "bronze_ingot", "Three to One", "三铜一锡",
     "Get a bronze ingot. Load three crushed copper and one crushed tin together.",
     "取得青铜锭。将三份碎铜矿和一份碎锡矿一起装进砖炉。", item=True)

step(1, "root", "small_boiler", "Water Before Coal", "先水后煤",
     "Form a small boiler. Fill its water inlet before adding fuel.",
     "搭成小型燃煤锅炉。先往进液口加水，再点炉。")
step(1, "steam_engine", "jaw_crusher", "Pass the Torque", "把摇柄换成轴",
     "Form a jaw crusher. Run a shaft from the steam engine to its drive port.",
     "搭成颚式破碎机，用传动轴接上蒸汽机。")
step(1, "flotation", "tailings_pond", "Clear Water Returns", "尾水回流",
     "Form a tailings pond. Allow room for both recovered water and settled solids.",
     "搭成尾矿库。给回水和沉淀物分别留出口。")
step(1, "small_boiler", "steam_hammer", "First Plates", "一锤成板",
     "Form a steam hammer. Feed it low-pressure steam and ingots.",
     "搭成蒸汽锤，接低压蒸汽，把金属锭锤成板。")
step(1, "blast_furnace", "hot_stove", "Heat the Blast", "回收炉顶煤气",
     "Form a hot blast stove. Send hot air to a furnace running iron concentrate.",
     "搭成热风炉，将热风送到使用铁精矿的高炉。")
step(1, "blast_furnace", "slag", "Second Use", "炉渣有去处",
     "Collect blast furnace slag. Crush it for cement.",
     "收取高炉炉渣。磨成矿渣粉再制水泥。", item=True)
step(1, "substation", "air_blower", "Feed the Converter", "送风入炉",
     "Get an air blower. Its outlet belongs next to a converter fluid inlet.",
     "取得鼓风机，贴着转炉的独立流体进料口放置。", item=True)

step(2, "converter", "steel_slag", "After the Blow", "吹炼之后",
     "Collect steel slag. Keep the converter outlet clear for the next heat.",
     "收取钢渣，给转炉下一炉留出空间。", item=True)
step(2, "caster", "flying_shear", "Cut to Length", "第一刀",
     "Form a flying shear. Touch its link inlet directly to the caster for ingots.",
     "搭成飞剪。连接入口贴住连铸机的连接出口，先剪出钢锭。", goal=True)
step(2, "caster", "rolling_stand", "Set the Roll Gap", "换一对轧辊",
     "Form a rolling stand. Fit the right roll before extending the casting line.",
     "搭成轧机机架，选好轧辊再接入连铸线。")
step(2, "rolling_stand", "coiler", "In Coils", "收成一卷",
     "Form a coiler. Finish a wire line with four grooved stands.",
     "搭成卷取机，接在四架孔型辊后收线。")
step(2, "root", "electric_arc_furnace", "Back into the Melt", "重返熔池",
     "Form an electric arc furnace. Leave access for electrode replacement.",
     "搭成电弧炉，预留更换电极的检修空间。")
step(2, "machining_center", "assembly_station", "A Good Fit", "从零件到整机",
     "Form an assembly station. Stage each part at the input before starting.",
     "搭成装配工位。开批前把所需零件备到进料口。")
step(2, "machining_center", "forge_press", "Die Work", "锻压成形",
     "Form a forging press. Use it for short runs of plate.",
     "搭成锻压机，用它小批量制板。")
step(2, "forge_press", "drawing_bench", "Draw It Out", "拉成细线",
     "Form a drawing bench for rods and wire.",
     "搭成拉拔机，用它加工棒材和线材。")
step(2, "forge_press", "heat_treatment_furnace", "Through the Quench", "淬火回火",
     "Form a heat treatment furnace. Check temperature and quench supply before loading parts.",
     "搭成热处理炉。装件前检查炉温和淬火介质。")
step(2, "copper_zinc", "acid_plant", "Capture the Gas", "烟气制酸",
     "Form an acid plant. Collect sulfur dioxide from the smelter.",
     "搭成制酸塔，收集冶炼厂排出的二氧化硫。")
step(2, "acid_plant", "electrolysis_plant", "At the Cathode", "阴极析出",
     "Form an electrolysis plant. Check the DC supply before running it.",
     "搭成电解车间，确认接入的是直流电。")
step(2, "copper_zinc", "alumina_refinery", "From Bauxite", "从铝土矿开始",
     "Form an alumina refinery. Reserve an outlet for the residue.",
     "搭成氧化铝精炼厂，给残渣留出料口。")
step(2, "alumina_refinery", "aluminum_smelter", "Hot Bath", "电解槽升温",
     "Form an aluminum potline. Budget extra power for the cold start.",
     "搭成铝电解槽系列。给冷启动预留电加热功率。")
step(2, "root", "oil_pump", "Above the Reservoir", "井口出油",
     "Form an oil pump above a surveyed deposit. Buffer the crude before refining.",
     "在探明的油藏上搭成抽油机，先把原油送进缓冲罐。")
step(2, "oil_pump", "fluid_tank", "Surge Capacity", "稳住来料",
     "Form a fluid tank. Add sections for more capacity.",
     "搭成流体储罐，增加中间段扩容。")
step(2, "petrochemical", "chemical_reactor", "Batch Chemistry", "分批反应",
     "Form a chemical reactor. Give each reagent its own inlet.",
     "搭成反应釜，给不同流体原料各留一个进料口。")

step(3, "root", "large_boiler", "A Different Pipe", "换根管子",
     "Form a large boiler. Route its high-pressure steam through steel pipe.",
     "搭成大型燃煤锅炉。高压蒸汽改走钢管。")
step(3, "large_boiler", "seawater_intake", "From the Coast", "向海取水",
     "Build a seawater intake. Keep the screens accessible for servicing.",
     "搭成大型海水取水口。为海晶格栅留出检修位置。")
step(3, "seawater_intake", "water_treatment_plant", "A Clean Supply", "处理来水",
     "Form a water treatment plant. Keep the feed separate from the treated stream.",
     "搭成水处理厂。原水与处理后的水分管输送。")
step(3, "large_boiler", "flue_gas_scrubber", "Wash the Exhaust", "洗去烟尘",
     "Form a scrubber. Supply limestone and water, and collect the gypsum.",
     "搭成烟气洗涤塔。接入石灰石和水，收集石膏。")
step(3, "hv_substation", "rectifier_station", "One Direction", "交流变直流",
     "Form a rectifier station. Connect the DC output to an electrolysis line.",
     "搭成整流站，直流侧接电解线。")
step(3, "rectifier_station", "dcdc_converter", "A DC Step", "直流变压",
     "Form a DC-DC converter. Check the voltage tier at each end.",
     "搭成 DC-DC 变换站，分别核对两端电压等级。")
step(3, "rectifier_station", "inverter_station", "Back to AC", "回到交流",
     "Form an inverter station. Match its AC output to the receiving bus.",
     "搭成逆变站，先确认交流出线与母线匹配。")
step(3, "inverter_station", "grid_forming_inverter", "Island Supply", "孤网起步",
     "Form a grid-forming inverter. Check the DC source before energizing the island.",
     "搭成构网型逆变站，孤网送电前先核对直流电源。")
step(3, "direct_reduction", "filter_press", "A Drier Cake", "压滤脱水",
     "Form a filter press. Give recovered water a return path.",
     "搭成压滤机，给滤出的水留一条回路。")
step(3, "filter_press", "solvent_extractor", "Two Liquid Phases", "分相萃取",
     "Form an extraction column. Separate the two outlet streams.",
     "搭成溶剂萃取塔，两路产物流分开引出。")
step(3, "solvent_extractor", "crystallizer", "From Solution to Zinc", "锌盐结晶",
     "Form a cooling crystallizer. Feed zinc solution and brine separately.",
     "搭成冷却结晶器。锌溶液和盐水分别进料。")
step(3, "root", "gas_liquid_separator", "Wet Gas", "气液分流",
     "Form a separator. Keep the gas line clear of the liquid return.",
     "搭成气液分离器。气相出口与回液管分开。")
step(3, "gas_liquid_separator", "air_separation_unit", "Three Gases", "空气的三条去路",
     "Form an air separation unit. Route nitrogen, oxygen and argon separately.",
     "搭成低温空分装置。给氮、氧、氩各留一条独立管路。")
step(3, "air_separation_unit", "continuous_reactor", "Keep It Flowing", "连续进料",
     "Form a continuous reactor. Feed nitrogen and hydrogen and watch all four stages fill.",
     "搭成连续反应器。送入氮气和氢气，观察四段依次进料。", goal=True)
step(3, "water_treatment_plant", "plate_heat_exchanger", "Two Loops", "隔板换热",
     "Get a plate heat exchanger. Keep hot and cold loops separate.",
     "取得板式换热器，分别接好冷热两路。", item=True)
step(3, "plate_heat_exchanger", "cooling_tower", "Reject Heat", "给回水降温",
     "Get a cooling tower. Check inlet and return temperatures under load.",
     "取得冷却塔，带载比较进水与回水温度。", item=True)

step(4, "root", "cleanroom_controller", "Keep the Air Clean", "隔开粉尘",
     "Get a cleanroom controller. Seal the room before checking cleanliness.",
     "取得洁净室控制器。先封好房间，再检查洁净度。", item=True)
step(4, "cleanroom_controller", "wafer_fab", "On the Wafer", "晶圆加工",
     "Form a wafer fab. Check room cleanliness and the purity of each chemical.",
     "搭成晶圆线，检查房间洁净度和药液纯度。")
step(4, "programmable_controller", "dot_matrix_display", "First Light", "第一束光",
     "Get a dot matrix display. Test monochrome output before reserving color memory.",
     "取得点阵显示器。先验证单色输出，再为彩色画面划出内存。", item=True)
step(4, "root", "hand_scope", "See a Pulse", "看见脉冲",
     "Get a handheld scope and probe a changing signal.",
     "取得便携示波器，接到变化的信号上看波形。", item=True)
step(4, "battery_bank", "maintenance_port", "Spares on Hand", "备件在手",
     "Get a maintenance port. Stock the matching parts before a wear limit is reached.",
     "取得维护口，在磨损到限前备好对应零件。", item=True)
step(4, "maintenance_port", "weigh_feeder", "Feed by Weight", "按量给料",
     "Get a weigh feeder. Calibrate it with the material you intend to feed.",
     "取得称重给料机。用实际要输送的物料校准。", item=True)
step(4, "weigh_feeder", "bucket_elevator", "Up a Floor", "垂直提升",
     "Get a bucket elevator. Leave access to the discharge at the top.",
     "取得斗式提升机，给顶部出料留出通道。", item=True)
step(4, "weigh_feeder", "bridge_crane", "Across the Bay", "横跨厂房",
     "Get a bridge crane. Align the rail and both loading points.",
     "取得桥式起重机，对齐轨道和两端装卸点。", item=True)
step(4, "bridge_crane", "molten_ladle", "Keep It Hot", "趁热转运",
     "Get a refractory ladle. Check the stand's heater before pouring.",
     "取得耐火钢包，浇注前确认包座保温。", item=True)

step(5, "gas_turbine", "heat_recovery_boiler", "A Second Turbine", "再带一台汽轮机",
     "Form a heat recovery boiler. Turn hot exhaust and water into high-pressure steam.",
     "搭成余热锅炉。用高温尾气加热来水，产出高压蒸汽。", goal=True)
step(5, "root", "mining_rig", "Over the Vein", "把矿井建在矿上",
     "Form a mining rig. Check the deposit and stock spare picks.",
     "搭成固定式采掘机组，核对矿床并备好截齿。")
step(5, "root", "flow_battery", "Energy in Tanks", "能量在罐中",
     "Form a flow battery. Keep its electrolyte circuits separate.",
     "搭成液流电池站，隔开两路电解液。")
step(5, "flow_battery", "ehv_substation", "Bulk Power", "大功率输电",
     "Form an EHV substation. Check the downstream cable tier before closing the breaker.",
     "搭成超高压变电站，合闸前核对下游电缆等级。")
step(5, "ehv_substation", "uhv_substation", "A Longer Reach", "远方的负荷",
     "Form a UHV substation. Measure voltage again at the receiving end.",
     "搭成特高压变电站，到受端再测一次电压。")
step(5, "ehv_substation", "hvdc_converter_station", "A DC Link", "直流走廊",
     "Form an HVDC converter station. Check the conversion direction on each shore.",
     "搭成直流换流站，核对线路两端的换流方向。")
step(5, "technical_dossier", "pilot_coupon", "Try Another Process", "中试样件",
     "Get a pilot coupon. Use it to validate a leaner or faster process for the same topic.",
     "取得中试样件，用于同一课题的省料或提速验证。", item=True)
step(5, "technical_dossier", "once_through_boiler", "Beyond Boiling", "跨过临界点",
     "Form a once-through boiler. Check feed pressure, heat and pump power before startup.",
     "搭成直流锅炉。开机前检查给水压力、热源和泵的供电。", goal=True)

step(6, "root", "network_card", "First Packet", "第一个数据包",
     "Get a network card. Fit it in an expansion slot and check the link.",
     "取得网卡，装进扩展槽后检查链路。", item=True)
step(6, "network_card", "network_switch", "Same Network", "接入同一张网",
     "Get a switch and connect the main and secondary PLC ports.",
     "取得交换机，接入主、副 PLC 的网口。", item=True)
step(6, "network_switch", "network_monitor", "Trace a Link", "跟踪链路",
     "Get a network monitor. Use it on data cable to list devices.",
     "取得手持网络监视器，右击数据线缆列出设备。", item=True)
step(6, "network_switch", "fast_network_switch", "A Faster Hop", "一段更快的链路",
     "Get a fast switch. Compare upload times with the same ROM image.",
     "取得高速交换机，用同一份 ROM 镜像比较传输耗时。", item=True)
step(6, "fast_network_switch", "fast_wireless_bridge", "Across the Yard", "跨过厂区",
     "Get a fast wireless bridge. Check pairing before moving the remote PLC.",
     "取得高速无线网桥，移动远端 PLC 前先检查配对。", item=True)
step(6, "root", "spi_media_card", "Removable Media", "可换介质",
     "Get an SPI media card. Use your own firmware to read a sector.",
     "取得 SPI 存储时钟卡，用自己的固件读取扇区。", item=True)
step(6, "root", "spi_analog_card", "In and Out", "采样与脉冲",
     "Get an analog card. Read the ADC before changing the PWM duty cycle.",
     "取得模拟量卡。先读 ADC，再调 PWM 占空比。", item=True)
step(6, "root", "matrix_wall", "The Big Screen", "拼成一面墙",
     "Get a wall receiver and add display tiles in a rectangle.",
     "取得拼接屏接收器，用扩展板拼成矩形屏幕。", item=True)
step(6, "matrix_wall", "spi_video_card", "Another Framebuffer", "独立画面",
     "Get a video card. Reserve a different RAM region for each output.",
     "取得独立视频输出卡。为各路输出分配不同的内存区域。", item=True)
step(6, "matrix_wall", "spi_hid_card", "Input for Your BIOS", "键鼠交给固件",
     "Get a keyboard and mouse card. Your firmware reads the events. Ctrl+Alt+Z releases input.",
     "取得键鼠卡，事件由自己的固件读取。用 Ctrl+Alt+Z 释放输入。", item=True)

# Keep the pocket guide short. The full branch diagrams and individual hints live in the game.
ROUTES = {
    "t0": ("Crush ore, warm the brick furnace and mark out a 16×16 steel plant.",
           "手摇破碎，预热砖炉，再用首炉钢图纸放样。"),
    "t1": ("Follow steam from boiler to turbine. Check the blower on the LV side of the substation.",
           "从锅炉沿蒸汽管找到汽轮机。观察变电站低压侧的鼓风机是否送气。"),
    "t2": ("Connect caster to shear for ingots. Add stands later, then branch into machining, nonferrous metals or oil.",
           "先让连铸机和飞剪直接出锭，再加轧机。机加工、有色冶炼和石化可分别建设。"),
    "t3": ("Check voltage conversion, water treatment and cooling before feeding a continuous reactor.",
           "检查电压变换、水处理和冷却回路，再给连续反应器送料。"),
    "t4": ("Follow a wafer into a PLC, or automate material handling and maintenance.",
           "沿着晶圆线做到 PLC，或先把供料、吊装和维护接通。"),
    "t5": ("Recover turbine exhaust, try an unattended mine and validate a second process with a pilot coupon.",
           "回收燃机余热，试运行无人矿井，或用中试样件验证改进工艺。"),
    "t6": ("Connect two PLCs. Compare upload times, read an SPI device and drive a wall with your own program.",
           "连通两台 PLC，比较刷写时间，用自己的程序读 SPI、驱动拼接屏。"),
}


def validate_tree():
    covered = set()
    for era, (_, _, _, nodes) in ERAS.items():
        names = {node[0] for node in nodes}
        if len(names) != len(nodes) or "root" not in names or not set(PARENTS[era]) <= names:
            raise ValueError(f"{era}: duplicate or unknown advancement")
        for node in nodes:
            name, _, kind, target = node[:4]
            if kind == "structure":
                covered.add(target.split(":")[1])
            path = set()
            while name != "root":
                if name not in names or name in path:
                    raise ValueError(f"{era}/{name}: missing parent or cycle")
                path.add(name)
                name = PARENTS[era].get(name, "root")
    # Standalone, player-buildable controllers. Prototype fixtures and room/line definitions use other triggers.
    expected = set()
    for fn in os.listdir(STRUCTURES):
        if not fn.endswith(".json"):
            continue
        with open(os.path.join(STRUCTURES, fn), encoding="utf-8") as f:
            data = json.load(f)
        if data.get("kind") in ("fixed", "modular") and data.get("controller") != "mi:prototype_controller":
            expected.add(fn[:-5])
    if covered != expected:
        raise ValueError(f"Unmatched build milestones: {sorted(covered ^ expected)}")


def criterion(kind, target):
    if kind == "structure":
        return {"trigger": "mi:structure_formed", "conditions": {"structure": target}}
    return {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": target}]}}


def main():
    adv_dir = os.path.join(DATA, "mi", "advancement")
    # Other generators can own advancements too. Never wipe the advancement directory.
    validate_tree()
    lang = {}
    errors = []
    md = {"zh": [], "en": []}
    count = 0
    for era, (_, _, background, nodes) in ERAS.items():
        for node in nodes:
            nid, icon, kind, target, t_en, t_zh, d_en, d_zh = node[:8]
            frame = node[8] if len(node) > 8 else "task"
            if not has("item", icon):
                errors.append(f"{era}/{nid}: 图标 {icon} 不存在")
            targets = target if isinstance(target, list) else [target]
            for x in targets:
                if not has(kind if kind == "structure" else "item", x):
                    errors.append(f"{era}/{nid}: {kind} {x} 不存在")
            key = f"advancements.mi.{era}.{nid}"
            display = {"icon": {"id": icon}, "title": {"translate": key + ".title"},
                       "description": {"translate": key + ".description"}, "frame": frame,
                       "show_toast": True, "announce_to_chat": False, "hidden": False}
            adv = {}
            if nid == "root":
                display["background"] = background
            else:
                adv["parent"] = f"mi:{era}/{PARENTS[era].get(nid, 'root')}"
            adv["display"] = display
            crit = {f"c{i}": criterion(kind, x) for i, x in enumerate(targets)}
            adv["criteria"] = crit
            adv["requirements"] = [list(crit)]
            write(os.path.join(adv_dir, era, nid + ".json"), adv)
            lang[key + ".title"] = [t_en, t_zh]
            lang[key + ".description"] = [d_en, d_zh]
            count += 1
        tip, hint = ROUTES[era]
        md["en"].append(f"- **{era.upper()}** ({len(nodes)} milestones)  {tip}")
        md["zh"].append(f"- **{era.upper()}**（{len(nodes)} 项）{hint}")
    if errors:
        print("\n".join(errors))
        sys.exit(1)
    if CHECK:
        for idx, code in enumerate(("en_us", "zh_cn")):
            with open(os.path.join(add_lang.LANG, code + ".json"), encoding="utf-8") as f:
                current = json.load(f)
            STALE.extend(f"{code}: {k}" for k, v in lang.items() if current.get(k) != v[idx])
    else:
        add_lang.add(lang)

    for code, fn in (("zh", "manual.md"), ("en", "manual.en.md")):
        p = os.path.join(ROOT, "docs", fn)
        s = open(p, encoding="utf-8").read()
        block = "<!-- milestones:start -->\n" + "\n".join(md[code]) + "\n<!-- milestones:end -->"
        s2 = re.sub(r"<!-- milestones:start -->.*?<!-- milestones:end -->", lambda _: block, s, flags=re.S)
        if s2 == s and block not in s:
            print(f"{fn} 里没有 milestones 标记")
            sys.exit(1)
        output(p, s2)

    # ---------------- 战利品：只往原版宝箱追加 ----------------
    def chest(entries, empty):
        pool = [{"type": "minecraft:item", "name": n, "weight": w, **({"functions": [{"function": "minecraft:set_count",
                 "count": {"type": "minecraft:uniform", "min": c[0], "max": c[1]}}]} if c else {})} for n, w, c in entries]
        pool.append({"type": "minecraft:empty", "weight": empty})
        return {"type": "minecraft:chest", "pools": [{"rolls": 1, "entries": pool}]}

    extras = {
        # 废弃矿井：旧矿工留下的松油（浮选起泡剂）、备用颚板、矿床勘探笔记
        "mineshaft_extra": ("minecraft:chests/abandoned_mineshaft",
                            chest([("mi:pine_oil_bucket", 2, None), ("mi:jaw_plate", 2, None), ("mi:deposit_survey_note", 4, (1, 2))], 12)),
        # 下界要塞：少量岩棉样品（玄武岩三角洲的石头纤维）
        "fortress_extra": ("minecraft:chests/nether_bridge",
                           chest([("mi:rock_wool", 1, (1, 3))], 3)),
    }
    for name, (table, loot) in extras.items():
        write(os.path.join(DATA, "mi", "loot_table", "chests", name + ".json"), loot)
        write(os.path.join(DATA, "mi", "loot_modifiers", name + ".json"),
              {"type": "neoforge:add_table",
               "conditions": [{"condition": "neoforge:loot_table_id", "loot_table_id": table}],
               "table": f"mi:chests/{name}"})
    write(os.path.join(DATA, "neoforge", "loot_modifiers", "global_loot_modifiers.json"),
          {"replace": False, "entries": [f"mi:{n}" for n in extras]})
    print(f"进度 {count} 个（{len(ERAS)} 个时代），宝箱追加表 {len(extras)} 张")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Verify the tree, bilingual hints and manual routes.")
    CHECK = parser.parse_args().check
    main()
    if STALE:
        print("\n".join(STALE[:12]))
        sys.exit(f"{len(STALE)} stale progression resources. Run python tools/gen_progression.py.")
