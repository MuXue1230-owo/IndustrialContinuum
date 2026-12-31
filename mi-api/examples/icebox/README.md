# 给独立附属接上低压电缆和 PLC

这个 NeoForge 示例只在编译期依赖公开的 `mi-api:0.8.0`。运行时由 Industrial Continuum（`mod_id = mi`）提供接口实现。[低压测试负载](src/main/java/example/icebox/TestLoad.java)演示设备接电、读数和启停。[蓝冰示例](src/main/java/example/icebox/Icebox.java)演示仓储条件与 PLC 指令。两者都可以独立使用，无需安装 Storage。

**版本选择**　要用电缆给附属供电，请安装 [Core 0.8.3](https://github.com/MuXue1230-owo/IndustrialContinuum/releases/tag/v0.8.3)。已发布的 Core 0.8.2 可运行蓝冰指令，但还不能给这种纯 API 负载供电。

## 先从零跑起来

需要 JDK 21。在 Core 仓库根目录执行以下命令。Windows PowerShell 请把 `./gradlew` 换成 `.\gradlew.bat`。

```sh
./gradlew -p mi-api/examples/icebox jar
./gradlew :mi-neoforge:runGameTestServer "-Pmi_test_icebox_jar=mi-api/examples/icebox/build/libs/mi-icebox-1.1.0.jar"
```

第一条命令用示例自己的 Gradle 设置生成 `build/libs/mi-icebox-1.1.0.jar`。第二条命令在 Core 的隔离测试世界加载这个 JAR。检查日志中有三条 `[MI-COMPAT-RUN] IceboxGameTests.` 记录，以及 `Icebox LV + PLC: 0 J stopped, 1000 J enabled, reload OK`。指定了示例却未加载时测试会失败。

复制整个 `icebox` 目录也能在其他工程中使用。独立构建可用 Gradle 9.2.1。要用示例工程启动开发客户端，传入本体游戏 JAR 的绝对路径，再运行 `runClient`。路径包含空格时为整个参数加引号。

```sh
./gradlew -p mi-api/examples/icebox runClient "-Pmi_core_jar=/absolute/path/to/industrial-continuum-neoforge-0.8.3.jar"
```

## 先验证供电和控制

把本体和 `mi-icebox-1.1.0.jar` 放进测试实例。多人游戏的服务端和客户端都要安装。不要额外安装 `mi-api`。

1. 在创造测试世界执行 `/give @s mi_icebox:test_load`。先摆成「低压测试负载 → 数据线缆 → 工厂中控」，三者紧邻。给中控单独供电，装好 CPU、内存、主 ROM，保持停机。空手右击负载应看到标签 `icebox` 和 0 J。
2. 在 ST 编辑器里烧录 `icebox.RUN := 0;`，单步一次。再从负载的另一面接一根 `mi:lv_cable` 和一台 `mi:creative_generator`，空手右击发电机切到直流。几秒后，负载仍应显示 0 J、RUN = 0。
3. 换用以下程序，烧录后单步一次打开输入。等两秒再单步一次，`sample` 应为 1000，`filled` 应为 1。重进世界，空手右击检查储量。它只接收能量，装满即停，拆掉重放可以重新实验。

```st
sample := icebox.joules;
filled := icebox.full;
icebox.RUN := 1;
```

负载只实现公开的 `EnergyPort`、`DataPointProvider` 和 `ControlPoint`。模拟插入只报价，实际插入才改存量。控制端对未知字段返回 `NaN`，PLC 会继续查找数据点。接第二台时用改过名的命名牌给它换个标签，并相应替换程序中的 `icebox`。

## 再验证蓝冰指令

1. 放一个原版箱子，前三格分别放 13 块蓝冰、4 块浮冰、6 块蓝冰。在箱子正上方放一台配好 CPU、内存、主 ROM 与电源的工厂中控。保持停机。
2. 在中控的 ST 编辑器中输入下面两行，编译并烧录。单步一次发送请求，等一两刻再单步一次，观察 `ice`。

```st
r := CALL("mi_icebox:count");
ice := r.COUNT;
```

第一次扫描还没收到回执，初值是 0。第二次看到 19。浮冰不计入结果，指令不搬走任何物品。把第一格移走再等一次完整的请求和回执，结果应变为 6。诊断时先核对安装的模组、指令 ID 和箱子的位置。

## 改成自己的扩展

- `ColdChain` 在 `MiApi.storage()` 注册 `mi_icebox:cold_chain`。这个示例规定蓝冰只能进入有 `mi_storage:sealed` 特征且温度不高于 −18 °C 的库位。温度单位是 0.1 K，用 `Temperature.ofCelsius` 转换。普通箱子不会自动具备这些特征。测试使用显式的环境样本验证条件，没有模拟完整的库房。
- `CountBelow` 在 `MiApi.plc()` 注册只读指令。参数表为空，CPU 费用为 12 周期。世界侧另按槽位数收取扫描预算。预算暂时不足时返回 `PENDING`，超过整次扫描预算时返回 `FAILED`。成功时写入数值 `count`，程序用 `r.COUNT` 读取。
- 这两个扩展点彼此独立，不要求安装 Storage。接入自己的库存提供者时，对不负责的位置返回 null。若只提供 `InventoryView`，请明确告诉使用者该库存只支持查看。
- 复制后更换 mod ID、包名、依赖表、资源命名空间和示例程序中的指令名。只使用 [mi-api](../../README.md) 中的公开入口。不要复制 Core 的实现类或在衍生模组中改写其他提供者的注册状态。
