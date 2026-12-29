package io.github.muxue1230.mi.api.fluid;

import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mi.api.unit.FixedMath;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.ApiStatus;

/**
 * 一个压力容器使用一个实例。只负责进料、泄压和破裂判定、损毁锁存与累计计量。
 * 容器先检查流体种类和分层限制，按返回值扣料、混合、排放。模拟与实际返回一致，模拟不改状态。
 * 所有压力均为绝对 Pa，流量与库存均为 mB。
 *
 * @since 0.9.0
 */
@ApiStatus.Experimental
public final class VesselSafety {
    public enum Action { ACCEPT, RELIEVE, BLOCK, RUPTURE, LOCKED }

    /**
     * 从上游扣 consumed，向本罐加入 retained。一般情况下 consumed = retained.amount + released。
     * RUPTURE 时拒收进料，released 是应一次性排空的原库存。LOCKED 时所有量均为零。
     */
    public record Intake(Action action, long consumed, TemperedFluid retained, long released) {}

    /** 定比泄压阀。超过额定压力直接破裂。未超过额定值时，仅高于整定值的进料按千分比泄放。 */
    public record FixedValve(long ratedPa, long settingPa, int ventPermille) {
        public FixedValve {
            if (ratedPa <= 0 || settingPa <= 0 || settingPa > ratedPa || ventPermille < 0 || ventPermille > 1000)
                throw new IllegalArgumentException("Invalid fixed valve");
        }
    }

    private long vented;
    private boolean ruptured;

    public boolean ruptured() { return ruptured; }
    public long vented() { return vented; }

    /** 维修条件由设备检查。只解锁本容器，不重置泄放计数、恢复物料或清除其他故障。 */
    public boolean repair() {
        if (!ruptured) return false;
        ruptured = false;
        return true;
    }

    /** 单罐定比策略。破裂排空计入累计泄放，超过剩余容量的来料留给上游。 */
    public Intake receive(FixedValve valve, TemperedFluid feed, long stored, long capacity, boolean simulate) {
        if (ruptured) return none(Action.LOCKED);
        long space = space(stored, capacity);
        if (feed.isEmpty()) return none(Action.ACCEPT);
        if (feed.pressure() > valve.ratedPa()) return rupture(stored, true, simulate);
        long n = Math.min(space, feed.amount());
        if (feed.pressure() <= valve.settingPa()) return accept(feed, n);
        long out = FixedMath.mulDiv(n, valve.ventPermille(), 1000);
        return relieve(feed, valve.settingPa(), n, out, simulate);
    }

    /**
     * Core 分层罐策略。无阀时传 0，超过耐压时由当前 VesselStrength 决定阻塞或爆破。
     * 有阀时按压比折算气体，液体只降压，满罐继续超压进料时全量泄放。
     * 保留原有计量口径，vented 只累计阀门排放，爆破时的 released 单独计入环境。
     */
    public Intake receiveTank(StructureContext ctx, long ratedPa, long valvePa, boolean gas,
                              TemperedFluid feed, long stored, long capacity, boolean simulate) {
        if (ruptured) return none(Action.LOCKED);
        if (ratedPa <= 0 || valvePa < 0) throw new IllegalArgumentException("Invalid vessel pressure");
        long space = space(stored, capacity);
        if (feed.isEmpty()) return none(Action.ACCEPT);
        long limit = Math.min(ratedPa, valvePa);
        if (limit > 0 && feed.pressure() > limit) {
            if (space == 0) return relieve(feed, limit, feed.amount(), feed.amount(), simulate);
            long keep = gas ? Math.max(1, FixedMath.mulDiv(feed.amount(), limit, feed.pressure())) : feed.amount();
            long n = Math.min(space, keep);
            long used = n;
            if (gas) {
                // ceil(n * pressure / limit) without overflowing a long or rounding through double.
                used = Math.min(feed.amount(), FixedMath.mulDiv(n, feed.pressure(), limit));
                if (used < feed.amount() && FixedMath.mulDiv(used, limit, feed.pressure()) < n) used++;
            }
            return relieve(feed, limit, used, used - n, simulate);
        }
        if (feed.pressure() > ratedPa) {
            long burst = Math.max(ratedPa, VesselStrength.get().burstPressure(ctx, ratedPa));
            return feed.pressure() > burst ? rupture(stored, false, simulate) : none(Action.BLOCK);
        }
        return accept(feed, Math.min(space, feed.amount()));
    }

    private static long space(long stored, long capacity) {
        if (stored < 0 || capacity < 0) throw new IllegalArgumentException("Negative inventory or capacity");
        return Math.max(0, capacity - stored);
    }

    private static Intake none(Action action) {
        return new Intake(action, 0, TemperedFluid.EMPTY, 0);
    }

    private static Intake accept(TemperedFluid feed, long amount) {
        return new Intake(Action.ACCEPT, amount, feed.withAmount(amount), 0);
    }

    private Intake relieve(TemperedFluid feed, long limit, long used, long out, boolean simulate) {
        if (!simulate) vented = FixedMath.add(vented, out);
        return new Intake(Action.RELIEVE, used, feed.withPressure(limit).withAmount(used - out), out);
    }

    private Intake rupture(long stored, boolean count, boolean simulate) {
        if (!simulate) {
            ruptured = true;
            if (count) vented = FixedMath.add(vented, stored);
        }
        return new Intake(Action.RUPTURE, 0, TemperedFluid.EMPTY, stored);
    }

    /** 写入原有的 vented 和 ruptured 两个字段。不要放进配置复制数据。 */
    public void save(CompoundTag tag) {
        tag.putLong("vented", vented);
        tag.putBoolean("ruptured", ruptured);
    }

    /** 兼容没有损毁或计数字段的旧存档。 */
    public void load(CompoundTag tag) {
        vented = Math.max(0, tag.getLong("vented"));
        ruptured = tag.getBoolean("ruptured");
    }
}
