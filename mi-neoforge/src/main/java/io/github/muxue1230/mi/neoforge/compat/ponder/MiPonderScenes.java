package io.github.muxue1230.mi.neoforge.compat.ponder;

import io.github.muxue1230.mi.machines.transport.ConveyorBlock;
import io.github.muxue1230.mi.machines.transport.RoboticArmBlock;
import io.github.muxue1230.mi.multiblock.block.MiBlockStateProperties;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.pipe.PipeBlock;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.TextElementBuilder;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Ponder 演示场景。结构在 assets/mi/ponder/*.nbt（tools/gen_ponder.py 生成）。
 * 每句文字写成 {@code say(..., "English", "中文")}：英文是默认文本，gen_ponder.py 扫描本文件把两种文字写进 en_us / zh_cn.json
 * （键 mi.ponder.&lt;场景&gt;.text_N，按出现顺序编号），所以改文字后要重新运行脚本。
 */
final class MiPonderScenes {
    private MiPonderScenes() {}

    /** 一句提示文字；zh 只给生成脚本读。 */
    @SuppressWarnings("unused")
    private static TextElementBuilder say(SceneBuilder scene, int ticks, String en, String zh) {
        return scene.overlay().showText(ticks).text(en);
    }

    /** Commission the actual drawing in the order a player can check it, one hand-off at a time. */
    static void firstSteel(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("build_first_steel", "First Steel from Scratch");
        scene.configureBasePlate(0, 0, 16);
        scene.scaleSceneView(0.30f);
        scene.showBasePlate();
        scene.idle(10);
        scene.overlay().showOutline(PonderPalette.GREEN, "corner", util.select().position(15, 0, 0), 100);
        say(scene, 100, "Face the 16×16 pad. Click the near left corner. Right-click air to change layers.",
                "面向 16×16 的地基，拿图纸右击近处左角的顶面。对空右击切到下一层。")
                .pointAt(util.vector().centerOf(15, 0, 0)).placeNearTarget().attachKeyFrame();
        scene.idle(110);

        scene.world().showSection(util.select().fromTo(4, 1, 10, 6, 5, 12), Direction.DOWN);
        scene.idle(15);
        scene.world().showSection(util.select().fromTo(5, 5, 9, 7, 5, 9), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(7, 1, 10, 9, 6, 15), Direction.DOWN);
        scene.overlay().showOutline(PonderPalette.BLUE, "feed", util.select().position(4, 2, 10), 100);
        say(scene, 100, "Fill the boiler with 16 water buckets before adding 16 coal. Three copper pipes feed a two-stage iron turbine.",
                "先灌16桶水，再加16个煤炭。三根铜管接两级铁转子汽轮机。")
                .pointAt(util.vector().centerOf(4, 2, 10)).placeNearTarget().attachKeyFrame();
        scene.idle(110);

        scene.world().showSection(util.select().fromTo(10, 1, 13, 13, 7, 15), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(14, 1, 3, 14, 5, 15), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(14, 5, 1, 14, 5, 2), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(9, 2, 8, 13, 5, 8), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(10, 5, 1, 13, 5, 1), Direction.DOWN);
        scene.overlay().showOutline(PonderPalette.OUTPUT, "lv", util.select().position(14, 5, 13), 90);
        say(scene, 90, "Step MV down to LV. The breaker feeds the blower and caster. Check the turbine exhaust if power drops.",
                "变电站将中压降到低压，断路器后接鼓风机和连铸机。掉电时检查汽轮机的排水口。")
                .pointAt(util.vector().centerOf(14, 5, 13)).placeNearTarget().attachKeyFrame();
        scene.idle(100);

        scene.world().showSection(util.select().fromTo(0, 1, 3, 2, 5, 12), Direction.DOWN);
        scene.idle(12);
        scene.overlay().showOutline(PonderPalette.GREEN, "oven", util.select().position(0, 2, 3), 100);
        say(scene, 100, "Feed 52 coal. Give tar and gas separate outlets.",
                "四室焦炉投52个煤炭。煤焦油和焦炉煤气分别出料。")
                .pointAt(util.vector().centerOf(0, 2, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(110);

        for (int y = 1; y <= 11; y++) {
            scene.world().showSection(util.select().fromTo(3, y, 3, 7, y, 7), Direction.DOWN);
            scene.idle(3);
        }
        scene.overlay().showOutline(PonderPalette.OUTPUT, "coke", util.select().fromTo(2, 2, 3, 3, 2, 3), 100);
        say(scene, 100, "Add 8 raw iron and 2 limestone. Coke enters here. Purple collects gas.",
                "让出焦口紧贴高炉进料口，在进料口加 8 个粗铁和 2 个石灰石。紫色副产口排煤气。")
                .pointAt(util.vector().centerOf(3, 2, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(110);

        // Turn the plant to expose the two converter inlets, which are behind the furnace.
        var turbineHall = util.select().fromTo(4, 1, 9, 14, 7, 15);
        scene.world().hideSection(turbineHall, Direction.UP);
        scene.rotateCameraY(180);
        scene.idle(35);
        scene.world().showSection(util.select().fromTo(8, 1, 3, 12, 6, 7), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showOutline(PonderPalette.BLUE, "air", util.select().fromTo(9, 2, 7, 9, 2, 8), 95);
        say(scene, 95, "Use separate inlets for molten iron and compressed air.",
                "转炉要留两个进液口。一个紧贴高炉接铁水，另一个紧贴鼓风机接压缩空气。")
                .pointAt(util.vector().centerOf(9, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(105);

        scene.rotateCameraY(-180);
        scene.world().showSection(turbineHall, Direction.DOWN);
        scene.idle(35);
        scene.world().showSection(util.select().fromTo(9, 1, 0, 14, 4, 2), Direction.DOWN);
        scene.overlay().showOutline(PonderPalette.BLUE, "caster", util.select().position(10, 3, 0), 90);
        say(scene, 90, "Add one water bucket here. Steel enters from behind. Touch the link ports together.",
                "在连铸机控制器上方加一桶水，背面接钢水。连接出口紧贴飞剪的连接入口。")
                .pointAt(util.vector().centerOf(10, 3, 0)).placeNearTarget().attachKeyFrame();
        scene.idle(100);
        scene.overlay().showOutline(PonderPalette.OUTPUT, "ingots", util.select().position(13, 3, 0), 100);
        say(scene, 100, "Collect nine steel ingots. Save the leftover iron for the next heat.",
                "在飞剪出料口收取 9 锭钢。转炉余下的铁水留给下一炉。")
                .pointAt(util.vector().centerOf(13, 3, 0)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
    }

    /** 机械臂与传送带。 */
    static void transport(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("transport", "Robotic Arms and Conveyors");
        scene.configureBasePlate(0, 0, 8);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos arm = util.grid().at(2, 1, 2);
        BlockPos[] belts = {util.grid().at(3, 1, 2), util.grid().at(4, 1, 2)};
        scene.world().showSection(util.select().position(1, 1, 2), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(arm), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(2, 1, 3, 2, 1, 4), Direction.DOWN);
        scene.idle(10);
        say(scene, 70, "The Robotic Arm grabs items from the container behind it and puts them on the conveyor, funnel or machine port in front",
                "机械臂从背后的容器抓取物品，放到正面的传送带、漏斗或设施端口上")
                .pointAt(util.vector().topOf(arm)).placeNearTarget().attachKeyFrame();
        scene.idle(80);
        say(scene, 60, "It runs on LV power: 500 J per move, one move every half second",
                "它吃低压电：每半秒动作一次，每次 500 J")
                .pointAt(util.vector().centerOf(2, 1, 4)).placeNearTarget();
        scene.idle(70);
        scene.world().showSection(util.select().fromTo(3, 1, 2, 4, 1, 2), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().fromTo(5, 1, 2, 6, 1, 2), Direction.DOWN);
        scene.idle(10);
        say(scene, 80, "Conveyors carry one stack across a block every 8 ticks",
                "传送带每 8 tick 把物品送过一格")
                .pointAt(util.vector().topOf(belts[1])).placeNearTarget().attachKeyFrame();
        scene.idle(10);
        say(scene, 80, "Items only go into a container through a Funnel on its side; a Funnel can also feed a container's items onto a belt",
                "物品要经过贴在容器上的漏斗才能进去；漏斗也能把容器里的东西送上传送带")
                .pointAt(util.vector().centerOf(5, 1, 2)).placeNearTarget();
        ItemStack[] items = {new ItemStack(Items.IRON_INGOT), new ItemStack(Items.COPPER_INGOT)};
        // 每 8 tick 一步：传送带上的物品往前挪一格；机械臂上一步挥臂抓起的物品这一步落到第一节带上
        for (int step = 0; step < 10; step++) {
            final int k = step;
            for (int i = belts.length - 1; i >= 0; i--) {
                final int idx = i;
                scene.world().modifyBlockEntity(belts[idx], ConveyorBlock.ConveyorBlockEntity.class, c -> {
                    ItemStack s = c.extract(64, false);
                    if (!s.isEmpty() && idx + 1 < belts.length) {
                        scene.world().modifyBlockEntity(belts[idx + 1], ConveyorBlock.ConveyorBlockEntity.class, n -> n.insert(s, null, false));
                    }
                });
            }
            if (k > 0 && k <= 6) {
                scene.world().modifyBlockEntity(belts[0], ConveyorBlock.ConveyorBlockEntity.class,
                        c -> c.insert(items[(k - 1) % 2].copy(), null, false));
            }
            if (k < 6) {
                scene.world().modifyBlockEntity(arm, RoboticArmBlock.ArmBlockEntity.class, a -> a.playSwing(items[k % 2]));
            }
            scene.idle(8);
        }
        say(scene, 70, "Right-click the arm with an item to make it move only that item; a redstone signal pauses it",
                "手持物品右键机械臂设过滤，只搬这种物品；红石信号让它暂停")
                .pointAt(util.vector().topOf(arm)).placeNearTarget().attachKeyFrame();
        scene.idle(80);
        say(scene, 60, "The Sorter variant sends items matching its filter out to its left side",
                "分拣器是带过滤的传送带：匹配的物品从左侧分出")
                .pointAt(util.vector().topOf(belts[1])).placeNearTarget();
        scene.idle(70);
    }

    /** 多方块搭建、自动成型、任意方块打开面板，储罐分层。 */
    static void fluidTank(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("fluid_tank", "Building Multiblocks: the Fluid Tank");
        scene.configureBasePlate(0, 0, 5);
        scene.scaleSceneView(0.8f);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos controller = util.grid().at(2, 2, 1);
        say(scene, 70, "Multiblocks are built layer by layer; JEI shows each one's build guide (press U on the controller)",
                "多方块按层搭建；对控制器按 U 可在 JEI 里看搭建图")
                .attachKeyFrame();
        for (int y = 1; y <= 4; y++) {
            scene.world().showSection(util.select().layer(y), Direction.DOWN);
            scene.idle(15);
        }
        scene.idle(10);
        say(scene, 60, "The controller can go in at any point: once the last block is placed it forms by itself",
                "控制器放在哪一步都行：最后一块放好就自动成型")
                .pointAt(util.vector().blockSurface(controller, Direction.NORTH)).placeNearTarget();
        scene.idle(40);
        scene.world().modifyBlocks(util.select().everywhere(),
                s -> s.hasProperty(MiBlockStateProperties.FORMED) ? s.setValue(MiBlockStateProperties.FORMED, true) : s, false);
        scene.effects().indicateSuccess(controller);
        scene.idle(30);
        say(scene, 60, "Formed casings join into one seamless shell, so you can tell at a glance",
                "成型后外壳连成一片，一眼就能看出来")
                .pointAt(util.vector().blockSurface(util.grid().at(1, 4, 2), Direction.UP)).placeNearTarget();
        scene.idle(70);
        BlockPos glass = util.grid().at(3, 2, 2);
        scene.overlay().showControls(util.vector().blockSurface(glass, Direction.EAST), Pointing.LEFT, 50).rightClick();
        say(scene, 60, "Right-click any block of a formed structure to open its control panel",
                "成型后右键结构里任意方块，都能打开控制面板")
                .pointAt(util.vector().blockSurface(glass, Direction.EAST)).placeNearTarget().attachKeyFrame();
        scene.idle(70);
        BlockPos low = util.grid().at(3, 2, 1);
        BlockPos high = util.grid().at(2, 3, 1);
        scene.overlay().showOutline(PonderPalette.BLUE, "low", util.select().position(low), 70);
        scene.overlay().showOutline(PonderPalette.OUTPUT, "high", util.select().position(high), 70);
        say(scene, 70, "Up to 4 fluids settle into layers by density: lower outputs draw the bottom layer, higher ones the top",
                "最多 4 种流体按密度分层：低处的出料口取下层，高处的取上层")
                .pointAt(util.vector().centerOf(high)).placeNearTarget().attachKeyFrame();
        scene.idle(80);
        say(scene, 70, "Swap the glass walls for Insulation to cut heat loss; a Heating Jacket on top keeps the contents warm",
                "罐壁玻璃可以换成保温层减少散热；顶上的加热槽装加热夹套保温")
                .pointAt(util.vector().topOf(util.grid().at(2, 4, 3))).placeNearTarget();
        scene.idle(80);
    }

    /** 水泵、管道的压差流量、保温与伴热、腐蚀。 */
    static void pipes(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("pipes", "Pumps and Pipes");
        scene.configureBasePlate(0, 0, 9);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos pump = util.grid().at(1, 1, 2);
        scene.world().showSection(util.select().fromTo(0, 1, 2, 1, 1, 2), Direction.DOWN);
        scene.idle(10);
        say(scene, 60, "A Water Pump next to a water source pumps water and adds 1 bar of head",
                "水泵贴着水源抽水，并给管网加 1 bar 扬程")
                .pointAt(util.vector().topOf(pump)).placeNearTarget().attachKeyFrame();
        scene.idle(70);
        scene.world().showSection(util.select().fromTo(2, 1, 2, 8, 1, 2), Direction.DOWN);
        scene.idle(10);
        say(scene, 70, "Flow follows the pressure difference: the harder it is pushed, the faster it flows (up to 4x the rating)",
                "流量按压差计算：压差越大流得越快，最多到额定的 4 倍")
                .pointAt(util.vector().topOf(util.grid().at(3, 1, 2))).placeNearTarget();
        scene.idle(80);
        BlockPos insulated = util.grid().at(4, 1, 2);
        scene.overlay().showOutline(PonderPalette.WHITE, "ins", util.select().position(insulated), 60);
        say(scene, 60, "Insulated Steel Pipe loses only a tenth of the heat of bare steel",
                "保温钢管的散热只有普通钢管的十分之一")
                .pointAt(util.vector().topOf(insulated)).placeNearTarget().attachKeyFrame();
        scene.idle(70);
        scene.world().showSection(util.select().fromTo(5, 1, 3, 5, 1, 4), Direction.DOWN);
        scene.idle(10);
        say(scene, 70, "Heat-Traced Pipe takes LV power, up to 100 W per block, to stop steam condensing and liquids freezing",
                "电伴热钢管接低压电，每格最多 100 W，防止蒸汽冷凝、液体冻结")
                .pointAt(util.vector().topOf(util.grid().at(5, 1, 2))).placeNearTarget();
        scene.idle(80);
        BlockPos bare = util.grid().at(2, 1, 2);
        say(scene, 80, "Corrosive fluids such as sulfuric acid eat through pipes stage by stage, and leak after stage 3",
                "硫酸、氯气等腐蚀性流体会逐级腐蚀管道，第 3 级之后泄漏")
                .pointAt(util.vector().topOf(bare)).placeNearTarget().attachKeyFrame();
        for (int c = 1; c <= 3; c++) {
            scene.idle(15);
            final int stage = c;
            scene.world().modifyBlock(bare, s -> s.setValue(PipeBlock.CORROSION, stage), false);
        }
        scene.idle(40);
        scene.world().setBlock(bare, MiLogistics.LINED_FLUID_PIPE.get().defaultBlockState()
                .setValue(PipeBlock.SIDES.get(Direction.EAST), true).setValue(PipeBlock.SIDES.get(Direction.WEST), true), true);
        say(scene, 60, "Refractory-lined pipe resists corrosion. Jade shows each pipe's ratings and corrosion",
                "耐火内衬管耐腐蚀。Jade 会显示管道的耐温、耐压和腐蚀等级")
                .pointAt(util.vector().topOf(bare)).placeNearTarget();
        scene.idle(70);
    }

    /**
     * 设施搭建演示（通用）：结构与说明在 assets/mi/ponder/build_&lt;设施&gt;.nbt / .json（tools/gen_ponder.py 由结构定义生成），
     * 逐层显示，再框出控制器、端口位、模块槽和可重复的中间段。文字的中文在语言文件里。
     */
    static void build(String name, SceneBuilder scene, SceneBuildingUtil util) {
        com.google.gson.JsonObject meta = buildMeta(name);
        String sid = "build_" + name;
        int plate = meta.get("plate").getAsInt();
        int height = meta.get("height").getAsInt();
        com.google.gson.JsonArray texts = meta.getAsJsonArray("texts");
        scene.title(sid, meta.get("title").getAsString());
        scene.configureBasePlate(0, 0, plate);
        float scale = Math.min(1f, 6f / Math.max(plate, height + 2));
        if (scale < 1f) scene.scaleSceneView(scale);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos ctrl = pos(meta.getAsJsonArray("controller"));
        int t = 0;
        for (int y = 1; y <= height; y++) {
            scene.world().showSection(util.select().layer(y), Direction.DOWN);
            scene.idle(y == 1 ? 5 : 12);
            if (y == 1) {
                text(scene, texts, t++, 60, util.vector().topOf(ctrl.atY(1)));
            }
        }
        scene.idle(20);
        for (; t < texts.size(); t++) {
            String at = texts.get(t).getAsJsonObject().get("at").getAsString();
            net.minecraft.world.phys.Vec3 target = util.vector().blockSurface(ctrl, Direction.NORTH);
            switch (at) {
                case "controller" -> scene.overlay().showOutline(PonderPalette.WHITE, "ctrl" + t, util.select().position(ctrl), 80);
                case "ports", "slots" -> {
                    var list = meta.getAsJsonArray(at);
                    if (list.isEmpty()) break;
                    var sel = util.select().position(pos(list.get(0).getAsJsonArray()));
                    for (var e : list) sel = sel.add(util.select().position(pos(e.getAsJsonArray())));
                    scene.overlay().showOutline(at.equals("ports") ? PonderPalette.GREEN : PonderPalette.BLUE, at, sel, 80);
                    target = util.vector().centerOf(pos(list.get(0).getAsJsonArray()));
                }
                case "segment" -> {
                    var b = meta.getAsJsonArray("segment").get(0).getAsJsonArray();
                    scene.overlay().showOutline(PonderPalette.OUTPUT, "seg",
                            util.select().fromTo(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(),
                                    b.get(3).getAsInt(), b.get(4).getAsInt(), b.get(5).getAsInt()), 80);
                    target = util.vector().centerOf(b.get(3).getAsInt(), b.get(4).getAsInt(), b.get(5).getAsInt());
                }
                default -> target = util.vector().topOf(ctrl);
            }
            text(scene, texts, t, 80, target);
            scene.idle(90);
        }
    }

    private static void text(SceneBuilder scene, com.google.gson.JsonArray texts, int i, int ticks, net.minecraft.world.phys.Vec3 at) {
        if (i >= texts.size()) return;
        scene.overlay().showText(ticks).text(texts.get(i).getAsJsonObject().get("en").getAsString())
                .pointAt(at).placeNearTarget().attachKeyFrame();
    }

    private static BlockPos pos(com.google.gson.JsonArray a) {
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    private static com.google.gson.JsonObject buildMeta(String name) {
        var rl = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mi", "ponder/build_" + name + ".json");
        var res = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(rl);
        if (res.isEmpty()) throw new IllegalStateException("缺少 " + rl);
        try (var r = res.get().openAsReader()) {
            return com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
