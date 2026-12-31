## Industrial Continuum (InCon) 0.8.3

**Minecraft Java 1.21.1 · NeoForge 21.1.268+ · Java 21**

客户端和服务端都安装 `industrial-continuum-neoforge-0.8.3.jar`。无需其他前置模组。Patchouli 提供游戏内手册，JEI 或 EMI 可查配方。独立编译器 `mi-plc-cli.jar` 请放在游戏目录外。

Install `industrial-continuum-neoforge-0.8.3.jar` on both client and server. No other mods are required. Patchouli adds in-game manuals. JEI and EMI show recipes. Keep the optional `mi-plc-cli.jar` outside the game directory.

[中文玩家手册](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.3/docs/manual.md) · [English player manual](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.3/docs/manual.en.md) · [兼容说明 / Compatibility](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.3/docs/compat.md)

### 0.8.3 主要变化 / What’s new in 0.8.3

- **更容易点到管线后面的设备。** 电缆、流体管和传动轴的碰撞与选取范围跟随实际连接。拆掉支路后，空出来的位置就能穿过或点选。传送带、钢框架、控制面板、机床等也按外形留出空隙。

  **Reach through gaps in your factory.** Cables, pipes and shafts follow their connections. Remove a branch and you can aim through the space it leaves. Conveyors, steel frames, control panels and machine tools now leave room around their housings.

- **低压电缆可以给附属设备供电。** 修复了 [#2](https://github.com/MuXue1230-owo/IndustrialContinuum/issues/2)。支持低压直流的附属设备可用 `mi:lv_cable` 接到直流电源。电网会核对电压、交直流和实际收发量。设备要求整批输入时，供电不足一批不会预扣电量。

  **Power compatible add-on machines.** Connect an LV DC appliance to a DC source with `mi:lv_cable`. The grid checks voltage, current type and the amount each device can transfer. A load that needs a whole batch can reject a smaller allocation without draining its source.

- **把附属设备接进产线。** 传送带、漏斗和机械臂可连接开放物品端口的设备，管道可识别附属流体端口。用改过名的命名牌给支持标签的设备命名，接上数据线，PLC 和基础控制器即可读取它提供的数值。拆除设备后，控制器不再读取旧值。

  **Connect add-ons to your production line.** Belts, funnels and robotic arms can use compatible item ports. Pipes can use add-on fluid ports. Use a renamed name tag on a device that supports labels, then connect a data cable to read its values from a PLC or Basic Controller. Removed devices no longer supply stale readings.

### 从 0.8.2 升级 / Upgrading from 0.8.2

停服并完整备份世界，在客户端和服务端替换旧 JAR。模组 ID 仍为 `mi`，世界数据版本仍为 `1`，原有 PLC 程序无需重新编译。区块加载后会重新识别接线。恢复供电前，请检查原来贴着电缆、管道或传送带的附属设备，它们现在可能开始收电或转运物料。

Stop the server, back up the world and replace the previous JAR on both sides. The mod ID remains `mi` and the save data version remains `1`. Existing PLC programs need no recompilation. Connections refresh when chunks load. Check adjacent add-on machines before restoring power, as they may now receive energy or transfer materials.

### 首次游玩 / Getting started

1. 手持粗铁右击手摇破碎台，再空手右击 8 次，捡起碎铁矿。 / Insert raw iron into a Hand Crusher, then right-click eight times with an empty hand and collect the crushed ore.
2. 按手册搭建 3×3×3 砖砌熔炉，用扳手右击控制器成型。 / Build a 3×3×3 Brick Furnace and right-click its controller with a wrench.
3. 放入煤或木炭与碎铁矿，升至 1,100 °C 后等待出铁。PLC、BIOS 和研发可以后学。 / Add coal or charcoal and the crushed ore. Let the furnace reach 1,100 °C and collect the ingot when smelting finishes. PLCs, firmware and research can wait.

### 碰撞说明 / Moving parts

旋转部件使用固定的碰撞范围，叶片转动时不会逐帧改变可通行的空间。大型水轮只在中心方块判定碰撞。

Rotating parts use a stable collision shape. Clearance stays constant as blades turn. Large water wheels have collision only at the hub block.

### 附属开发 / Add-on development

Core 内置 [mi-api 0.10.0](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.3/mi-api/README.md#方块实体接入)。已有 `EnergyPort` 实现可以直接接入。新接口支持分面、储能、转速与扭矩反馈，以及通过 `MiApi.ports()` 查询设备。游戏中无需另装 API JAR。

Core includes mi-api 0.10.0. Existing `EnergyPort` implementations work without recompilation. New interfaces cover per-face connections, storage, shaft speed and torque feedback, and device lookup through `MiApi.ports()`. Keep the API JAR out of the mods folder.

[独立附属示例 / Standalone example](https://github.com/MuXue1230-owo/IndustrialContinuum/tree/v0.8.3/mi-api/examples/icebox) · [API 更新记录 / API changes](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.3/CHANGELOG-api.md)
