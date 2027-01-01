package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.machine.WearView;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.core.machine.WearState;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.machines.*;
import io.github.muxue1230.mi.machines.control.BasicControllerBlock;
import io.github.muxue1230.mi.machines.control.SensorBlock;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import io.github.muxue1230.mi.machines.line.LineStationLogic;
import io.github.muxue1230.mi.machines.logic.GasTurbineLogic;
import io.github.muxue1230.mi.machines.logic.MiningRigLogic;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import io.github.muxue1230.mi.machines.port.MaintenancePortBlockEntity;
import io.github.muxue1230.mi.machines.power.ChunkLoaderBlock;
import io.github.muxue1230.mi.machines.power.EnergyStorageBlock;
import io.github.muxue1230.mi.machines.power.WaterPumpBlock;
import io.github.muxue1230.mi.machines.transport.FunnelBlock;
import io.github.muxue1230.mi.machines.world.DepositFeature;
import io.github.muxue1230.mi.machines.world.OreDeposits;
import io.github.muxue1230.mi.machines.world.OilReservoirs;
import io.github.muxue1230.mi.material.MiMaterials;
import io.github.muxue1230.mi.multiblock.StructureRegistry;
import io.github.muxue1230.mi.multiblock.Transform;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import io.github.muxue1230.mi.multiblock.world.StructureWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Builds the equipment once in a remote deposit region of the otherwise empty test level.
 * After commissioning only the level's own machines, conveyors, hoppers and PLCs change the factory.
 */
final class FactoryLine {
    private static final int ORE_WIDTH = 5;
    private static final TicketType<ChunkPos> STARTUP = TicketType.create("mi_factory", Comparator.comparingLong(ChunkPos::toLong));
    private static final Direction FRONT = Direction.NORTH;
    private final ServerLevel world;
    private final boolean selfSupply = Boolean.getBoolean("mi.factorySelfSupply");
    private static final int PRIMING_FUEL = 1_000;
    private FluidPortBlockEntity fieldFuel, gasOut, wash, cooling, superalloy;
    private FactoryWorkshop workshop;
    private Container shells, returnedRoll, steelInput, salvageInput, slag;
    private static final int BLADE_BATCHES = 8;
    private final List<FluidPortBlockEntity> waterConsumers = new ArrayList<>();
    private long extractedAtStart;
    private long commissionedFuel;
    private final BlockPos origin;
    private final ChunkPos home;
    private final Set<BlockPos> reserved = new HashSet<>();
    private final Map<BlockPos, Block> loads = new LinkedHashMap<>();
    private final List<BlockPos> data = new ArrayList<>(), lv = new ArrayList<>(), mv = new ArrayList<>();
    private final Map<String, ControllerBlockEntity> machines = new LinkedHashMap<>();
    private final Map<String, MaintenancePortBlockEntity> service = new HashMap<>();
    private final Map<String, FunnelBlock.FunnelBlockEntity> transport = new LinkedHashMap<>();
    private final List<EnergyStorageBlock.StorageBlockEntity> storage = new ArrayList<>();
    private final Map<String, PlcBlockEntity> controls = new LinkedHashMap<>();
    private final Map<String, WearView> parts = new LinkedHashMap<>();
    private final Map<String, Long> initialDamage = new LinkedHashMap<>();
    private final Map<String, Integer> spareCounts = new LinkedHashMap<>();
    private int ore;
    private MiningRigLogic rig;
    private WaterPumpBlock.PumpBlockEntity pump;
    private FluidPortBlockEntity drained, reagent, gas, fuel, reserve, molten;
    private ChunkLoaderBlock.LoaderBlockEntity loader;
    private BarrelBlockEntity dock;
    private PlcBlockEntity orders;
    private final List<String> events = new ArrayList<>();
    private final Set<String> serviced = new LinkedHashSet<>();
    private final Set<Integer> delivered = new LinkedHashSet<>();
    private long minStored = Long.MAX_VALUE, maxStored, firstStored;
    private int late, poweredTicks, peakPlates;
    private boolean flooded, generated;

    FactoryLine(ServerLevel world) {
        this.world = world;
        var deposit = select(world.getSeed());
        origin = deposit.center().offset(-2, 0, -2);
        home = new ChunkPos(origin);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            var chunk = new ChunkPos(home.x + dx, home.z + dz);
            world.getChunkSource().addRegionTicket(STARTUP, chunk, 2, chunk);
        }
        events.add("world seed=" + world.getSeed() + " hematite=" + deposit.center().toShortString()
                + " grade=" + deposit.grade() + " radius=" + deposit.radius());
    }

    // Pick a natural grade II core. Each of these real ore blocks yields one unit before processing.
    private OreDeposits.Deposit select(long seed) {
        var type = OreDeposits.HEMATITE;
        for (int z = 10; z < 410; z++) for (int x = 10; x < 110; x++) {
            var d = OreDeposits.inRegion(seed, type, x, z);
            if (d == null || d.grade() != 2 || d.center().getY() < 10) continue;
            int cx = d.center().getX() & 15, cz = d.center().getZ() & 15;
            if (cx < 6 || cx > 12 || cz < 6 || cz > 12) continue;
            int count = 0;
            for (var p : BlockPos.betweenClosed(d.center().offset(-2, -1, -2), d.center().offset(2, 0, 2))) {
                if (OreDeposits.noise(seed, type.salt(), p.getX(), p.getY(), p.getZ())
                        < d.fill(p.getX(), p.getY(), p.getZ())) count++;
            }
            if (count < 24 || count > 30) continue;
            if (selfSupply) {
                var cp = new ChunkPos(d.center().offset(9, 0, -12));
                var well = OilReservoirs.at(world, cp);
                if (well == null || well.reserve() < 1_000_000 || well.extracted() != 0) continue;
                events.add("natural_well=" + cp + " reserve_mB=" + well.reserve());
            }
            return d;
        }
        throw new IllegalStateException("No suitable grade II hematite deposit");
    }

    private BlockPos p(int x, int y, int z) { return origin.offset(x, y, z); }

    private void deposit() {
        for (var pos : BlockPos.betweenClosed(p(0, -1, 0), p(ORE_WIDTH - 1, 0, ORE_WIDTH - 1))) {
            world.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        }
        expect(MiWorldGen.DEPOSIT.get().place(new DepositFeature.Config("hematite"), world,
                world.getChunkSource().getGenerator(), world.random, origin), "Ore feature produced no blocks");
        for (var pos : BlockPos.betweenClosed(p(0, -1, 0), p(ORE_WIDTH - 1, 0, ORE_WIDTH - 1))) {
            if (world.getBlockState(pos).is(MiBlocks.HEMATITE_ORE.get())) ore++;
        }
        expect(ore >= 24 && ore <= 30, "Wrong deposit yield " + ore);
        events.add("ore=" + ore);
    }

    private void place(BlockPos pos, Block block) {
        expect(world.setBlock(pos, block.defaultBlockState(), 3), "Cannot place " + block + " at " + pos.subtract(origin));
    }

    private ControllerBlockEntity machine(String name, String type, int x, int y, int z, int... segments) {
        var def = StructureRegistry.INSTANCE.get(MiConstants.id(type)).orElseThrow();
        var transform = new Transform(FRONT, false);
        var pos = p(x, y, z);
        for (var c : def.layout(segments)) {
            var at = transform.apply(pos, c.x(), c.y(), c.z());
            expect(reserved.add(at) && world.isEmptyBlock(at), "Overlapping " + name + " at " + at.subtract(origin));
            world.setBlock(at, MultiblockGameTests.stateFor(c.matcher(), FRONT), 3);
        }
        var be = (ControllerBlockEntity) Objects.requireNonNull(world.getBlockEntity(pos), name);
        be.setLabel("mill_" + name);
        machines.put(name, be);
        return be;
    }

    private void form(String name) {
        var be = machines.get(name);
        expect(be.tryForm(null, true), name + " structure " + be.lastErrors());
    }

    private FluidPortBlockEntity fluid(int x, int y, int z, boolean input) {
        var at = p(x, y, z);
        place(at, input ? MiLogistics.FLUID_INPUT_PORT.get() : MiLogistics.FLUID_OUTPUT_PORT.get());
        return (FluidPortBlockEntity) world.getBlockEntity(at);
    }

    private static void supply(FluidPortBlockEntity port, Fluid type, int amount) {
        expect(port.tank().fill(type, amount, Temperature.AMBIENT, false) == amount, "Supply " + type);
    }

    private void item(int x, int y, int z, boolean input) {
        place(p(x, y, z), input ? MiLogistics.ITEM_INPUT_PORT.get() : MiLogistics.ITEM_OUTPUT_PORT.get());
    }

    private void maintenance(String target, int x, int y, int z) {
        var at = p(x, y, z);
        place(at, MiControl.MAINTENANCE_PORT.get());
        service.put(target, (MaintenancePortBlockEntity) world.getBlockEntity(at));
    }

    private void spares(String machine, String id, ItemLike item, int count) {
        if (selfSupply) {
            spareCounts.put(machine + "." + id, 0);
            return;
        }
        var port = service.get(machine);
        var stack = new ItemStack(item, count);
        expect(port.insertExternal(stack, false).isEmpty(), "Spare rejected " + machine + "." + id);
        spareCounts.put(machine + "." + id, count);
    }

    private void wearIn() {
        for (var entry : machines.entrySet()) {
            if (!(entry.getValue().logic() instanceof WearView.Provider provider)) continue;
            for (var part : provider.wearParts()) {
                var id = entry.getKey() + "." + part.name();
                expect(spareCounts.containsKey(id), "Uncovered wear part " + id);
                // Commission a used line. Apply real damage once, keep the stock lifetimes and exchange times.
                if (part instanceof WearState state) state.damageFraction(0.97);
                else if (entry.getValue().logic() instanceof LineStationLogic station) {
                    var roll = station.rollStack();
                    roll.setDamageValue(roll.getMaxDamage() * 97 / 100);
                } else throw new IllegalStateException("Unknown maintenance part " + id);
                expect(part.remaining() > 0 && part.remaining() < 0.05, "Initial wear " + id + " " + part.remaining());
                parts.put(id, part);
                initialDamage.put(id, part.damage());
                events.add("part=" + id + " damage=" + part.damage() + "/" + part.capacity() + " spare=" + spareCounts.get(id));
            }
        }
        expect(parts.size() == 6 && parts.keySet().equals(spareCounts.keySet()), "Wear inventory " + parts.keySet());
    }

    private void electric(BlockPos at, boolean medium) {
        loads.put(at, medium ? MiPower.MV_CABLE.get() : MiPower.LV_CABLE.get());
        (medium ? mv : lv).add(at);
    }

    private void power(int x, int y, int z, boolean medium) {
        place(p(x, y, z), medium ? MiPower.MV_ENERGY_PORT.get() : MiPower.LV_ENERGY_PORT.get());
        electric(p(x, y, z), medium);
    }

    private void motor(int x, int y, int z, Direction side) {
        var port = p(x, y, z);
        place(port, MiPower.SHAFT_PORT.get());
        var shaft = port.relative(side);
        world.setBlock(shaft, ProcessGameTests.line(MiPower.SHAFT.get(), side.getAxis()), 3);
        var motor = shaft.relative(side);
        place(motor, MiPower.ELECTRIC_MOTOR.get());
        electric(motor, false);
    }

    private void generation() {
        var turbine = machine("drive", "gas_turbine", 9, 19, -3, 4);
        fuel = fluid(10, 19, -3, true);
        reserve = fluid(9, 20, selfSupply ? -3 : 4, true);
        fluid(8, 19, -3, false);
        maintenance("drive", 9, 20, selfSupply ? 4 : -3);
        place(p(10, 19, 4), MiPower.MV_ENERGY_OUTPUT_PORT.get());
        electric(p(10, 19, 4), true);
        place(p(8, 19, 4), MiPower.LV_ENERGY_OUTPUT_PORT.get());
        electric(p(8, 19, 4), false);
        form("drive");
        data.add(turbine.getBlockPos());
        // Keep a second full inlet for the loader and PLCs between orders in the 240k run.
        if (selfSupply) supply(reserve, MiFluids.FUEL_OIL.get(), PRIMING_FUEL);
        else {
            supply(fuel, MiFluids.FUEL_OIL.get(), 16_000);
            supply(reserve, MiFluids.FUEL_OIL.get(), 16_000);
        }
        spares("drive", "blades", MiItems.SUPERALLOY_TURBINE_BLADE.get(), 16);
        spares("drive", "generator", MiBlocks.COPPER_COIL.get(), 8);
        // Black start on finite reserves. A full blade casting run precedes both turbine exchanges.
        bank(6, 12, false);
        bank(12, selfSupply ? 4 : 2, true);
        if (selfSupply) {
            bank(5, 12, false);
            bank(7, 12, false);
        }
        var loc = p(1, 18, 1);
        expect(new ChunkPos(loc).equals(home), "Loader not in deposit chunk");
        place(loc, MiPower.CHUNK_LOADER.get());
        loader = (ChunkLoaderBlock.LoaderBlockEntity) world.getBlockEntity(loc);
        electric(loc, false);
    }

    private void bank(int x, int height, boolean medium) {
        for (int i = 0; i < height; i++) {
            var at = p(x, 15 + i, 5);
            expect(world.isEmptyBlock(at), "Storage overlaps " + at.subtract(origin));
            place(at, medium ? MiPower.MV_SUPERCAPACITOR.get() : MiPower.LV_SUPERCAPACITOR.get());
            var bank = (EnergyStorageBlock.StorageBlockEntity) world.getBlockEntity(at);
            bank.setStored(medium ? 2_500_000 : 450_000);
            storage.add(bank);
            electric(at, medium);
        }
    }

    /** A normal source pool and a powered pump. There is no tank mutation after construction. */
    private void waterSupply(FluidPortBlockEntity sink, Direction side) {
        var at = sink.getBlockPos().relative(side);
        var pool = at.below();
        expect(world.isEmptyBlock(at) && world.isEmptyBlock(pool), "Water intake space " + at.subtract(origin));
        for (var dir : Direction.values()) {
            if (dir == Direction.UP) continue;
            var wall = pool.relative(dir);
            if (world.isEmptyBlock(wall)) {
                expect(!reserved.contains(wall), "Inside machine " + wall.subtract(origin));
                place(wall, Blocks.STONE);
            }
        }
        place(at, MiPower.WATER_PUMP.get());
        electric(at, false);
        place(pool, Blocks.WATER);
        waterConsumers.add(sink);
    }

    /** The old parts leave outside faces. The arc furnace has its own charge port for returned metal. */
    private void workshop() {
        workshop = new FactoryWorkshop(world, origin);
        workshop.cell("picks", service.get("rig").getBlockPos(), Direction.WEST, Direction.WEST, " S SRS R ", 1);
        workshop.cell("jaws", service.get("crusher").getBlockPos(), Direction.WEST, Direction.WEST, "IFIIFI   ", 1);
        workshop.cell("roll", service.get("stand").getBlockPos(), Direction.SOUTH, Direction.SOUTH, "SBS      ", 1);
        workshop.cell("coils", service.get("drive").getBlockPos(), Direction.UP, Direction.EAST, "CCCCICCCC", 4);
        workshop.cells().forEach((name, cell) -> {
            plc(name, cell.plc(), false);
            data.add(cell.supply());
            data.add(cell.tray());
        });

        machine("foundry", "precision_casting", 9, 25, 1);
        superalloy = fluid(8, 25, 1, true);
        var alloy = MiMaterials.fluid(MiConstants.id("superalloy"), MiConstants.id("molten")).orElseThrow().get();
        int charge = BLADE_BATCHES * 288;
        expect(superalloy.tank().fill(alloy, charge, Temperature.ofCelsius(1450), false) == charge, "Blade alloy");
        item(10, 25, 1, true);
        shells = (Container) world.getBlockEntity(p(10, 25, 1));
        shells.setItem(0, new ItemStack(MiItems.CERAMIC_SHELL.get(), BLADE_BATCHES));
        item(9, 25, 3, false);
        power(9, 26, 3, true);
        form("foundry");
        workshop.route(p(9, 25, 4), Direction.DOWN, 4);

        funnel("old_picks", -1, 45, -1, Direction.SOUTH, MiItems.WORN_CUTTER_PICK.get());
        workshop.route(p(-1, 45, -2), Direction.DOWN, 3);
        workshop.route(p(-1, 42, -2), Direction.WEST, 4);
        funnel("old_jaws", 0, 36, -2, Direction.UP, MiItems.WORN_JAW_PLATE.get());
        workshop.route(p(0, 35, -2), Direction.WEST, 5);
        workshop.route(p(-5, 42, -2), Direction.DOWN, 13);
        workshop.route(p(-5, 29, -2), Direction.SOUTH, 6);
        workshop.route(p(-5, 29, 4), Direction.EAST, 2);
        workshop.route(p(-3, 29, 4), Direction.DOWN, 10);
        funnel("old_blades", 9, 20, 5, Direction.NORTH, MiItems.WORN_TURBINE_BLADE.get());
        workshop.route(p(9, 20, 6), Direction.WEST, 12);
        workshop.route(p(-3, 20, 6), Direction.NORTH, 2);

        // A 97%-worn roll is still a usable tool, not two units of remeltable scrap.
        funnel("old_roll", -6, 18, 10, Direction.DOWN, MiLine.FLAT_ROLL.get());
        transport.get("old_roll").setFilter(ItemStack.EMPTY);
        place(p(-6, 19, 10), Blocks.BARREL);
        returnedRoll = (Container) world.getBlockEntity(p(-6, 19, 10));
        events.add("workshop steel_ingots=5 steel_rods=2 iron_blocks=1 iron_ingots=8 copper_ingots=32 flint=2"
                + " alloy_mB=" + charge + " shells=" + BLADE_BATCHES + " preloaded_spares=0");
    }

    private static int total(Container container) {
        int count = 0;
        for (int i = 0; i < container.getContainerSize(); i++) count += container.getItem(i).getCount();
        return count;
    }

    private void verifyWorkshop() {
        workshop.verify(events);
        expect(shells.isEmpty() && superalloy.tank().isEmpty(), "Uncast blades");
        expect(transport.get("old_picks").moved() == 4 && transport.get("old_jaws").moved() == 2
                && transport.get("old_blades").moved() == 16 && transport.get("old_roll").moved() == 1,
                "Wrong return counts");
        expect(total(returnedRoll) == 1 && returnedRoll.getItem(0).is(MiLine.FLAT_ROLL.get())
                && returnedRoll.getItem(0).getDamageValue() == initialDamage.get("stand.roll"), "Roll lost its wear");
        expect(steelInput.isEmpty() && salvageInput.isEmpty() && molten.tank().isEmpty()
                && transport.get("steel_feed").moved() == 36 && total(slag) == 10
                && slag.getItem(0).is(MiItems.SLAG.get()),
                "Unbalanced arc furnace charge or slag: " + total(steelInput) + "/" + total(salvageInput) + "/" + total(slag));
        expect(plates() == 58 && peakPlates == 58, "Expected exactly 36 primary and 22 recycled plates");
        events.add("recovery sponge=36 picks=4 jaws=2 blades=16 roll_retained=1 slag=10 primary_plates=36 recycled_plates=22");
    }

    private void supplyPlant() {
        machine("well", "oil_pump", 11, 19, -10);
        power(12, 19, -10, false);
        fluid(11, 19, -8, false);
        place(p(10, 19, -10), MiLogistics.FLUID_BYPRODUCT_PORT.get());
        gasOut = (FluidPortBlockEntity) world.getBlockEntity(p(10, 19, -10));
        form("well");
        extractedAtStart = well().extracted();
        for (int x : new int[]{10, 7}) {
            machine(x == 10 ? "coker" : "paste", "chemical_reactor", x, 19, -7);
            place(p(x, 19, -6), MiBlocks.AGITATOR.get());
            place(p(x, 20, -6), MiBlocks.HEATING_JACKET.get());
            power(x, 21, -7, true);
        }
        fluid(11, 19, -7, true);
        fieldFuel = fluid(10, 19, -5, false);
        place(p(9, 20, -6), MiLogistics.ITEM_BYPRODUCT_PORT.get());
        item(8, 20, -6, true);
        item(7, 19, -5, false);
        place(p(7, 19, -4), Blocks.BARREL);
        funnel("electrodes", 6, 19, -4, Direction.EAST, MiItems.CARBON_ELECTRODE.get());
        for (int x = 5; x > -4; x--) belt(x, -4, Direction.WEST);
        for (int z = -4; z <= 0; z++) belt(-4, z, Direction.SOUTH);
        funnel("service_return", -4, 19, 1, Direction.SOUTH, MiItems.CARBON_ELECTRODE.get());
        chute(-4, 2, 19, 17);
        world.setBlock(p(-4, 16, 2), Blocks.HOPPER.defaultBlockState()
                .setValue(BlockStateProperties.FACING_HOPPER, Direction.SOUTH), 3);
        waterSupply(fluid(9, 19, -7, true), Direction.NORTH);
        waterSupply(fluid(6, 19, -7, true), Direction.NORTH);
        place(p(10, 19, -4), MiLogistics.STEEL_FLUID_PIPE.get());
        form("coker");
        form("paste");
        waterSupply(wash, Direction.NORTH);
        waterSupply(cooling, Direction.SOUTH);
        wire(List.of(gasOut.getBlockPos(), gas.getBlockPos()), MiLogistics.STEEL_FLUID_PIPE.get());
        events.add("startup fuel_mB=" + PRIMING_FUEL + " stored_J=" + charge()
                + " gas_mB=0 process_water_mB=0 coke=0 electrodes_out=0");
    }

    private void belt(int x, int z, Direction facing) {
        var at = p(x, 19, z);
        expect(world.isEmptyBlock(at), "Belt collision " + at.subtract(origin));
        world.setBlock(at, MiTransport.CONVEYOR.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, facing), 3);
    }

    private OilReservoirs.Reservoir well() {
        return Objects.requireNonNull(OilReservoirs.at(world, new ChunkPos(machines.get("well").getBlockPos())));
    }

    private long extraction() { return well().extracted() - extractedAtStart; }

    private long burned() { return ((GasTurbineLogic) machines.get("drive").logic()).fuelBurned(); }

    private long stock() { return transport.get("electrodes").moved(); }

    private void verifySupply() {
        long made = burned() + fuelLeft() + fieldFuel.tank().amount() - PRIMING_FUEL;
        events.add("field crude_mB=" + extraction() + " fuel_mB=" + made + " burned_mB=" + burned()
                + " electrodes=" + stock() + " water_intakes=" + waterConsumers.size());
        expect(made >= 1200 && made % 300 == 0 && made / 300 * 1000 <= extraction(), "Field fuel balance");
        expect(burned() > PRIMING_FUEL && commissionedFuel <= PRIMING_FUEL, "Started but never sustained the turbine");
        expect(stock() >= 3 && stock() * 4L <= made / 300 && transport.get("service_return").moved() >= 3
                && serviced.contains("furnace.electrodes"), "Electrodes never reached the furnace");
        expect(waterConsumers.size() == 4 && waterConsumers.stream().allMatch(port -> port.tank().fluid() == Fluids.WATER),
                "No pumped process water");
        expect(reagent.tank().isEmpty() && gas.tank().fluid() == MiFluids.NATURAL_GAS.get(), "Magnetic separation or gas supply");
    }

    private void mining() {
        var be = machine("rig", "mining_rig", 0, 45, 0, 1);
        item(1, 45, 0, false);
        power(1, 45, 1, false);
        maintenance("rig", -1, 45, selfSupply ? 0 : 1);
        form("rig");
        data.add(be.getBlockPos());
        rig = (MiningRigLogic) be.logic();
        for (String axis : List.of("X", "Z")) {
            rig.writeControl(axis + "0", 0);
            rig.writeControl(axis + "1", ORE_WIDTH - 1);
        }
        rig.writeControl("YMIN", origin.getY() - 1);
        rig.writeControl("YMAX", origin.getY() + 2);
        spares("rig", "cutter_pick", MiItems.CUTTER_PICK.get(), 4);
        machine("sump", "fluid_tank", -3, 2, 0, 1);
        drained = fluid(-2, 2, 0, true);
        fluid(-4, 2, 0, false);
        form("sump");
        machines.get("sump").machine().turnOff(BasicControllerBlock.STOPPED_BY_PLC, world.getGameTime());
        var pit = p(0, 2, 0);
        for (var dir : Direction.Plane.HORIZONTAL) place(pit.relative(dir), Blocks.STONE);
        place(pit.below(), Blocks.STONE);
        place(pit, Blocks.WATER);
        place(pit.west(), MiPower.WATER_PUMP.get());
        pump = (WaterPumpBlock.PumpBlockEntity) world.getBlockEntity(pit.west());
        pump.setLabel("mill_drain");
        var installer = FakePlayerFactory.getMinecraft(world);
        expect(pump.guiButton(installer, 2), "Select drainage");
        for (int i = 0; i < Direction.EAST.get3DDataValue(); i++) expect(pump.guiButton(installer, 3), "Drain face");
        expect(pump.guiButton(installer, 4), "Drain authorization");
        data.add(pit.west());
        electric(pit.west(), false);
    }

    private void beneficiation() {
        var crusher = machine("crusher", "jaw_crusher", 1, 38, -3);
        item(1, 40, -2, true);
        item(1, 37, -3, false);
        motor(2, 37, -2, Direction.EAST);
        maintenance("crusher", 0, 37, -2);
        form("crusher");
        data.add(crusher.getBlockPos());
        spares("crusher", "jaw_plate", MiBlocks.JAW_PLATE.get(), 2);
        machine("flotation", "flotation_plant", -1, 31, -3, 1);
        place(p(-1, 30, 0), selfSupply ? MiBlocks.MAGNETIC_SEPARATOR.get() : MiBlocks.FLOTATION_CELL.get());
        item(1, 31, -3, true);
        item(0, 31, -3, false);
        var water = fluid(-2, 31, -3, true);
        reagent = fluid(-3, 31, -3, true);
        fluid(-1, 31, 3, false);
        motor(0, 32, -3, Direction.NORTH);
        power(-2, 32, -3, false);
        form("flotation");
        if (selfSupply) wash = water;
        else {
            supply(water, Fluids.WATER, 16_000);
            supply(reagent, MiFluids.FLOTATION_REAGENT.get(), 1_000);
        }
    }

    private void steelmaking() {
        machine("reducer", "direct_reduction_furnace", -1, 23, -3);
        item(0, 23, -3, true);
        gas = fluid(-2, 23, -3, true);
        item(-1, 23, -1, false);
        fluid(-1, 27, -2, false);
        power(-1, 26, -3, true);
        form("reducer");
        if (!selfSupply) supply(gas, MiFluids.NATURAL_GAS.get(), 16_000);
        var arc = machine("furnace", "electric_arc_furnace", -3, 16, 3);
        item(-1, 16, 3, true);
        item(-2, 16, 3, false);
        if (selfSupply) {
            item(-3, 19, 4, true);
            salvageInput = (Container) world.getBlockEntity(p(-3, 19, 4));
            steelInput = (Container) world.getBlockEntity(p(-1, 16, 3));
            slag = (Container) world.getBlockEntity(p(-2, 16, 3));
        }
        maintenance("furnace", -4, 16, 3);
        power(-5, 16, 3, true);
        molten = fluid(-3, 16, 7, false);
        form("furnace");
        arc.machine().turnOff(BasicControllerBlock.STOPPED_BY_PLC, world.getGameTime());
        data.add(arc.getBlockPos());
        spares("furnace", "electrodes", MiItems.CARBON_ELECTRODE.get(), 3);
    }

    private void rolling() {
        machine("caster", "caster", -3, 15, 8);
        var stand = machine("stand", "rolling_stand", -6, 15, 8);
        machine("shear", "flying_shear", -9, 15, 8);
        place(p(-4, 15, 8), MiLine.LINK_OUTPUT_PORT.get());
        fluid(-3, 16, 8, true);
        var water = fluid(-3, 15, 10, true);
        power(-3, 17, 9, false);
        place(p(-5, 15, 8), MiLine.LINK_INPUT_PORT.get());
        place(p(-7, 15, 8), MiLine.LINK_OUTPUT_PORT.get());
        power(-6, 16, 8, true);
        maintenance("stand", -6, selfSupply ? 17 : 15, 10);
        place(p(-8, 15, 8), MiLine.LINK_INPUT_PORT.get());
        item(-9, 16, 8, false);
        form("caster");
        form("stand");
        form("shear");
        data.add(stand.getBlockPos());
        ((LineStationLogic) stand.logic()).setRoll("flat");
        spares("stand", "roll", MiLine.FLAT_ROLL.get(), 1);
        if (selfSupply) cooling = water;
        else supply(water, Fluids.WATER, 8_000);
        var structures = StructureWorlds.get(world);
        var line = io.github.muxue1230.mi.multiblock.composite.CompositeInstance.solve(
                structures, structures.structureAt(stand.getBlockPos()));
        expect(line.members().size() == 3 && line.valid() && line.definition().id().equals(MiConstants.id("hot_rolling")),
                "Missing casting, stand or shear");
        place(p(-9, 16, 7), Blocks.BARREL);
        dock = (BarrelBlockEntity) world.getBlockEntity(p(-9, 16, 7));
        var sensor = p(-9, 16, 6);
        world.setBlock(sensor, MiControl.INVENTORY_SENSOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.SOUTH), 3);
        ((SensorBlock.SensorBlockEntity) world.getBlockEntity(sensor)).setLabel("mill_dock");
        data.add(sensor);
    }

    private void funnel(String name, int x, int y, int z, Direction back, ItemLike filter) {
        var pos = p(x, y, z);
        expect(world.isEmptyBlock(pos), name + " blocked at " + pos.subtract(origin));
        world.setBlock(pos, MiTransport.FUNNEL.get().defaultBlockState().setValue(BlockStateProperties.FACING, back), 3);
        var transportUnit = (FunnelBlock.FunnelBlockEntity) world.getBlockEntity(pos);
        transportUnit.setFilter(new ItemStack(filter));
        transport.put(name, transportUnit);
    }

    private void chute(int x, int z, int top, int bottom) {
        for (int y = top; y >= bottom; y--) {
            expect(world.isEmptyBlock(p(x, y, z)), "Hopper collision " + x + "," + y + "," + z);
            place(p(x, y, z), Blocks.HOPPER);
        }
    }

    private void logistics() {
        // Filter the outgoing material, with by-products retained in the output ports.
        funnel("ore", 1, 45, -1, Direction.SOUTH, MiItems.HEMATITE.get());
        chute(1, -2, 45, 41);
        funnel("crushed", 1, 37, -4, Direction.SOUTH, MiItems.CRUSHED_IRON_ORE.get());
        chute(1, -5, 37, 32);
        place(p(1, 31, -5), Blocks.BARREL);
        funnel("flotation_feed", 1, 31, -4, Direction.NORTH, MiItems.CRUSHED_IRON_ORE.get());
        funnel("concentrate", 0, 31, -4, Direction.SOUTH, MiItems.IRON_CONCENTRATE.get());
        chute(0, -5, 31, 24);
        place(p(0, 23, -5), Blocks.BARREL);
        funnel("reduction_feed", 0, 23, -4, Direction.NORTH, MiItems.IRON_CONCENTRATE.get());
        funnel("sponge", -1, 23, 0, Direction.NORTH, MiItems.SPONGE_IRON.get());
        chute(-1, 1, 23, 17);
        place(p(-1, 16, 1), Blocks.BARREL);
        funnel("steel_feed", -1, 16, 2, Direction.NORTH, MiItems.SPONGE_IRON.get());
    }

    /** Route real cable blocks through unoccupied cells, never through the reserved interior of a machine. */
    private void wire(List<BlockPos> terminals, Block cable) {
        Set<BlockPos> tree = new HashSet<>();
        Set<BlockPos> blocked = new HashSet<>(reserved);
        for (var endpoint : loads.entrySet()) {
            if (endpoint.getValue() == cable || cable == MiControl.DATA_CABLE.get()) continue;
            for (var dir : Direction.values()) blocked.add(endpoint.getKey().relative(dir));
        }
        for (var endpoint : terminals) {
            Map<BlockPos, BlockPos> parent = new HashMap<>();
            var todo = new ArrayDeque<BlockPos>();
            todo.add(endpoint);
            parent.put(endpoint, endpoint);
            BlockPos join = null;
            while (!todo.isEmpty()) {
                var pos = todo.remove();
                if ((tree.isEmpty() && !pos.equals(endpoint)) || tree.contains(pos)) {
                    join = pos;
                    break;
                }
                for (var face : Direction.values()) {
                    var next = pos.relative(face);
                    if (parent.containsKey(next) || blocked.contains(next)) continue;
                    if (Math.abs(next.getX() - origin.getX()) > 15 || Math.abs(next.getZ() - origin.getZ()) > 15
                            || next.getY() < origin.getY() + 1 || next.getY() > origin.getY() + 48) continue;
                    if (tree.contains(next) || world.isEmptyBlock(next)) {
                        parent.put(next, pos);
                        todo.add(next);
                    }
                }
            }
            expect(join != null, "Unroutable " + cable + " at " + endpoint.subtract(origin));
            for (var at = join; !at.equals(endpoint); at = parent.get(at)) {
                if (tree.add(at)) place(at, cable);
            }
        }
        events.add("wired " + BuiltInRegistries.BLOCK.getKey(cable) + " endpoints=" + terminals.size() + " length=" + tree.size());
    }

    private PlcBlockEntity plc(String example, int height, boolean central) {
        return plc(example, p(4, height, -7), central);
    }

    private PlcBlockEntity plc(String example, BlockPos pos, boolean central) {
        place(pos, central ? MiControl.FACTORY_CONTROLLER.get() : MiControl.PLC.get());
        var plc = (PlcBlockEntity) world.getBlockEntity(pos);
        plc.setItem(plc.mainRomSlot(), new ItemStack(MiItems.ROM_2.get()));
        plc.setItem(plc.ramSlot1(), new ItemStack(MiItems.RAM_2.get()));
        plc.setItem(plc.cpuSlot(), new ItemStack(central ? MiItems.RISC_CPU_3.get() : MiItems.RISC_CPU_2.get()));
        plc.setRunning(false);
        controls.put(example, plc);
        data.add(pos);
        electric(pos, false);
        return plc;
    }

    private static String example(String file) {
        String path = "/packs/mi_examples/data/mi/mi/plc_library/tutorials/" + file + ".mipl";
        try (var in = Objects.requireNonNull(FactoryLine.class.getResourceAsStream(path), path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException(path, ex);
        }
    }

    void build() {
        deposit();
        generation();
        mining();
        beneficiation();
        steelmaking();
        rolling();
        logistics();
        if (selfSupply) {
            workshop();
            supplyPlant();
        }
        wearIn();
        plc("mining_pit_interlock", 29, false);
        plc("auto_maintenance", 27, false);
        plc("turbine_service", 25, false);
        orders = plc("steel_orders", 23, true);
        wire(mv, MiPower.MV_CABLE.get());
        wire(lv, MiPower.LV_CABLE.get());
        wire(data, MiControl.DATA_CABLE.get());
        // Let the rig find the real water source while the pump and PLCs are off.
        // Otherwise a first scan can stop the rig for maintenance before it ever sees the flood.
        for (var be : machines.values()) {
            if (be == machines.get("rig")) be.machine().turnOn(world.getGameTime());
            else if (be != machines.get("drive") && be != machines.get("sump"))
                be.machine().turnOff(BasicControllerBlock.STOPPED_BY_PLC, world.getGameTime());
        }
    }

    void commission(int ticks) {
        firstStored = charge();
        commissionedFuel = fuelLeft();
        expect(rig.flooded() && rig.mined() == 0 && world.getFluidState(p(0, 2, 0)).isSource()
                && pump.readControl("DRAINED") == 0 && drained.tank().amount() == 0,
                "Expected an untouched, flooded pit before PLC start: " + summary());
        events.add("commission flooded=true mined=0 drained=0");
        expect(loader.loading() && ChunkLoaderBlock.heldChunks(world) == 9,
                "Loader failed to take over, held=" + ChunkLoaderBlock.heldChunks(world)
                + " demand=" + loader.demand() + " removed=" + loader.isRemoved() + " " + summary());
        // Hand over to the powered loader. No test tickets remain during the measured run.
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            var chunk = new ChunkPos(home.x + dx, home.z + dz);
            expect(world.getForcedChunks().contains(chunk.toLong()), "Not forced by loader " + chunk);
            world.getChunkSource().removeRegionTicket(STARTUP, chunk, 2, chunk);
        }
        for (var entry : controls.entrySet()) {
            var cell = workshop == null ? null : workshop.cells().get(entry.getKey());
            String program = example(cell == null ? entry.getKey() : "crafter_pulse");
            var plc = entry.getValue();
            var bindings = new LinkedHashMap<String, String>();
            for (var binding : io.github.muxue1230.mi.plc.frontend.ProgramText.parse(program).binds()) {
                String prefix = cell == null ? "mill_" : "mill_" + entry.getKey() + "_";
                bindings.put(binding.alias(), prefix + binding.alias());
            }
            expect(!bindings.isEmpty(), "Example has no bindings " + entry.getKey());
            plc.setBindings(bindings);
            if (cell != null) plc.setParamOverrides(Map.of("COST", (double) cell.cost()));
            expect(plc.writeProgramToRom(program), entry.getKey() + " " + plc.buildError());
            plc.setRunning(false);
            events.add("example=" + entry.getKey() + " cpu=" + plc.model().hardware + " bytes=" + plc.romUsed() + " " + bindings);
        }
        // Limit primary production so the last order must use every returned part.
        // At minimum grade yield 48 concentrate gives 12 reduction charges, i.e. 36 sponge.
        if (selfSupply) ((ProcessMachineLogic) machines.get("reducer").logic()).setQuota(12);
        int[] sizes = selfSupply ? new int[]{18, 18, 22} : new int[]{9, 9, 9};
        double[] deadlines = {0.55, 0.75, 0.97};
        for (int i = 0; i < sizes.length; i++) {
            orders.addOrder("mi:steel_plate " + sizes[i] + " 1 " + (ticks * deadlines[i] / 1200));
        }
        expect(orders.orders().all().size() == 3, "Missing orders");
        for (String name : List.of("crusher", "flotation", "reducer", "caster", "stand", "shear")) {
            machines.get(name).machine().turnOn(world.getGameTime());
        }
        if (selfSupply) {
            expect(gas.tank().isEmpty() && fuel.tank().isEmpty() && fieldFuel.tank().isEmpty()
                    && commissionedFuel <= PRIMING_FUEL, "Unexpected process fuel before commissioning");
            expect(service.values().stream().allMatch(Container::isEmpty), "Preloaded spares");
            expect(workshop.cells().values().stream().allMatch(c -> !c.grid().isEmpty() && c.outlet().isEmpty()),
                    "Crafter ran before commissioning");
            for (String name : List.of("well", "coker", "paste", "foundry")) machines.get(name).machine().turnOn(world.getGameTime());
        }
        for (var plc : controls.values()) plc.setRunning(true);
        System.out.println("[MI-M8] commissioned " + events);
    }

    void startRecovery(net.minecraft.gametest.framework.GameTestHelper helper) {
        new FactoryRecovery(helper, controls, loader.getBlockPos(),
                machines.get("drive").getBlockPos(), dock.getBlockPos()).start();
    }

    private long fuelLeft() {
        return fuel.tank().amount() + reserve.tank().amount();
    }

    private long charge() {
        long joules = 0;
        for (var cell : storage) joules += cell.stored();
        return joules;
    }

    private int plates() {
        var plate = MiMaterials.item(MiConstants.id("steel"), MiConstants.id("plate")).orElseThrow();
        int n = 0;
        for (int i = 0; i < dock.getContainerSize(); i++) if (dock.getItem(i).is(plate)) n += dock.getItem(i).getCount();
        return n;
    }

    /** Observation only. Neither a world mutation nor a controller method that advances a scan belongs here. */
    void observe(int tick) {
        for (var machine : machines.values()) {
            if (machine.machine().status() == io.github.muxue1230.mi.api.machine.MachineStatus.FAULT)
                throw new IllegalStateException("Machine fault at tick " + tick + " " + summary());
        }
        if (loader.loading() && ChunkLoaderBlock.holds(world, home) && world.getForcedChunks().contains(home.toLong())) poweredTicks++;
        if (rig.flooded()) flooded = true;
        if (((GasTurbineLogic) machines.get("drive").logic()).power() > 0) generated = true;
        long stored = charge();
        minStored = Math.min(stored, minStored);
        maxStored = Math.max(stored, maxStored);
        if (serviced.size() != parts.size()) {
            for (var entry : parts.entrySet()) {
                if (entry.getValue().remaining() > 0.9 && serviced.add(entry.getKey())) {
                    events.add("tick=" + tick + " replaced=" + entry.getKey() + " damage=" + entry.getValue().damage());
                }
            }
        }
        int promised = 0;
        for (var order : orders.orders().all()) {
            if (!order.done()) continue;
            promised += order.quantity;
            if (!delivered.add(order.id)) continue;
            int count = plates();
            peakPlates = Math.max(peakPlates, count);
            if (order.deadline == 0 || world.getGameTime() > order.deadline) late++;
            events.add("tick=" + tick + " order=" + order.id + " delivered=" + order.delivered + " stock=" + count
                    + " now=" + world.getGameTime() + " deadline=" + order.deadline);
            expect(count >= promised, "Receipt exceeds physical deliveries");
        }
        if (tick % 10_000 == 0 || tick == 40 || tick == 600 || tick == 6000) {
            System.out.println("[MI-M8] tick=" + tick + " " + summary());
        }
        for (var plc : controls.values()) {
            if (!plc.running() || plc.fault() != null) {
                throw new IllegalStateException("PLC halted " + plc.fault() + " " + plc.bindFault() + " " + plc.missing()
                        + " " + plc.schedulingFault() + " " + summary());
            }
        }
    }

    String summary() {
        var msg = new StringBuilder();
        for (var entry : machines.entrySet()) {
            var state = entry.getValue().machine();
            msg.append(entry.getKey()).append('=').append(state.status()).append('/').append(state.reason().id().getPath()).append(' ');
        }
        transport.forEach((name, unit) -> msg.append(name).append('=').append(unit.moved()).append(' '));
        controls.forEach((name, plc) -> msg.append(name).append('=').append(plc.scans()).append('/').append(plc.lastUsed()).append(' '));
        if (loader != null) msg.append("loaded=").append(loader.loading()).append(" storage=").append(charge());
        if (rig != null) msg.append(" mined=").append(rig.mined()).append('/').append(ore).append(" water=").append(drained.tank().amount());
        if (fuel != null) msg.append(" fuel=").append(fuelLeft());
        if (fieldFuel != null) msg.append(" coker_mB=").append(fieldFuel.tank().amount()).append(" gas_mB=")
                .append(gas.tank().amount()).append(" gas_out=").append(gasOut.tank().amount())
                .append(" crude_mB=").append(extraction()).append(" electrodes=").append(stock());
        if (workshop != null) {
            msg.append(" alloy=").append(superalloy.tank().amount());
            workshop.cells().forEach((name, cell) -> msg.append(' ').append(name).append("_raw=")
                    .append(total(cell.grid())).append('/').append(total(cell.outlet())));
        }
        if (molten != null) msg.append(" molten=").append(molten.tank().amount());
        if (dock != null) msg.append(" plates=").append(plates());
        return msg.append(" serviced=").append(serviced).append(" orders=").append(delivered).toString();
    }

    void verify(int ticks) {
        events.add(summary());
        events.add("loaded=" + poweredTicks + " first_J=" + firstStored + " min_J=" + minStored + " max_J=" + maxStored
                + " last_J=" + charge() + " fuel_used_mB=" + burned());
        events.add("orders=" + orders.orders().all().size() + " delivered=" + delivered.size() + " late=" + late
                + " wear_types=" + parts.size() + " serviced=" + serviced.size());
        expect(poweredTicks == ticks && ChunkLoaderBlock.heldChunks(world) == 9, "Unpowered chunk loader");
        expect(minStored < firstStored && maxStored > minStored && generated && burned() > 0,
                "No generator and storage cycle");
        events.add("pit flooded_observed=" + flooded + " buckets=" + pump.readControl("DRAINED")
                + " water_mB=" + drained.tank().amount() + " empty=" + world.isEmptyBlock(p(0, 2, 0)));
        expect(flooded && drained.tank().amount() == 1000 && pump.readControl("DRAINED") == 1
                && world.isEmptyBlock(p(0, 2, 0)), "Pit drainage did not complete");
        expect(rig.mined() == ore && transport.get("ore").moved() == ore, "Not all of the deposit reached the crusher");
        for (var link : transport.entrySet()) expect(link.getValue().moved() > 0, "No flow through " + link.getKey());
        if (selfSupply) verifySupply();
        else expect(reagent.tank().amount() < 1000 && gas.tank().amount() < 16000, "No flotation or direct reduction");
        expect(parts.keySet().equals(serviced), "Unserviced wear types " + parts.keySet() + " vs " + serviced);
        for (var port : service.values()) for (int i = 0; i < 4; i++) {
            if (selfSupply && port == service.get("furnace") && port.getItem(i).is(MiItems.CARBON_ELECTRODE.get())) continue;
            expect(port.getItem(i).isEmpty(), "Unused spare " + port.getItem(i));
        }
        if (selfSupply) verifyWorkshop();
        else expect(service.get("rig").getItem(4).getCount() == 4 && service.get("crusher").getItem(4).getCount() == 2
                && service.get("stand").getItem(4).getDamageValue() == initialDamage.get("stand.roll")
                && service.get("drive").getItem(4).getCount() == 16, "Missing worn parts");
        for (var name : List.of("caster", "stand", "shear")) {
            expect(((LineStationLogic) machines.get(name).logic()).produced() >= 27, "Not enough product at " + name);
        }
        expect(delivered.size() == 3 && late == 0 && plates() >= 27 && peakPlates >= 27, "Unfulfilled steel orders");
        for (var plc : controls.values()) expect(plc.scans() > 0 && plc.fault() == null, "Inactive control program");
    }

    List<String> events() { return events; }

    static void expect(boolean condition, String failure) {
        if (!condition) throw new IllegalStateException(failure);
    }
}
