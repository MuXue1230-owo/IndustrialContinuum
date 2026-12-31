package io.github.muxue1230.mi.machines;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.core.registry.MiRegistries;
import io.github.muxue1230.mi.machines.transport.ConveyorBlock;
import io.github.muxue1230.mi.machines.transport.FreightDockBlock;
import io.github.muxue1230.mi.machines.transport.CraneBlock;
import io.github.muxue1230.mi.machines.transport.BulkHandlingBlock;
import io.github.muxue1230.mi.machines.transport.BulkRunBlock;
import io.github.muxue1230.mi.machines.transport.BulkSiloBlock;
import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import net.minecraft.world.level.block.Block;
import io.github.muxue1230.mi.machines.transport.RoboticArmBlock;
import io.github.muxue1230.mi.platform.MiPlatform;
import io.github.muxue1230.mi.platform.RegistryRef;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** 物流（主规格 5.3 MVP）：传送带、分拣器、机械臂、物流漏斗。 */
public final class MiTransport {
    public static final RegistryRef<ConveyorBlock> CONVEYOR = MiControl.register("conveyor",
            () -> new ConveyorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5f, 3f)
                    .sound(SoundType.METAL).noOcclusion(), false));
    /** 快速传送带：4 tick 一格（5 格/秒）。 */
    public static final RegistryRef<ConveyorBlock> FAST_CONVEYOR = MiControl.register("fast_conveyor",
            () -> new ConveyorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(1.5f, 3f)
                    .sound(SoundType.METAL).noOcclusion(), false, 4));
    /** 极速传送带：2 tick 一格（10 格/秒）。 */
    public static final RegistryRef<ConveyorBlock> EXPRESS_CONVEYOR = MiControl.register("express_conveyor",
            () -> new ConveyorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE).strength(1.5f, 3f)
                    .sound(SoundType.METAL).noOcclusion(), false, 2));
    public static final RegistryRef<ConveyorBlock> UPHILL = MiControl.register("inclined_conveyor",
            () -> new ConveyorBlock(MiControl.props().noOcclusion(), false, 10, 1));
    public static final RegistryRef<ConveyorBlock> DOWNHILL = MiControl.register("declined_conveyor",
            () -> new ConveyorBlock(MiControl.props().noOcclusion(), false, 8, -1));
    public static final RegistryRef<ConveyorBlock> SORTER = MiControl.register("sorter",
            () -> new ConveyorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5f, 3f)
                    .sound(SoundType.METAL).noOcclusion(), true));
    public static final RegistryRef<RoboticArmBlock> ROBOTIC_ARM = MiControl.register("robotic_arm",
            () -> new RoboticArmBlock(MiControl.props().noOcclusion()));

    /** 物流漏斗：容器与传送带之间的出入口。 */
    public static final RegistryRef<io.github.muxue1230.mi.machines.transport.FunnelBlock> FUNNEL = MiControl.register("item_funnel",
            () -> new io.github.muxue1230.mi.machines.transport.FunnelBlock(MiControl.props().noOcclusion()));

    public static final RegistryRef<io.github.muxue1230.mi.machines.transport.AssemblyBenchBlock> HAND_ASSEMBLY_BENCH = MiControl.register("hand_assembly_bench",
            () -> new io.github.muxue1230.mi.machines.transport.AssemblyBenchBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.5f).sound(SoundType.WOOD).noOcclusion()));

    /** 手摇破碎台（T0，不用电）。 */
    public static final RegistryRef<io.github.muxue1230.mi.machines.transport.HandCrusherBlock> HAND_CRUSHER = MiControl.register("hand_crusher",
            () -> new io.github.muxue1230.mi.machines.transport.HandCrusherBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                    .strength(2.5f).sound(SoundType.STONE).requiresCorrectToolForDrops().noOcclusion()));

    public static final RegistryRef<BlockEntityType<ConveyorBlock.ConveyorBlockEntity>> CONVEYOR_BLOCK_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("conveyor", () -> MiPlatform.get().createBlockEntityType(
                    ConveyorBlock.ConveyorBlockEntity::new, CONVEYOR.get(), FAST_CONVEYOR.get(), EXPRESS_CONVEYOR.get(), SORTER.get(), UPHILL.get(), DOWNHILL.get()));
    public static final RegistryRef<BlockEntityType<RoboticArmBlock.ArmBlockEntity>> ARM_BLOCK_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("robotic_arm", () -> MiPlatform.get().createBlockEntityType(
                    RoboticArmBlock.ArmBlockEntity::new, ROBOTIC_ARM.get()));

    public static final RegistryRef<BlockEntityType<io.github.muxue1230.mi.machines.transport.AssemblyBenchBlock.BenchBlockEntity>> BENCH_BLOCK_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("hand_assembly_bench", () -> MiPlatform.get().createBlockEntityType(
                    io.github.muxue1230.mi.machines.transport.AssemblyBenchBlock.BenchBlockEntity::new, HAND_ASSEMBLY_BENCH.get()));

    public static final RegistryRef<BlockEntityType<io.github.muxue1230.mi.machines.transport.HandCrusherBlock.CrusherBlockEntity>> HAND_CRUSHER_BLOCK_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("hand_crusher", () -> MiPlatform.get().createBlockEntityType(
                    io.github.muxue1230.mi.machines.transport.HandCrusherBlock.CrusherBlockEntity::new, HAND_CRUSHER.get()));

    public static final RegistryRef<BlockEntityType<io.github.muxue1230.mi.machines.transport.FunnelBlock.FunnelBlockEntity>> FUNNEL_BLOCK_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("item_funnel", () -> MiPlatform.get().createBlockEntityType(
                    io.github.muxue1230.mi.machines.transport.FunnelBlock.FunnelBlockEntity::new, FUNNEL.get()));

    public static final RegistryRef<BulkHandlingBlock> BUCKET = drive("bucket_elevator", BulkHandlingBlock.Kind.ELEVATOR);
    public static final RegistryRef<BulkHandlingBlock> SCREW = drive("screw_conveyor", BulkHandlingBlock.Kind.SCREW);
    public static final RegistryRef<BulkHandlingBlock> PNEUMATIC = drive("pneumatic_conveyor", BulkHandlingBlock.Kind.AIR);
    public static final RegistryRef<BulkHandlingBlock> SCALE = drive("weigh_feeder", BulkHandlingBlock.Kind.SCALE);
    public static final RegistryRef<ProfiledBlock> BUCKET_SEGMENT = MiControl.register("bucket_elevator_segment",
            () -> new ProfiledBlock(MiControl.props().noOcclusion(), BlockProfile.fixed(
                    Block.box(2,0,3,14,16,13), Block.box(1,0,2,15,2,14), Block.box(1,14,2,15,16,14),
                    Block.box(4,3,2,12,13,14), Block.box(4,4,1,12,6,3), Block.box(4,9,1,12,11,3))));
    public static final RegistryRef<BulkRunBlock> SCREW_FLIGHT = MiControl.register("screw_flight",
            () -> new BulkRunBlock(MiControl.props().noOcclusion()));
    public static final RegistryRef<BulkRunBlock> AIR_DUCT = MiControl.register("pneumatic_duct",
            () -> new BulkRunBlock.Duct(MiControl.props().noOcclusion()));
    public static final RegistryRef<BulkSiloBlock> SILO = MiControl.register("bulk_silo",
            () -> new BulkSiloBlock(MiControl.props().noOcclusion()));

    public static final RegistryRef<BlockEntityType<BulkHandlingBlock.Head>> BULK_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("bulk_drive", () -> MiPlatform.get().createBlockEntityType(
                    BulkHandlingBlock.Head::new, BUCKET.get(), SCREW.get(), PNEUMATIC.get(), SCALE.get()));
    public static final RegistryRef<BlockEntityType<BulkSiloBlock.Bin>> SILO_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("bulk_silo", () -> MiPlatform.get().createBlockEntityType(
                    BulkSiloBlock.Bin::new, SILO.get()));

    private static RegistryRef<BulkHandlingBlock> drive(String name, BulkHandlingBlock.Kind kind) {
        return MiControl.register(name, () -> new BulkHandlingBlock(MiControl.props().noOcclusion(), kind));
    }

    public static final RegistryRef<FreightDockBlock> DOCK = MiControl.register("loading_dock",
            () -> new FreightDockBlock(MiControl.props().noOcclusion(), false));
    public static final RegistryRef<FreightDockBlock> LADLE_STAND = MiControl.register("ladle_stand",
            () -> new FreightDockBlock(MiControl.props().noOcclusion(), true));
    public static final RegistryRef<CraneBlock> BRIDGE = MiControl.register("bridge_crane",
            () -> new CraneBlock(MiControl.props().noOcclusion(), false));
    public static final RegistryRef<CraneBlock> GANTRY = MiControl.register("gantry_crane",
            () -> new CraneBlock(MiControl.props().noOcclusion(), true));
    public static final RegistryRef<CraneBlock.Rail> CRANE_RAIL = MiControl.register("crane_rail",
            () -> new CraneBlock.Rail(MiControl.props().noOcclusion()));
    public static final RegistryRef<ProfiledBlock> GANTRY_LEG = MiControl.register("gantry_leg",
            () -> new ProfiledBlock(MiControl.props().noOcclusion(), BlockProfile.fixed(
                Block.box(2,0,2,14,2,14), Block.box(2,14,2,14,16,14), Block.box(4,2,4,12,14,12))));
    public static final RegistryRef<BlockEntityType<FreightDockBlock.Dock>> DOCK_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("freight_dock", () -> MiPlatform.get().createBlockEntityType(
                    FreightDockBlock.Dock::new, DOCK.get(), LADLE_STAND.get()));
    public static final RegistryRef<BlockEntityType<CraneBlock.Hoist>> CRANE_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("crane_hoist", () -> MiPlatform.get().createBlockEntityType(
                    CraneBlock.Hoist::new, BRIDGE.get(), GANTRY.get()));

    private MiTransport() {}

    public static void init() {
        MiConstants.id("transport");
    }
}
