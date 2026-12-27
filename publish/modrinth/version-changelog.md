## Industrial Continuum (InCon) 0.8.1

**Minecraft Java 1.21.1 · NeoForge 21.1.268+ · Java 21**

客户端和服务端都安装 `industrial-continuum-neoforge-0.8.1.jar`，无需其他前置模组。可选装 Patchouli 阅读游戏内手册，或用 JEI、EMI 查配方。独立工具 `mi-plc-cli.jar` 请放在游戏目录外。

Install `industrial-continuum-neoforge-0.8.1.jar` on both client and server. No other mods are required. Patchouli adds in-game manuals, and JEI or EMI shows recipes. Keep the optional `mi-plc-cli.jar` outside the game directory.

[中文玩家手册](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.1/docs/manual.md) · [English player manual](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.1/docs/manual.en.md) · [兼容说明 / Compatibility](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.1/docs/compat.md)

### 0.8.1 主要变化 / What’s new in 0.8.1

本次重做了 27 个方块的外观。设备沿用 16×16 像素材质，能从外形、接头和工作指示区分用途。

This patch updates 27 blocks with 16×16 textures, distinct silhouettes and clearer operating indicators.

- **供电与热工**　LV 和 MV 超级电容可按双罐、三罐辨认。燃烧加热器亮起炉火，电加热器显示发热丝，工业灯和区块加载器也能看出开关状态。

  **Power and heat** — Look for two cells on LV supercapacitors and three on MV units. Active heaters show flames or hot coils. Lamps and chunk loaders also show when they are on.

- **洁净室与环境工程**　修复洁净玻璃挡住视线的问题。洁净室控制器正面随朝向旋转。烟囱有凹入的排烟口，排污口工作时可见水流。

  **Cleanrooms and utilities** — You can see through cleanroom windows again. The controller panel rotates with the block. Chimneys have recessed flues, and active outfalls show flowing water.

- **无线与仪表**　微波中继采用带铜馈源的碟形天线，高速无线网桥采用平板阵列。环境监测仪和同步相量测量装置有独立模型。

  **Radios and instruments** — A copper feed marks the microwave dish, while the high-speed bridge uses a flat antenna array. The environmental monitor and phasor measurement unit have distinct housings.

- **车间**　压缩机增加机械压力表，车床、铣床、磨床、钻床和搅拌器增加金属包边面板，维护口使用扳手标记。修复高速 SRAM 内存条物品模型缺失的材质。

  **Workshop** — The compressor gets an analog gauge. Five workshop machines now have metal-framed controls, and a wrench marks the maintenance port. Fixed missing textures on high-speed SRAM modules.

### 从 0.8.0 升级 / Upgrading from 0.8.0

停服并备份世界，在客户端和服务端替换旧 JAR。试用过 `InCon-0.8.0-Workshop.zip` 的玩家可以停用它，正式版已内置全部改动。模组 ID 仍为 `mi`，存档数据版本仍为 `1`。配方、设备逻辑和 PLC 程序格式均未改变。

Stop the server, back up the world and replace the old JAR on both sides. Disable the optional `InCon-0.8.0-Workshop.zip` preview pack if you installed it. The artwork is now included. The mod ID stays `mi`, the save data version stays `1`, and recipes, machine logic and PLC program formats are unchanged.

### 首次游玩 / Getting started

1. 手持粗铁右击手摇破碎台，再空手右击 8 次，捡起碎铁矿。 / Insert raw iron into a Hand Crusher, then right-click eight times with an empty hand and collect the crushed ore.
2. 按手册搭建 3×3×3 砖砌熔炉，用扳手右击控制器成型。 / Follow the manual to build a 3×3×3 brick furnace and right-click its controller with a wrench.
3. 放入煤或木炭与碎铁矿，升到 1,100 °C 后取出铁锭。PLC、BIOS 和研发可以后学。 / Add coal or charcoal and the crushed ore. Collect the ingot after the furnace reaches 1,100 °C and smelting finishes. PLCs, firmware and research can wait.

### 显示说明 / Display notes

压力表指针和相量图是固定图案。实际读数请查看设备界面。第三方资源包可能覆盖新外观。

The gauge needle and phasor diagram are fixed artwork. Check the machine interface for readings. Other resource packs may override the new models and textures.
