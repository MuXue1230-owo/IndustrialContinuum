package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.port.PortRateLimit;
import io.github.muxue1230.mi.api.port.TokenBucket;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.machines.control.DataNetwork;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import io.github.muxue1230.mi.machines.control.NetworkMonitorItem;
import io.github.muxue1230.mi.machines.control.SensorBlock;
import io.github.muxue1230.mi.machines.power.CreativeSourceBlock;
import io.github.muxue1230.mi.machines.power.EnergyEndpoints;
import io.github.muxue1230.mi.machines.transport.ConveyorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Predicate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

/** A real block entity with only public port contracts. No mod registration leaks into the release. */
@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AddonPortGameTests {
    private AddonPortGameTests() {}

    private static class Port extends EnchantingTableBlockEntity implements EnergyPort, ItemEndpoint,
            FluidEndpoint, ControlPoint, DataPointProvider {
        EnergyMedium medium = EnergyMedium.ELECTRIC;
        VoltageTier tier = VoltageTier.LV;
        CurrentType current = CurrentType.ANY;
        long energy, capacity = 1000, output, limit = 1000, executionLimit = Long.MAX_VALUE;
        int deposits, withdrawals;
        int stock;
        boolean outlet;
        TemperedFluid fluid = TemperedFluid.EMPTY;
        String label = "rack";

        Port(BlockPos pos, BlockState state) { super(pos, state); }
        public String label() { return label; }
        public void setLabel(String name) { label = name; }
        public double readControl(String field) { return field.equals("COUNT") ? stock : Double.NaN; }
        public void writeDataPoints(DataPointSink sink) {
            sink.put("count", -1L);
            sink.put("Temperature", 49.5);
            sink.put("busy", stock > 0);
            sink.put("kind", "storage");
        }
        public ItemStack insert(ItemStack stack, boolean simulate) {
            if (!stack.is(Items.IRON_INGOT) || outlet) return stack;
            int n = Math.min(5 - stock, stack.getCount());
            if (!simulate) stock += n;
            return stack.copyWithCount(stack.getCount() - n);
        }
        public ItemStack extract(Predicate<ItemStack> filter, int amount, boolean simulate) {
            if (!outlet) return ItemStack.EMPTY;
            int n = Math.min(stock, amount);
            var items = new ItemStack(Items.IRON_INGOT, n);
            if (n <= 0 || !filter.test(items)) return ItemStack.EMPTY;
            if (!simulate) stock -= n;
            return items;
        }
        public int count(Predicate<ItemStack> filter) { return filter.test(new ItemStack(Items.IRON_INGOT)) ? stock : 0; }
        public TemperedFluid offer() { return outlet ? fluid : TemperedFluid.EMPTY; }
        public TemperedFluid take(long amount) {
            long n = Math.min(offer().amount(), amount);
            var taken = fluid.withAmount(n);
            fluid = fluid.withAmount(fluid.amount() - n);
            return taken;
        }
        public long receive(TemperedFluid f, boolean simulate) {
            if (outlet || f.isEmpty()) return 0;
            if (!simulate) fluid = fluid.mix(f);
            return f.amount();
        }
        public EnergyMedium medium() { return medium; }
        public VoltageTier tier() { return tier; }
        public CurrentType currentType() { return current; }
        public long acceptable() { return Math.max(0, capacity - energy); }
        public long available() { return Math.min(energy, output); }
        public long insert(long joules, boolean simulate) {
            long n = Math.min(Math.min(joules, limit), acceptable());
            if (!simulate && n > 0) { energy += n; deposits++; }
            return n;
        }
        public long extract(long joules, boolean simulate) {
            long n = Math.min(Math.min(joules, limit), available());
            if (!simulate) n = Math.min(n, executionLimit);
            if (!simulate && n > 0) { energy -= n; withdrawals++; }
            return n;
        }
    }

    /** Reports total storage but will only commit whole packets. */
    private static final class BatchPort extends Port {
        private final long size;
        BatchPort(BlockPos pos) { this(pos, 16); }
        BatchPort(BlockPos pos, long size) {
            super(pos, Blocks.ENCHANTING_TABLE.defaultBlockState());
            this.size = size;
        }
        @Override public long insert(long amount, boolean simulate) {
            long allowed = super.insert(amount, true) / size * size;
            return simulate ? allowed : amount == allowed ? super.insert(allowed, false) : 0;
        }
        @Override public long extract(long amount, boolean simulate) {
            long allowed = super.extract(amount, true) / size * size;
            return simulate ? allowed : amount == allowed ? super.extract(allowed, false) : 0;
        }
    }

    @GameTest(template = TEMPLATE)
    public static void exactPublicQuotesRespectTheRequestedAmount(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(3, 2, 3));
        var device = install(h, new BatchPort(at));
        device.energy = 128;
        device.output = 128;
        var view = MiApi.ports().energy(h.getLevel(), at, EnergyMedium.ELECTRIC, Direction.UP);
        check(h, view != null && view.insert(15, true) == 0 && view.extract(15, true) == 0
                && view.insert(31, true) == 16 && view.extract(31, true) == 16 && device.energy == 128,
                "Quote must use the requested amount, not the maximum capacity");
        check(h, view.insert(31, false) == 16 && device.energy == 144 && view.extract(31, false) == 16
                && device.energy == 128 && device.deposits == 1 && device.withdrawals == 1, "Whole packet not committed");
        var source = install(h, new BatchPort(at.east(), 10));
        source.capacity = 0;
        source.energy = 80;
        source.output = 30;
        var feed = EnergyEndpoints.find(h.getLevel(), at.east(), EnergyMedium.ELECTRIC);
        check(h, EnergyEndpoints.feedAdjacent(h.getLevel(), at.east(), feed) == 0 && source.energy == 80
                && device.energy == 128, "Incompatible packet sizes drained the generator");
        source.output = 80;
        check(h, EnergyEndpoints.feedAdjacent(h.getLevel(), at.east(), feed) == 80 && source.energy == 0
                && device.energy == 208, "Common packet did not transfer");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void belowMinimumSupplyDoesNotDrainAnExternalGenerator(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(3, 2, 3));
        var source = port(h, at);
        var direct = install(h, new BatchPort(at.west()));
        var wired = install(h, new BatchPort(at.east(2)));
        put(h, at.east(), MiPower.LV_CABLE.get().defaultBlockState());
        source.energy = 300;
        source.capacity = 0;
        source.output = 15;
        h.runAfterDelay(16, () -> {
            check(h, source.energy == 300 && direct.energy == 0 && wired.energy == 0 && source.withdrawals == 0,
                    "Prepaid for a refused packet: " + source.energy);
            source.output = 32;
            h.runAfterDelay(16, () -> {
                check(h, direct.energy > 0 && wired.energy > 0 && direct.energy + wired.energy <= 300 - source.energy,
                        "Whole packets did not reach both contacts");
                io.github.muxue1230.mi.core.MiCore.LOGGER.info(
                        "LV packet check: 15 J refused without debit, 32 J enabled direct={} J wired={} J source={} J",
                        direct.energy, wired.energy, source.energy);
                h.succeed();
            });
        });
    }

    private static Port port(GameTestHelper h, BlockPos pos) {
        return install(h, new Port(pos, Blocks.ENCHANTING_TABLE.defaultBlockState()));
    }

    private static <P extends Port> P install(GameTestHelper h, P port) {
        put(h, port.getBlockPos(), port.getBlockState());
        h.getLevel().setBlockEntity(port);
        return port;
    }

    private static final class Faced extends Port implements EnergyPort.Sided {
        final java.util.Set<Direction> faces = java.util.EnumSet.noneOf(Direction.class);
        Faced(BlockPos pos, Direction face) {
            super(pos, Blocks.ENCHANTING_TABLE.defaultBlockState());
            faces.add(face);
        }
        @Override public EnergyPort energyPort(Direction side) { return faces.contains(side) ? this : null; }
    }

    private static final class Battery extends Port implements EnergyPort.Storage {
        Battery(BlockPos pos) { super(pos, Blocks.ENCHANTING_TABLE.defaultBlockState()); }
    }

    private static final class Limited extends Port implements ItemEndpoint.Sided, FluidEndpoint.Sided, PortRateLimit.Limited {
        final TokenBucket bucket = new TokenBucket(new PortRateLimit(1, 4));
        boolean selfCharge, reject, open = true;
        Limited(BlockPos pos) { super(pos, Blocks.ENCHANTING_TABLE.defaultBlockState()); }
        public ItemEndpoint itemEndpoint(Direction face) { return open && face == Direction.WEST ? this : null; }
        public FluidEndpoint endpoint(Direction face) { return open && face == Direction.WEST ? this : null; }
        public PortRateLimit rateLimit() { return bucket.limit(); }
        public TokenBucket bucket() { return bucket; }
        @Override public ItemStack insert(ItemStack stack, boolean simulate) {
            if (reject && !simulate) return stack;
            var left = super.insert(stack, simulate);
            if (!simulate && selfCharge) bucket.take(stack.getCount() - left.getCount(), getLevel().getGameTime());
            return left;
        }
    }

    @GameTest(template = TEMPLATE)
    public static void publicLookupHonoursFacesRateLimitsAndReplacement(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(3, 2, 3));
        var level = h.getLevel();
        var port = install(h, new Limited(at));
        var api = MiApi.ports();
        check(h, api.item(level, at, Direction.EAST) == null && api.fluid(level, at, Direction.UP) == null,
                "Fallback bypassed closed faces");
        var item = api.item(level, at, Direction.WEST);
        var fluid = api.fluid(level, at, Direction.WEST);
        var goods = new ItemStack(Items.IRON_INGOT, 10);
        var water = new TemperedFluid(Fluids.WATER, 10, Temperature.ofCelsius(60), 310_000, PurityGrade.HIGH);
        long now = level.getGameTime();
        check(h, item.insert(goods, true).getCount() == 6 && fluid.receive(water, true) == 4
                && port.stock == 0 && port.bucket.available(now) == 4, "Simulation charged the port");
        port.selfCharge = true;
        check(h, item.insert(goods.copyWithCount(2), false).isEmpty() && port.bucket.available(now) == 2,
                "Provider and Core consumed the same token twice");
        check(h, fluid.receive(water, false) == 2 && port.fluid.equals(water.withAmount(2))
                && port.bucket.available(now) == 0 && goods.getCount() == 10 && item.count(s -> true) == 2,
                "Rate limit, fluid conditions, input stack or count");
        port.open = false;
        check(h, item.count(s -> true) == 0, "Old handle crossed a closed face");
        port.open = true;
        var energy = api.energy(level, at, EnergyMedium.ELECTRIC, Direction.EAST);
        check(h, energy != null && energy.insert(22, true) == 22 && port.energy == 0, "Energy simulation");
        put(h, at, Blocks.AIR.defaultBlockState());
        var fresh = port(h, at);
        check(h, item.insert(goods, false).getCount() == 10 && fluid.receive(water, false) == 0
                && energy.insert(22, false) == 0 && fresh.energy == 0 && port.energy == 0, "Stale port was live");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void externalLabelsRespectInteractionPermissionsAndRemoval(GameTestHelper h) {
        var level = h.getLevel();
        var at = h.absolutePos(new BlockPos(3, 2, 3));
        var port = port(h, at);
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "[MI Test]"));
        var tag = new ItemStack(Items.NAME_TAG);
        tag.set(DataComponents.CUSTOM_NAME, Component.literal("cold_rack"));
        player.setGameMode(net.minecraft.world.level.GameType.ADVENTURE);
        MultiblockGameTests.rightClick(player, at, tag);
        check(h, port.label().equals("rack"), "Adventure player changed a device label");
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        MultiblockGameTests.rightClick(player, at, tag);
        check(h, port.label().equals("cold_rack") && tag.getCount() == 1, "Public provider was not labelled");
        var events = new io.github.muxue1230.mi.platform.PlatformEvents();
        io.github.muxue1230.mi.machines.power.AddonPortTicks.register(events);
        var chunk = level.getChunkAt(at);
        long before = DataNetwork.version();
        events.fireChunkLoad(level, chunk);
        events.fireLevelTickEnd(level);
        check(h, DataNetwork.version() > before, "Restored device did not invalidate cached controller inputs");
        long loaded = DataNetwork.version();
        events.fireChunkUnload(level, chunk);
        check(h, DataNetwork.version() > loaded, "Device removal did not invalidate a cached input");
        put(h, at, Blocks.AIR.defaultBlockState());
        check(h, Double.isNaN(PlcBlockEntity.readDevice(port, "temperature")), "Removed device reported stale data");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void unlabelledDataUsesCoordinatesAndIgnoresStaleSamples(GameTestHelper h) {
        var cable = h.absolutePos(new BlockPos(3, 2, 3));
        var pos = cable.west();
        var state = Blocks.ENCHANTING_TABLE.defaultBlockState();
        class Gauge extends EnchantingTableBlockEntity implements DataPointProvider {
            Gauge(BlockPos p, BlockState s) { super(p, s); }
            @Override public void writeDataPoints(DataPointSink sink) { sink.put("temperature", 24.25); }
        }
        put(h, cable, MiControl.DATA_CABLE.get().defaultBlockState());
        put(h, pos, state);
        h.getLevel().setBlockEntity(new Gauge(pos, state));
        var expected = ("point_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ()).replace('-', 'n');
        var device = DataNetwork.collect(h.getLevel(), cable).stream().filter(d -> d.label().equals(expected))
                .findFirst().orElseThrow();
        check(h, PlcBlockEntity.readDevice(device, "TEMPERATURE") == 24.25, "Missing coordinate-only reading");
        put(h, pos, Blocks.AIR.defaultBlockState());
        check(h, Double.isNaN(PlcBlockEntity.readDevice(device, "TEMPERATURE")), "Stale coordinate-only reading");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void publicLookupPreservesNativeValveFacesAndFluidState(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(3, 2, 3));
        var level = h.getLevel();
        put(h, at, MiLogistics.VALVE.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        var api = MiApi.ports();
        var inlet = api.fluid(level, at, Direction.WEST);
        var outlet = api.fluid(level, at, Direction.EAST);
        var sample = new TemperedFluid(Fluids.WATER, 25, Temperature.ofCelsius(55), 215_000, PurityGrade.HIGH);
        check(h, inlet != null && outlet != null && api.fluid(level, at, Direction.UP) == null
                && api.item(level, at, Direction.WEST) == null && outlet.receive(sample, false) == 0,
                "Accessed wrong face or kind of native valve");
        check(h, inlet.receive(sample, true) == 25 && outlet.offer().isEmpty(), "Simulation filled a valve");
        check(h, inlet.receive(sample, false) == 25 && outlet.take(25).equals(sample)
                && outlet.offer().isEmpty(), "Valve changed the supplied fluid conditions");
        var far = at.offset(at.getX() < 0 ? 1024 : -1024, 0, 1024);
        check(h, !level.isLoaded(far) && api.item(level, far, Direction.UP) == null
                && api.fluid(level, far, Direction.UP) == null
                && api.energy(level, far, EnergyMedium.ELECTRIC, Direction.UP) == null
                && !level.isLoaded(far), "Lookup forced an unloaded chunk");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void addOnCanPowerAnArmAndReceiveFromTheArmAndBelt(GameTestHelper h) {
        var arm = h.absolutePos(new BlockPos(3, 2, 3));
        var level = h.getLevel();
        var from = port(h, arm.west());
        from.stock = 11;
        from.outlet = true;
        var to = install(h, new Limited(arm.east()));
        put(h, arm, MiTransport.ROBOTIC_ARM.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        var feed = MiApi.ports().energy(level, arm, EnergyMedium.ELECTRIC, Direction.UP);
        check(h, feed != null && feed.tier() == VoltageTier.LV && feed.currentType() == CurrentType.AC
                && MiApi.ports().energy(level, arm, EnergyMedium.HEAT, Direction.UP) == null, "Native arm energy lookup");
        long room = feed.acceptable();
        check(h, feed.insert(500, true) == 500 && feed.acceptable() == room
                && feed.insert(500, false) == 500 && feed.acceptable() == room - 500, "Powering a native arm");
        var belt = arm.south(2);
        var receiver = install(h, new Limited(belt.east()));
        receiver.open = false;
        put(h, belt, MiTransport.EXPRESS_CONVEYOR.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        var conveyor = (ConveyorBlock.ConveyorBlockEntity) level.getBlockEntity(belt);
        conveyor.insert(new ItemStack(Items.IRON_INGOT, 8), null, false);
        h.runAfterDelay(13, () -> {
            check(h, from.stock == 7 && to.stock == 4, "Powered arm failed to insert at a public contact");
            check(h, receiver.stock == 0 && conveyor.stack().getCount() == 8, "Belt crossed a disabled face");
            receiver.open = true;
            h.runAfterDelay(7, () -> {
                check(h, receiver.stock == 5 && conveyor.stack().getCount() == 3, "Belt lost a partial insertion");
                h.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE)
    public static void funnelReturnsRejectedMaterialEvenWhenTheSourceOnlyExtracts(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(3, 2, 3));
        var from = port(h, at.west());
        from.outlet = true;
        from.stock = 3;
        var to = install(h, new Limited(at.east()));
        to.reject = true;
        put(h, at, MiTransport.FUNNEL.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
        h.runAfterDelay(12, () -> {
            int dropped = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(at.west()).inflate(2)).stream()
                    .filter(e -> e.getItem().is(Items.IRON_INGOT)).mapToInt(e -> e.getItem().getCount()).sum();
            check(h, from.stock == 0 && to.stock == 0 && dropped == 3, "Unreturnable stack vanished or duplicated");
            h.succeed();
        });
    }

    private static final class Shaft extends Port implements EnergyPort.Rotary {
        double speed, load, torque, measured;
        Shaft(BlockPos pos) {
            super(pos, Blocks.ENCHANTING_TABLE.defaultBlockState());
            medium = EnergyMedium.MECHANICAL;
            tier = null;
        }
        public double rpm() { return speed; }
        public double maxTorque() { return 100; }
        public double loadTorque() { return torque; }
        public void onLoad(double value) { load = value; }
        public void onRotation(double value) { measured = value; }
    }

    @GameTest(template = TEMPLATE)
    public static void publicFacesDoNotLeakOrDoubleCountSharedTerminals(GameTestHelper h) {
        var wire = h.absolutePos(new BlockPos(3, 2, 3));
        var source = install(h, new Faced(wire.west(), Direction.EAST));
        source.capacity = 0;
        source.output = source.energy = 800;
        var closed = port(h, wire.west(2));
        var sink = install(h, new Faced(wire.east(), Direction.WEST));
        sink.faces.add(Direction.SOUTH);
        var back = install(h, new Faced(wire.north(), Direction.NORTH));
        sink.limit = 17;
        for (var pos : java.util.List.of(wire, wire.south(), wire.south().east()))
            put(h, pos, MiPower.LV_CABLE.get().defaultBlockState());
        check(h, EnergyEndpoints.find(h.getLevel(), source.getBlockPos(), EnergyMedium.ELECTRIC) == null,
                "A side-less lookup must not bypass a closed face");
        h.runAfterDelay(24, () -> {
            check(h, closed.energy == 0 && back.energy == 0, "Closed direct or cabled face accepted energy");
            check(h, sink.energy > 0 && sink.deposits == source.withdrawals && sink.energy == 17L * sink.deposits,
                    "A terminal touched twice was dispatched more than once");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void reducedRealWithdrawalsBoundCabledAndDirectCredits(GameTestHelper h) {
        var base = h.absolutePos(new BlockPos(3, 2, 3));
        var source = port(h, base);
        var direct = port(h, base.west());
        var remote = port(h, base.east(2));
        put(h, base.east(), MiPower.LV_CABLE.get().defaultBlockState());
        source.energy = 1000;
        source.output = 100;
        source.capacity = 0;
        source.executionLimit = 10;
        h.runAfterDelay(26, () -> {
            check(h, direct.energy > 0 && remote.energy > 0 && direct.energy + remote.energy <= 1000 - source.energy,
                    "Simulated supply created energy " + direct.energy + "/" + remote.energy + "/" + source.energy);
            long actual = direct.energy + remote.energy;
            source.executionLimit = 0;
            h.runAfterDelay(15, () -> {
                check(h, actual == direct.energy + remote.energy, "Rejected withdrawals credited consumers");
                h.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE)
    public static void explicitStorageNeverShuttlesBetweenEmptyAndFullNeighbours(GameTestHelper h) {
        var wire = h.absolutePos(new BlockPos(3, 2, 3));
        var full = install(h, new Battery(wire.west()));
        var empty = install(h, new Battery(wire.east()));
        full.energy = full.capacity;
        full.output = empty.output = 100;
        put(h, wire, MiPower.LV_CABLE.get().defaultBlockState());
        h.runAfterDelay(22, () -> {
            check(h, full.energy == full.capacity && empty.energy == 0, "Storage charged storage without a producer");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void publicRotaryPortsExchangeSpeedLoadAndWorkAcrossAShaft(GameTestHelper h) {
        var wire = h.absolutePos(new BlockPos(3, 2, 3));
        var motor = install(h, new Shaft(wire.west()));
        motor.output = motor.energy = 800;
        motor.capacity = 0;
        motor.speed = 240;
        var tool = install(h, new Shaft(wire.east()));
        tool.torque = 12;
        tool.capacity = 80;
        put(h, wire, MiPower.SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        h.runAfterDelay(20, () -> {
            check(h, tool.measured > 0 && tool.measured <= 240 && Math.abs(motor.load - 12) < .001 && tool.energy > 0
                    && motor.energy + tool.energy <= 800, "Shaft feedback " + tool.measured + "/" + motor.load + "/" + tool.energy);
            var before = tool.energy;
            tool.capacity = 1000;
            tool.torque = 120;
            h.runAfterDelay(18, () -> {
                check(h, tool.energy == before, "Stalled external shaft still received work");
                h.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE)
    public static void funnelTransfersBetweenBareItemEndpoints(GameTestHelper h) {
        var funnel = h.absolutePos(new BlockPos(3, 2, 2));
        var from = port(h, funnel.west());
        from.outlet = true;
        from.stock = 13;
        var to = port(h, funnel.east());
        put(h, funnel, MiTransport.FUNNEL.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
        var sensor = to.getBlockPos().above();
        put(h, sensor, MiControl.INVENTORY_SENSOR.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN));
        h.runAfterDelay(24, () -> {
            check(h, from.stock == 8 && to.stock == 5, "Item port simulation/limits " + from.stock + " -> " + to.stock);
            check(h, ((SensorBlock.SensorBlockEntity) h.getLevel().getBlockEntity(sensor)).read() == 5, "Item endpoint count");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void externalFluidSourceWakesAfterThePipeHasGoneIdle(GameTestHelper h) {
        var pipe = h.absolutePos(new BlockPos(3, 2, 2));
        var from = port(h, pipe.west());
        from.outlet = true;
        var to = port(h, pipe.east());
        put(h, pipe, MiLogistics.STEEL_FLUID_PIPE.get().defaultBlockState());
        h.runAfterDelay(16, () -> from.fluid = new TemperedFluid(Fluids.WATER, 500,
                Temperature.ofCelsius(75), 210_000, PurityGrade.HIGH));
        h.runAfterDelay(38, () -> {
            check(h, to.fluid.amount() > 0 && from.fluid.amount() + to.fluid.amount() == 500,
                    "Late fluid offer lost or duplicated: " + to.fluid);
            check(h, to.fluid.purity() == PurityGrade.HIGH && to.fluid.temperature() > Temperature.AMBIENT
                    && to.fluid.pressure() > 0, "Fluid state lost in the pipe");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void plcBasicSensorAndMonitorReadPublicDataPoints(GameTestHelper h) {
        var cable = new BlockPos(3, 2, 3);
        var rack = port(h, h.absolutePos(cable.south()));
        rack.stock = 4;
        put(h, h.absolutePos(cable), MiControl.DATA_CABLE.get().defaultBlockState());
        var sensor = rack.getBlockPos().above();
        put(h, sensor, MiControl.TEMPERATURE_SENSOR.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN));
        var plc = PlcGameTests.plc(h, cable.north(), """
                SCAN 1
                VAR qty : INT; active : INT; END_VAR
                qty := rack.count;
                active := rack.busy;
                """);
        plc.setRunning(false);
        var basic = MvpGameTests.controller(h, cable.west(), "IF rack.busy = 1 THEN SIGNAL 13");
        check(h, plc.step(h.getLevel()) && plc.missing().isEmpty() && plc.variables().get("qty") == 4
                && plc.variables().get("active") == 1, "Control or provider read " + plc.variables() + plc.missing());
        check(h, NetworkMonitorItem.dataPoints(rack).contains("kind = storage"), "Text diagnostic not visible");
        check(h, ((SensorBlock.SensorBlockEntity) h.getLevel().getBlockEntity(sensor)).read() == 49.5, "Temperature field");
        h.succeedWhen(() -> h.assertTrue(basic.signal() == 13, "Basic controller missing public field " + basic.missing()));
    }

    @GameTest(template = TEMPLATE)
    public static void lvCableFeedsPublicPortAndIsolatesIncompatibleLoads(GameTestHelper h) {
        var wire = h.absolutePos(new BlockPos(3, 2, 3));
        put(h, wire.west(), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        ((CreativeSourceBlock.CreativeSourceBlockEntity) h.getLevel().getBlockEntity(wire.west())).setCurrent(CurrentType.DC);
        put(h, wire, MiPower.LV_CABLE.get().defaultBlockState());
        Port good = port(h, wire.east());
        good.current = CurrentType.DC;
        good.limit = 71;
        Port ac = port(h, wire.north());
        ac.current = CurrentType.AC;
        Port mv = port(h, wire.south());
        mv.tier = VoltageTier.MV;
        Port heat = port(h, wire.above());
        heat.tier = null;
        heat.medium = EnergyMedium.HEAT;
        Port direct = port(h, wire.west(2));
        direct.capacity = 87;
        Port invalid = port(h, wire.west().above());
        invalid.tier = null;
        check(h, EnergyEndpoints.find(h.getLevel(), heat.getBlockPos(), EnergyMedium.ELECTRIC) == null,
                "A heat port appeared on an electrical network");
        h.runAfterDelay(16, () -> {
            check(h, good.energy > 0 && good.energy == 71L * good.deposits && good.deposits <= 2,
                    "LV cable must respect the port limit and solve once per interval: " + good.energy);
            check(h, direct.energy == 87 && direct.deposits == 1, "Adjacent supply failed");
            check(h, ac.energy + mv.energy + heat.energy + invalid.energy == 0, "Wrong voltage, current or medium accepted");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void publicSourceWakesAnIdleGridAndTracksReplacement(GameTestHelper h) {
        var wire = h.absolutePos(new BlockPos(3, 2, 2));
        var source = port(h, wire.west());
        source.capacity = 0;
        source.output = 500;
        source.limit = 23;
        var sink = port(h, wire.east());
        sink.capacity = 500;
        put(h, wire, MiPower.LV_CABLE.get().defaultBlockState());
        h.runAfterDelay(13, () -> {
            check(h, sink.energy == 0, "Idle port created energy");
            source.energy = 500;
        });
        h.runAfterDelay(32, () -> {
            check(h, sink.energy > 0 && sink.energy <= 46 && 500 - source.energy >= sink.energy
                    && source.withdrawals > 0, "External producer was not debited for delivery");
            var old = sink.energy;
            put(h, wire.east(), Blocks.AIR.defaultBlockState());
            var replacement = port(h, wire.east());
            h.runAfterDelay(16, () -> {
                check(h, replacement.energy > 0 && sink.energy == old, "Stale endpoint after replacement");
                h.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void publicBufferChargesOnlyWithSurplusAndDischargesIntoALoad(GameTestHelper h) {
        var wire = h.absolutePos(new BlockPos(3, 2, 2));
        var battery = port(h, wire.north());
        battery.energy = 100;
        battery.output = 300;
        var load = port(h, wire.east());
        load.capacity = 60;
        put(h, wire, MiPower.LV_CABLE.get().defaultBlockState());
        put(h, wire.west(), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        h.runAfterDelay(15, () -> {
            check(h, load.energy == 60 && battery.energy > 100 && battery.withdrawals == 0, "Surplus did not charge storage");
            put(h, wire.west(), Blocks.AIR.defaultBlockState());
            long before = battery.energy;
            load.capacity += 50;
            h.runAfterDelay(15, () -> {
                check(h, load.energy == 110 && before - battery.energy >= 50, "Public storage could not discharge");
                h.succeed();
            });
        });
    }
}
