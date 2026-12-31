# 为 Industrial Continuum (InCon) 开发衍生模组

这份指南使用 Minecraft 1.21.1、NeoForge 21.1.268 和 Java 21。模组版本、API 版本和世界数据版本分别管理。

| 目标 | 编译依赖 | 运行时 |
| --- | --- | --- |
| 使用分面端口、储能、轴端反馈和 `MiApi.ports()` | `io.github.muxue1230.mi:mi-api:0.10.0` | 安装 [Core 0.8.3](https://github.com/MuXue1230-owo/IndustrialContinuum/releases/tag/v0.8.3)。游戏中无需另装 API JAR。 |
| [把普通方块实体接到电网、物流和数据线](#方块实体接入) | 沿用 `io.github.muxue1230.mi:mi-api:0.9.0` | 使用 Core 0.8.3。[旧电网缺少公开端口适配](https://github.com/MuXue1230-owo/IndustrialContinuum/issues/2)，只升级编译依赖无法给方块供电。 |
| 使用[仓储与容器新接口](#仓储与容器接入) | `io.github.muxue1230.mi:mi-api:0.9.0` | 安装 [Core 0.8.2](https://github.com/MuXue1230-owo/IndustrialContinuum/releases/tag/v0.8.2) 的 `industrial-continuum-neoforge-0.8.2.jar`。 |
| 兼容已发布的 Core 0.8.1 | `io.github.muxue1230.mi:mi-api:0.8.0` | Core 0.8.1 内置 API 0.8.1。原有调用方可继续使用，下方蓝冰示例保留旧依赖。 |

## 动手做一个衍生模组

按[低压负载与蓝冰示例](examples/icebox/README.md)生成独立 JAR。示例只依赖公开的 0.8.0 接口。在 Core 0.8.3 上，用低压线给独立方块充入 1000 J，再用 PLC 读取储量、切换输入。还可以烧录两行 ST，在下一次扫描取得箱子里的蓝冰数量。Gradle 配置和模组入口可直接复用。

## 接入现有 NeoForge 项目

在项目的 `build.gradle` 中添加公开 Maven 仓库和编译依赖。

```groovy
repositories {
    exclusiveContent {
        forRepository {
            maven { url = uri('https://raw.githubusercontent.com/MuXue1230-owo/IndustrialContinuum/maven') }
        }
        filter { includeModule 'io.github.muxue1230.mi', 'mi-api' }
    }
}
dependencies {
    compileOnly 'io.github.muxue1230.mi:mi-api:0.10.0'
    // 仅开发运行时需要。用 -Pmi_core_jar=/path/to/industrial-continuum-neoforge-....jar 指定本体。
    if (providers.gradleProperty('mi_core_jar').isPresent()) {
        runtimeOnly files(rootProject.file(providers.gradleProperty('mi_core_jar').get()))
    }
}
```

在 `META-INF/neoforge.mods.toml` 中声明本体依赖。将 `your_mod` 换成自己的 mod ID。以下范围针对直接调用 0.10.0 新方法的附属，填写自己测过的本体版本。

```toml
[[dependencies.your_mod]]
modId = "mi"
type = "required"
versionRange = "[0.8.3,0.9.0)"
ordering = "AFTER"
side = "BOTH"
```

运行时只放本体和你的模组。不要把 `mi-api` 作为额外模组放进 mods 目录，也不要将其打进衍生 JAR。否则可能出现类重复或同名接口无法转换。编译期常量 `MiConstants.API_VERSION` 可能已经内联，不能用它探测运行时是否存在可选功能。

## 选择接入点

| 需求 | 入口 | 约定 |
| --- | --- | --- |
| 统一时间、能量、压强和温度 | [unit](src/main/java/io/github/muxue1230/mi/api/unit) | 20 刻每秒。功率 W，能量 J，压强 Pa，温度以 0.1 K 存储。用 `Temperature.ofCelsius` 处理摄氏值。 |
| 接入供能 | [EnergyPort](src/main/java/io/github/muxue1230/mi/api/energy/EnergyPort.java) | 先用 `simulate=true` 查询，实际传输以第二次返回值为准。检查介质和电压，不能把一次模拟当作预留。 |
| 发布设备读数 | [DataPointProvider](src/main/java/io/github/muxue1230/mi/api/machine/DataPointProvider.java) | 通过 `DataPointSink` 给出本次读数。点名称与单位由提供者约定。 |
| 声明多方块与材料 | `MiApi.structures()`、`MiApi.materials()` | 使用自己的命名空间。参考 [Physics](https://github.com/MuXue1230-owo/ModernIndustry-Physics) 对材料读数和属性的使用。 |
| 读库存或接入新的库位 | [InventoryApi](src/main/java/io/github/muxue1230/mi/api/inventory/InventoryApi.java) | 只在服务端主线程取当前刻的快照。自定义提供者对不负责的位置返回 null，已接管的空仓返回空视图。 |
| 注册存储条件、监听入出库 | [StorageApi](src/main/java/io/github/muxue1230/mi/api/storage/StorageApi.java) | 无 Storage 本体时也可注册。先查 `installed()`，有仓库提供者才能实际执行入库检查和产生事件。 |
| 扩展 PLC 指令或扩展卡 | [PlcApi](src/main/java/io/github/muxue1230/mi/api/plc/PlcApi.java)、[PlcExpansionCard](src/main/java/io/github/muxue1230/mi/api/plc/PlcExpansionCard.java) | 用自己的 ID 声明参数、执行费用和作用。跨扫描保留状态，读回执后再决定下一步。 |

### 方块实体接入

**低压电缆供电**　让方块实体直接实现 [EnergyPort](src/main/java/io/github/muxue1230/mi/api/energy/EnergyPort.java)。下面是一个能存 1,000 J 的直流用电端。把 `energy` 和设备的其他持久字段一起读写。将创造发电机切换到直流，依次放置发电机、`mi:lv_cable` 和设备，运行一个电网周期后检查 `energy`。

```java
private long energy;
public EnergyMedium medium() { return EnergyMedium.ELECTRIC; }
public VoltageTier tier() { return VoltageTier.LV; }
public CurrentType currentType() { return CurrentType.DC; }
public long acceptable() { return Math.max(0, 1000 - energy); }
public long available() { return 0; }
public long insert(long joules, boolean simulate) {
    long n = Math.clamp(joules, 0, acceptable());
    if (!simulate && n > 0) {
        energy += n;
        setChanged();
    }
    return n;
}
public long extract(long joules, boolean simulate) { return 0; }
```

电网按焦耳结算。电压要匹配，交直流通用的设备可沿用 `currentType()` 默认值。电端必须提供电压等级，热端和机械端返回 `null`。发电时用 `available()` 报告可取量，在 `extract` 中扣除实际交付量。可收、可放两者同时为正时按储能调度，富余时充电，缺电时放电。模拟调用不得扣料、记账或发事件。休眠后恢复输出也不需要直接调用 Core 的网络类。

**按批次收发**　假设设备每次只接收 16 J 的整数倍，在上例的 `insert` 中将 `n` 向下取整为 `n / 16 * 16`。无论是否模拟，传入 15 J 都返回 0，传入 31 J 最多返回 16。电网会按分到该端的数额再次模拟，附属电源按实际可交付量结算。模拟不预留能量，接收和提取时始终检查实际返回值。

**分面、储能和传动轴（0.10.0）**　如果上面的设备只允许从背后接电，再实现 `EnergyPort.Sided`。方向从设备朝外看。返回 `null` 会关闭该面。多个面共用一份库存时返回同一对象，电网只分配一次。

```java
@Override public EnergyPort energyPort(Direction side) {
    return side == Direction.SOUTH ? this : null;
}
```

蓄电池可以实现 `EnergyPort.Storage`。电量为零或充满时仍按储能处理，两块电池之间不会空转搬电。电动机可以让背面返回电端、正面返回 `EnergyPort.Rotary`。轴端在 `rpm()` 给出空载转速，在 `maxTorque()` 给出堵转扭矩。负载用 `loadTorque()` 提交需求并从 `onRotation(rpm)` 接收转速，电动机用 `onLoad(torque)` 读取负载。断轴后心跳会停止，设备应让过期读数失效。结算仍以 `insert` 和 `extract` 的实际返回值为准。

**物品和流体**　只实现 [ItemEndpoint](src/main/java/io/github/muxue1230/mi/api/port/ItemEndpoint.java) 的设备可以接漏斗、传送带和机械臂。`insert` 返回剩余物品，`extract` 返回取出的物品，`count` 供库存传感器查询。需要区分进出面时，在 0.10.0 中实现 `ItemEndpoint.Sided.itemEndpoint(side)`。Core 物流优先遵守该面的开关。没有分面接口时优先使用 NeoForge 的物品能力，拒收后不会再走第二条路径。整库快照与预留另用 `InventoryProvider`。

流体使用 [FluidEndpoint](src/main/java/io/github/muxue1230/mi/api/port/FluidEndpoint.java)，每面有不同用途时实现 `FluidEndpoint.Sided`。用 `TemperedFluid` 传递温度、压力、纯度，管内仍有压降和热损。如果端口需要限速，给各物品口、流体口分别提供 `PortRateLimit.Limited` 和稳定的 `TokenBucket`。共享桶会共享额度。查询库存和模拟传输不消耗额度，实际传输只扣一次。

**从附属查询设备（0.10.0）**　在服务器主线程用 [MiApi.ports()](src/main/java/io/github/muxue1230/mi/api/port/PortApi.java) 读取设备端口。例如机械臂在电源东面，电源接触的是机械臂西面。先检查介质、电压、交直流，下面的 `offered` 是电源已经备好的焦耳数，结算时只扣 `accepted`。

```java
var ports = MiApi.ports();
var arm = ports.energy(level, supplyPos.east(), EnergyMedium.ELECTRIC, Direction.WEST);
long accepted = 0;
if (arm != null && arm.tier() == VoltageTier.LV && arm.currentType().compatibleWith(CurrentType.AC)) {
    long fits = arm.insert(offered, true);
    if (fits > 0) accepted = arm.insert(fits, false);
}
```

同样可以调用 `ports.item(level, pos, side)` 和 `ports.fluid(level, pos, side)`。查询目标是设备端口，不能把导线、管段当作库存。未加载的区块、封闭面或介质不符会返回 `null`。每次操作重新查询，避免跨刻持有方块实体。普通箱子的快照与预留见下文。

**数据点**　实现 `DataLabeled` 和 `DataPointProvider`，给设备设置标签 `rack`，在 `writeDataPoints` 中写入 `sink.put("busy", stock > 0)`。接好数据线后，ST 读取 `rack.busy`，基础控制器可写 `IF rack.busy = 1 THEN SIGNAL 13`。数值和布尔量能参与运算，字符串可用网络监视器潜行右击查看。只读、无标签的提供者默认地址由坐标组成，例如 (2, 64, -5) 对应 `point_2_64_n5`。需要控制时实现 `ControlPoint`，其同名读数优先，未知字段返回 `NaN` 后再查数据点。

### 注册时机和库存事务

对于依赖 Core 已装好的服务，在 `FMLCommonSetupEvent.enqueueWork` 中注册一次。不要在每次进世界时重复注册全局条件或监听器。只保留不可变 ID，使用时再从当前服务端世界查找方块。不要让监听器长期持有玩家、世界、区块或旧库存视图。

1. 在服务端查 `view(level, pos, side)`。读取插件只能看到空位时，先核对区块是否加载、访问面和提供者优先级。比较物品要同时比较组件。
2. 用 `reserve(level, pos, template, count, ttlTicks)` 申请临时预留。预留只做记账，其他系统仍可能取走实物。重启或到期后重新查询，不能把预留 ID 当作存档中的货物。
3. 在原维度 `commit`，成功后接收返回的物品。短缺时检查结果中未能退回的物品，妥善安置后再重试。只读提供者会返回 `UNSUPPORTED`。放弃时在原维度 `release`，不要把失败的提交当成交付。即使只有一个调用方，也应在 0.8.0 上主动复制可变物品。

## 仓储与容器接入

以下示例使用 mi-api 0.9.0。世界访问和事件推送放在服务端主线程。服务端包括单人世界的内置服务器。

### 让货架驱动 PLC 和基础控制器

仓库在**真实转移成功后**调用原有的 `MiApi.storage().fire(new StorageEvent(kind, level, warehouse, transferred))`。传入实际转移的那一堆物品。模拟、拒收或零数量时不发事件。Core 自动转发给 PLC，同一次转移不要再手动调用 `postEvent`。

给接入信息线的货架控制器设置标签 `rack`，同一网络接入 PLC。烧录并运行下列 ST，让它先扫描一次，再通过存取口补 5 件、取 2 件。

```st
SCAN 1
VAR code : INT; qty : INT; product : INT; depth : INT; lost : INT; END_VAR
code := rack.mi_event;
qty := rack.mi_event_value;
product := rack.mi_event_item;
depth := rack.mi_event_depth;
lost := rack.mi_event_lost;
```

两次转移如果发生在同一轮扫描之间，接下来两轮依次读到 `(code, qty, depth) = (1, 5, 2)` 和 `(2, 2, 1)`。再下一轮无事件时各字段归零。物品编号与 `mi:item_id` 一致，只在本次运行中有效。基础控制器可以在同一网络上单独响应，不会抢走 PLC 的消息。

```text
IF rack.mi_event = 1 AND rack.mi_event_value = 5 THEN SIGNAL 15
IF rack.mi_event = 2 AND rack.mi_event_value = 2 THEN SIGNAL 6
```

每个读者从首次扫描到事件字段时开始接收。每次成功扫描对同一设备最多消费一条，同一轮的各字段属于同一条消息。每台来源设备只保留最近 32 条，`mi_event_lost` 报告该读者上次消费后错过的条数。断开并被扫描发现后再接线不会补发，重载世界也不会重放。发现丢失时重新读取实际库存。满仓判断应结合库存与容量，入库量只代表本次转移。

Java 侧可以独立监听，或为其他设备定义自己的正整数事件码。1、2 分别保留给入库、出库，0 表示无事件。订阅覆盖所有维度，按需过滤 `level()` 和 `source()`。下面的两个句柄应在设备挂载时保存，卸载时释放。

```java
StorageEvent.Listener onTransfer = this::onTransfer;
MiApi.storage().addListener(onTransfer);
Subscription events = MiApi.plc().subscribe(this::onDeviceEvent);

// 其他设备完成一次动作后，向其所在信息网报告读数。返回值不代表玩家程序已经处理。
MiApi.plc().postEvent(new PlcEvent(level, devicePos, 7, reading));

// 卸载时，使用原监听对象。重复关闭订阅不会影响其他订阅。
MiApi.storage().removeListener(onTransfer);
events.close();
```

### 从货架成员找到控制器

```java
var structures = MiApi.structures();
var owner = structures.structureAt(level, pos); // Optional<StructureRef>
var controller = owner.map(StructureRef::controllerPos);
var members = structures.membersAt(level, pos);
var rack = structures.logicAt(level, pos).filter(MyRackLogic.class::isInstance)
        .map(MyRackLogic.class::cast);
```

查询依赖 Core 多方块索引，单方块设备需先接入多方块框架。`owner` 包含结构定义 ID、控制器坐标和当前状态。`members` 是含控制器的不可变坐标快照。挂起时，已加载的成员和控制器仍可查询归属，成员快照中可能有未加载坐标。控制器卸载或结构失效后返回空。只有已成型且复验通过的结构返回逻辑。请只在当前调用中使用它，不要缓存或自行调用生命周期方法。

### 拆罐时交出整份流体

在 `StructureLogic.onDismantled` 中对每层调用一次 `drops.fluid(portion)`，其中 `portion` 是包含流体、mB、0.1 K、绝对 Pa 和纯度的 `TemperedFluid`。交出后清空对应库存。旧三参数重载仍可调用，只实现了旧签名的接收器会得到种类、数量与温度。

`MiApi.structures().onFluidSpill((level, controller, portion) -> { ... })` 在放置前报告整份流体，结束监听时关闭返回的 `Subscription`。这个通知包含气体和尾量，只供观察。每 1,000 mB 可放置一格液体源，仍受可用空间限制。`spilledFluidAt(level, pos)` 只返回原位保留的拆除源，流动格、自然水源或已被移除的源返回空。玩家用桶取走受支持的源时，桶会携带完整状态。

### 球罐超压与维修

每个罐持有一个 [VesselSafety](src/main/java/io/github/muxue1230/mi/api/fluid/VesselSafety.java)。下面的单流体示例使用 1.6 bar 额定压力、1.3 bar 整定压力和 100‰ 泄放比例。超过整定值时先按剩余空间确定接收量，再向下取整泄放 10%。高于额定压力时拒收来料，排空原有库存并锁定。

```java
private final VesselSafety safety = new VesselSafety();
private static final VesselSafety.FixedValve VALVE =
        new VesselSafety.FixedValve(Units.bar(1.6), Units.bar(1.3), 100);
private TemperedFluid stock = TemperedFluid.EMPTY;

long receive(TemperedFluid feed, long capacity, boolean simulate) {
    if (!stock.isEmpty() && feed.fluid() != stock.fluid()) return 0;
    var result = safety.receive(VALVE, feed, stock.amount(), capacity, simulate);
    if (!simulate) {
        if (result.action() == VesselSafety.Action.RUPTURE) stock = TemperedFluid.EMPTY;
        else stock = stock.mix(result.retained());
        // 此处由宿主记录 result.released() 对环境的影响，并在状态改变时置脏。
    }
    return result.consumed();
}
```

上游只扣 `consumed()`。破裂时它等于 0，`released()` 是旧库存量。模拟不会改动计数或锁定。维修成功后调用 `safety.repair()`，只解锁一次。将 `safety.save(tag)` 和 `safety.load(tag)` 用于原有的 `vented`、`ruptured` 字段，库存与退回上游的溢流量由宿主单独管理。需要区分区块恢复和实际维修时，重写 `StructureLogic.onResumed`，只重建缓存。

Core 分层罐用 `receiveTank`。有阀时气体按压比折算，液体降压，满罐继续超压进料时全部泄放。无阀传入整定压力 0，超过耐压后按现有 `VesselStrength` 判断阻塞或爆破，兼容 Physics 的强度实现。分层罐的 `vented` 只累计阀门排放，球罐的定比策略还会累计损毁时排空的库存。

## 兼容范围

- **0.8 系列基础约定**涵盖 `MiConstants.id`、模组命名空间、`unit` 的数值换算和饱和运算、`EnergyPort` 现有必选方法、`DataPointProvider` 与 `DataPointSink`。补丁保持既有调用方式。对外部实现者增加能力时提供默认方法或单独接口。
- **实验接口**以 `@ApiStatus.Experimental` 标记为准，包括库存、仓储、房间、PLC 以及电流类型等。保留 0.8.0 现有签名并执行回归测试。跨次版本仍应读[变更记录](../CHANGELOG-api.md)并复测。其余领域接口按用例验证，未作全面冻结。
- **实现细节**包括 `MiApi.Internal`、标有 `@ApiStatus.Internal` 的成员和 `mi-core` 等实现模块。普通衍生模组不应安装或替换 Core 的服务。注册自己提供的内容即可。
- **世界数据**使用自有命名空间、独立数据版本和逐步迁移。避免保存枚举序号、Java 类名或运行时对象引用。读旧存档时对缺少的字段给出兼容默认值。新旧版本混用前备份存档，在副本中测试重启和区块重载。

## 在 Core 仓库中验证

```sh
./gradlew :mi-api:unitTest :mi-neoforge:runGameTestServer
```

兼容测试离线比对已发布 JAR 的 [0.8.0 类型清单](src/test/resources/compat/mi-api-0.8.0.txt)和 [0.9.0 增量](src/test/resources/compat/mi-api-0.9.0.additions.txt)。检查现有类型、字段、方法、泛型声明、编译期常量和枚举顺序，阻止给原有类型新增必实现方法。清单记录的内部符号仅用于发现意外改动。行为和存档语义还需游戏测试验证。不要用本次构建的输出直接覆盖基线。

### 和 Physics 联测

CI 固定使用 [Physics 341f9f95](https://github.com/MuXue1230-owo/ModernIndustry-Physics/commit/341f9f95df734305085414548b563463a009b46b521e2eeedbe2301c8a52de25)，避免两边同时开发时把不匹配的版本当成 API 回归。使用这个提交构建的 `mi-physics-neoforge-0.0.1.jar`，在 Core 根目录运行以下命令。

```sh
./gradlew :mi-neoforge:runGameTestServer "-Pmi_test_physics_jar=/absolute/path/to/mi-physics-neoforge-0.0.1.jar"
```

检查日志出现 `mi_physics:production/v2`，并确认 `mi_quality` 的必需测试全部通过。这个入口会加载真正的 Physics，验证包括品位、磨损、压力和分级出料在内的工况。蓝冰示例则验证仓储条件注册、环境判断和 PLC 读数。它不覆盖独立 Storage 模组的库房、持久化或跨区块物流。

### 和 Storage 联测

在独立开发实例中准备好与 Minecraft 1.21.1 匹配的 Storage JAR。在 Core 根目录加入它的路径，可同时带上蓝冰示例。

```sh
./gradlew -p mi-api/examples/icebox jar
./gradlew :mi-neoforge:runGameTestServer "-Pmi_test_storage_jar=/absolute/path/to/storage.jar" "-Pmi_test_icebox_jar=mi-api/examples/icebox/build/libs/mi-icebox-1.1.0.jar"
```

检查日志中的 `[MI-COMPAT-RUN] Storage provider` 和三条 `[MI-COMPAT-RUN] IceboxGameTests`。装有 `mi_storage` 时，还应看到 `Storage rack + access port -> PLC: 1 + 5 in, 2 out, 4 left`。这项测试放置实际货架和存取口，先建托再补货，校验库存、模拟操作和 PLC 程序每次读到的数量。没有 Storage 文件时可单独运行[独立附属示例](examples/icebox/README.md)，检查低压供电、PLC 读写、设备存盘与蓝冰指令回执。

做端到端验收时，用 Storage 的真实入库口分别投入带自定义名的蓝冰与普通蓝冰，核对封闭、温度达标与超温三种情况。再按原物品组件预留和提取，确认入出库事件各对应一次实际转移。对未提取的批次保存、卸载区块、重读后再查数量。只通过注册检查仍需完成这些验证。Physics 使用专用测试世界，请单独运行。
