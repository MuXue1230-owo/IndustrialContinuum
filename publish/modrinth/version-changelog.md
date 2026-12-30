## Industrial Continuum (InCon) 0.8.2

**Minecraft Java 1.21.1 · NeoForge 21.1.268+ · Java 21**

客户端和服务端都安装 `industrial-continuum-neoforge-0.8.2.jar`。无需其他前置模组。Patchouli 提供游戏内手册，JEI 或 EMI 可查配方。独立编译器 `mi-plc-cli.jar` 请放在游戏目录外。

Install `industrial-continuum-neoforge-0.8.2.jar` on both client and server. No other mods are required. Patchouli adds in-game manuals. JEI and EMI show recipes. Keep the optional `mi-plc-cli.jar` outside the game directory.

[中文玩家手册](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.2/docs/manual.md) · [English player manual](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.2/docs/manual.en.md) · [兼容说明 / Compatibility](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.2/docs/compat.md)

### 0.8.2 主要变化 / What’s new in 0.8.2

- **让货架通知产线。** 安装支持仓储事件的附属后，给货架设标签 `rack`，接上数据线，让 PLC 或基础控制器先扫描一次。此后 `rack.mi_event` 的 1 表示入库，2 表示出库，`rack.mi_event_value` 给出这笔转移的件数。[接线与试运行](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.2/docs/plc.md#让货架通知产线)

  **React to stock transfers.** With a compatible storage add-on, label the rack `rack`, connect a data cable and let your PLC or Basic Controller scan once. Read `rack.mi_event` for deposits (1) and withdrawals (2), and `rack.mi_event_value` for the quantity transferred.

- **拆罐后保留流体状态。** 拆除流体储罐后，留在原位的液体源会保留温度、压力和纯度。用桶收取时，这三项读数会随桶带走。建议先排空储罐，气体、余量和放不下的液体仍会损失。

  **Recover liquid with its properties intact.** Liquid sources left by a dismantled Fluid Tank keep their temperature, pressure and purity. Buckets pick up all three properties. Drain the tank first to avoid losing gas, partial buckets or liquid that has no space to spill.

- **破裂的储罐需要维修。** 重新读档或加载区块会保留破裂状态。先切断超压进料，修复结构，再用扳手让储罐重新成型。安全阀累计泄放量会保留。

  **Ruptured tanks stay locked after a reload.** Isolate the high-pressure inlet, repair the structure and use a wrench to form the tank again. The relief valve keeps its cumulative vent count.

### 从 0.8.1 升级 / Upgrading from 0.8.1

停服、备份世界，在两端替换旧 JAR。模组 ID 仍为 `mi`，存档数据版本仍为 `1`。原有 PLC 程序无需重新编译。要在游戏外编译新的事件字段，请使用本版的 [PLC 工具](https://github.com/MuXue1230-owo/IndustrialContinuum/releases/download/v0.8.2/mi-plc-cli.jar)。

Stop the server, back up the world and replace the previous JAR on both sides. The mod ID remains `mi` and the save data version remains `1`. Existing PLC programs do not need recompiling. Use the 0.8.2 CLI to compile the new event fields offline.

### 首次游玩 / Getting started

1. 手持粗铁右击手摇破碎台，再空手右击 8 次，捡起碎铁矿。 / Insert raw iron into a Hand Crusher, then right-click eight times with an empty hand and collect the crushed ore.
2. 按手册搭建 3×3×3 砖砌熔炉，用扳手右击控制器成型。 / Build a 3×3×3 Brick Furnace and right-click its controller with a wrench.
3. 放入煤或木炭与碎铁矿，升至 1,100 °C 后等待出铁。PLC、BIOS 和研发可以后学。 / Add coal or charcoal and the crushed ore. Let the furnace reach 1,100 °C and collect the ingot when smelting finishes. PLCs, firmware and research can wait.

### 使用限制 / Event limits

每台设备只保留最近 32 条事件，重连后不会重放离线记录。`mi_event_lost` 大于 0 时请重新核对库存。

Each source retains the latest 32 events. Reconnecting does not replay offline transfers. If `mi_event_lost` is positive, check the actual inventory.

### 附属开发 / Add-on development

Core 内置 [mi-api 0.9.0](https://github.com/MuXue1230-owo/IndustrialContinuum/blob/v0.8.2/mi-api/README.md#仓储与容器接入)，新增可注销的监听、带状态的流体移交、容器安全策略和结构成员查询。旧版 0.8.0 接口仍可用，游戏中无需安装 API JAR。

Core bundles mi-api 0.9.0. Add-ons can unsubscribe from events, pass full fluid state on dismantle, share pressure and repair logic, and find a multiblock controller from any member. The 0.8.0 interfaces remain available. Keep the API JAR out of the mods folder.
