package io.github.muxue1230.mi.logistics.port;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.port.PortRateLimit;
import io.github.muxue1230.mi.api.port.TokenBucket;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** One path for public queries, machine transfers and network solves. Never retain these views in a network cache. */
public final class PortViews {
    private PortViews() {}

    private static boolean live(BlockEntity owner) {
        return !owner.isRemoved() && owner.getLevel() instanceof ServerLevel level && level.isLoaded(owner.getBlockPos())
                && level.getBlockEntity(owner.getBlockPos()) == owner;
    }

    public static boolean hasItems(@Nullable BlockEntity owner) {
        return owner instanceof ItemEndpoint || owner instanceof ItemEndpoint.Sided;
    }

    public static @Nullable ItemEndpoint item(@Nullable BlockEntity owner, Direction side) {
        if (owner == null || side == null || !hasItems(owner) || !live(owner)) return null;
        var port = owner instanceof ItemEndpoint.Sided sided ? sided.itemEndpoint(side) : (ItemEndpoint) owner;
        return port == null ? null : new Items(owner, side, port);
    }

    public static @Nullable FluidEndpoint fluid(@Nullable BlockEntity owner, Direction side) {
        if (owner == null || side == null || !live(owner)) return null;
        var port = owner instanceof FluidEndpoint.Sided sided ? sided.endpoint(side)
                : owner instanceof FluidEndpoint f ? f : null;
        return port == null ? null : new Fluids(owner, side, port);
    }

    /** Multiple sides can expose a single tank. Only sample and drain it once per network solve. */
    public static boolean sameFluid(FluidEndpoint first, FluidEndpoint second) {
        return first == second || first instanceof Fluids a && second instanceof Fluids b
                && a.owner == b.owner && a.initial == b.initial;
    }

    /** Some providers already charge their bucket. Consume only the remainder after an actual transfer. */
    private record Allowance(@Nullable TokenBucket bucket, long now, long available) {
        static final Allowance UNLIMITED = new Allowance(null, 0, Long.MAX_VALUE);

        static Allowance of(BlockEntity owner, Object port) {
            var limit = port instanceof PortRateLimit.Limited perFace ? perFace
                    : owner instanceof PortRateLimit.Limited shared ? shared : null;
            if (limit == null) return UNLIMITED;
            var bucket = limit.bucket();
            var rate = limit.rateLimit();
            if (!bucket.limit().equals(rate)) bucket.setLimit(rate);
            if (rate.unlimited()) return UNLIMITED;
            long now = owner.getLevel().getGameTime();
            return new Allowance(bucket, now, bucket.available(now));
        }

        void charge(long used) {
            if (used <= 0 || bucket == null) return;
            long paid = Math.max(0, available - bucket.available(now));
            if (paid < used) bucket.take(used - paid, now);
        }
    }

    private record Items(BlockEntity owner, Direction side, ItemEndpoint initial) implements ItemEndpoint {
        private @Nullable ItemEndpoint current() {
            if (!live(owner)) return null;
            return owner instanceof Sided s ? s.itemEndpoint(side) : initial;
        }

        @Override public ItemStack insert(ItemStack stack, boolean simulate) {
            var port = current();
            if (stack.isEmpty() || port == null) return stack;
            var limit = Allowance.of(owner, port);
            int n = (int) Math.min(stack.getCount(), limit.available);
            if (n == 0) return stack;
            var left = port.insert(stack.copyWithCount(n), simulate);
            int moved = n - Math.clamp(left.getCount(), 0, n);
            if (!simulate) limit.charge(moved);
            return moved == 0 ? stack : stack.copyWithCount(stack.getCount() - moved);
        }

        @Override public ItemStack extract(Predicate<ItemStack> filter, int amount, boolean simulate) {
            var port = current();
            if (amount <= 0 || port == null) return ItemStack.EMPTY;
            var limit = Allowance.of(owner, port);
            int n = (int) Math.min(amount, limit.available);
            if (n == 0) return ItemStack.EMPTY;
            var result = port.extract(filter, n, simulate);
            int moved = Math.clamp(result.getCount(), 0, n);
            if (!simulate) limit.charge(moved);
            return result.copyWithCount(moved);
        }

        @Override public int count(Predicate<ItemStack> filter) {
            var port = current();
            return port == null ? 0 : Math.max(0, port.count(filter));
        }
    }

    private record Fluids(BlockEntity owner, Direction side, FluidEndpoint initial) implements FluidEndpoint {
        private @Nullable FluidEndpoint current() {
            if (!live(owner)) return null;
            return owner instanceof Sided s ? s.endpoint(side) : initial;
        }

        @Override public TemperedFluid offer() {
            var port = current();
            if (port == null) return TemperedFluid.EMPTY;
            var fluid = port.offer();
            return fluid.isEmpty() ? TemperedFluid.EMPTY
                    : fluid.withAmount(Math.min(fluid.amount(), Allowance.of(owner, port).available));
        }

        @Override public TemperedFluid take(long amount) {
            var port = current();
            if (amount <= 0 || port == null) return TemperedFluid.EMPTY;
            var limit = Allowance.of(owner, port);
            long n = Math.min(amount, limit.available);
            if (n == 0) return TemperedFluid.EMPTY;
            var result = port.take(n);
            if (result.isEmpty()) return TemperedFluid.EMPTY;
            long moved = Math.min(n, result.amount());
            limit.charge(moved);
            return result.withAmount(moved);
        }

        @Override public long receive(TemperedFluid fluid, boolean simulate) {
            var port = current();
            if (fluid.isEmpty() || port == null) return 0;
            var limit = Allowance.of(owner, port);
            long n = Math.min(fluid.amount(), limit.available);
            if (n == 0) return 0;
            long moved = Math.clamp(port.receive(fluid.withAmount(n), simulate), 0, n);
            if (!simulate) limit.charge(moved);
            return moved;
        }

        @Override public long pumpHead() {
            var port = current();
            return port == null ? 0 : port.pumpHead();
        }
        @Override public long backPressure() {
            var port = current();
            return port == null ? Long.MAX_VALUE : port.backPressure();
        }
    }
}
