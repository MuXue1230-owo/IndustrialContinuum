package io.github.muxue1230.mi.machines.logic;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.platform.MiPlatform;
import io.github.muxue1230.mi.process.ProcessRecipe;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Per-viewer preview. Never advance the machine, allocate a lot, roll chance outputs or reserve a port. */
public final class ProcessInspection {
    private ResourceLocation selected;
    private int step;

    public void step(int direction) { step = Integer.signum(direction); }

    public boolean pin(StructureContext ctx, ProcessMachineLogic machine) {
        if (selected == null) return false;
        var recipes = machine.orderedRecipes(ctx.level().getRecipeManager(), false);
        for (int i = 0; i < recipes.size(); i++) {
            if (recipes.get(i).id().equals(selected)) {
                machine.selectRecipe(i + 1);
                ctx.markDirty();
                return true;
            }
        }
        // The data pack changed after the player inspected the recipe.
        return false;
    }

    public CompoundTag view(StructureContext ctx, ProcessMachineLogic machine) {
        var data = new CompoundTag();
        var rows = new ListTag();
        data.put("rows", rows);
        var choices = machine.orderedRecipes(ctx.level().getRecipeManager(), false);
        var ports = PortSet.of(ctx);
        int count = choices.size();
        data.putInt("total", count);
        data.putInt("pin", machine.selectedRecipe());
        if (machine.continuous()) {
            data.putInt("in_flight", machine.inFlight());
            data.putBoolean("hold", machine.feedHeld());
        }
        if (count == 0) {
            selected = null;
            return data;
        }
        int index = find(choices, selected);
        if (index < 0) {
            index = find(choices, machine.progress().recipeId());
            if (index < 0 && machine.selectedRecipe() > 0 && machine.selectedRecipe() <= count)
                index = machine.selectedRecipe() - 1;
            if (index < 0) index = nearest(choices, ports);
        }
        index = Math.floorMod(index + step, count);
        step = 0;
        selected = choices.get(index).id();
        data.putString("id", selected.toString());
        data.putInt("index", index + 1);
        var r = choices.get(index).value();
        boolean running = selected.equals(machine.progress().recipeId()) && machine.activeBatches() > 0;
        int n = running ? machine.activeBatches() : 1;
        data.putBoolean("current", running);
        data.putInt("batches", n);
        data.putInt("duration", r.duration());
        var table = new Table(ctx, rows);
        if (!running) {
            if (machine.quota() == 0) table.row(label("quota"), "0", false);
            if (machine.storageCapacity() > 0)
                table.amount(label("storage"), machine.storageCapacity() - machine.stored(), ProcessMachineLogic.storedPerBatch(r), "");
            table.inputs(r, ports);
        }
        int occupied = running && machine.continuous() ? machine.inFlight() : n;
        var env = machine.inspectEnvironment(ctx, ports, r, occupied);
        var c = r.conditions();
        c.minTemperature().ifPresent(t -> table.temperature(label("temp"), env.temperature(), t, true));
        c.maxTemperature().ifPresent(t -> table.temperature(label("temp"), env.temperature(), t, false));
        c.minPressure().ifPresent(p -> table.pressure(env.pressure(), p, true));
        c.maxPressure().ifPresent(p -> table.pressure(env.pressure(), p, false));
        if (c.cleanliness() > 0) table.amount(label("clean"), env.cleanliness(), c.cleanliness(), "");
        c.minInputPurity().ifPresent(min -> table.row(label("purity"),
                env.inputPurity().getSerializedName() + " ≥ " + min.getSerializedName(), env.inputPurity().atLeast(min)));
        c.requiredCapabilities().forEach((cap, need) ->
                table.amount(Component.literal(cap.id().getPath()), env.capabilities().getOrZero(cap), need, ""));
        for (var use : r.energy()) if (use.power() > 0) {
            long power = use.power() * occupied;
            long have = env.availablePower(use.medium()) * occupied;
            table.row(Component.translatable("mi.check.power", Component.translatableWithFallback(
                    "mi.energy_medium." + use.medium().id().getPath(), use.medium().id().getPath())),
                    Units.formatPower(have) + " / " + Units.formatPower(power), have >= power);
        }
        table.outputs(r, ports, n);
        return data;
    }

    private static int find(List<RecipeHolder<ProcessRecipe>> choices, ResourceLocation id) {
        if (id != null) for (int i = 0; i < choices.size(); i++) if (choices.get(i).id().equals(id)) return i;
        return -1;
    }

    // Prefer the most complete single batch. This is a suggestion, never the production scheduler.
    private static int nearest(List<RecipeHolder<ProcessRecipe>> choices, PortSet ports) {
        boolean pilotOnly = ProcessMachineLogic.pilotRequested(ports, choices);
        int best = 0;
        double high = -1;
        for (int i = 0; i < choices.size(); i++) {
            var recipe = choices.get(i).value();
            if (pilotOnly && !ProcessMachineLogic.usesBlank(recipe)) continue;
            double score = 0;
            for (var in : recipe.itemInputs())
                score += Math.min(1, ports.countItems(in.ingredient()) / (double) in.count());
            for (var in : recipe.fluidInputs())
                score += Math.min(1, ports.countFluid(in) / (double) in.amount());
            score /= Math.max(1, recipe.itemInputs().size() + recipe.fluidInputs().size());
            if (score > high) {
                best = i;
                high = score;
            }
        }
        return best;
    }

    private static Component label(String key) { return Component.translatable("mi.check." + key); }

    private record Table(StructureContext ctx, ListTag rows) {
        void row(Component name, String value, boolean ok) {
            if (rows.size() >= 96) return;
            var t = new CompoundTag();
            t.putString("name", Component.Serializer.toJson(name, ctx.level().registryAccess()));
            t.putString("v", value);
            t.putBoolean("ok", ok);
            rows.add(t);
        }

        void amount(Component name, long have, long need, String unit) {
            long shortage = Math.max(0, need - have);
            row(name, have + " / " + need + unit + (shortage > 0 ? "  (−" + shortage + ")" : ""), shortage == 0);
        }

        void temperature(Component name, int have, int need, boolean min) {
            row(name, Temperature.format(have) + (min ? " ≥ " : " ≤ ") + Temperature.format(need),
                    min ? have >= need : have <= need);
        }

        void pressure(long have, long need, boolean min) {
            row(label("pressure"), String.format(Locale.ROOT, "%.2f %s %.2f bar", Units.toBar(have),
                    min ? "≥" : "≤", Units.toBar(need)), min ? have >= need : have <= need);
        }

        void inputs(ProcessRecipe r, PortSet ports) {
            for (var in : r.itemInputs()) {
                var matches = in.ingredient().getItems();
                Component name = matches.length == 0 ? label("unknown") : matches[0].getHoverName();
                if (matches.length > 1) name = name.copy().append(" +" + (matches.length - 1));
                if (!in.consumed()) name = Component.translatable("mi.check.keep", name);
                amount(name, ports.countItems(in.ingredient()), in.count(), "");
            }
            for (var in : r.fluidInputs()) {
                var fluids = in.matchingFluids();
                Component name = fluids.isEmpty() ? label("unknown") : MiPlatform.get().fluidName(fluids.getFirst());
                long eligible = ports.countFluid(in);
                amount(name, eligible, in.amount(), " mB");
                if (eligible >= in.amount()) continue;
                for (var p : ports.fluidIn) {
                    var tank = p.tank();
                    if (tank.isEmpty() || !in.matches(tank.fluid())) continue;
                    if (!in.acceptsTemperature(tank.temperature())) {
                        in.minTemperature().ifPresent(t -> temperature(name, tank.temperature(), t, true));
                        in.maxTemperature().ifPresent(t -> temperature(name, tank.temperature(), t, false));
                    }
                    var purity = tank.content().purity();
                    if (!in.acceptsPurity(purity)) {
                        in.minPurity().ifPresent(min -> row(name, purity.getSerializedName() + " ≥ " + min.getSerializedName(), purity.atLeast(min)));
                        in.maxPurity().ifPresent(max -> row(name, purity.getSerializedName() + " ≤ " + max.getSerializedName(), max.atLeast(purity)));
                    }
                }
            }
        }

        void outputs(ProcessRecipe r, PortSet ports, int n) {
            List<ItemStack> items = new ArrayList<>(), by = new ArrayList<>();
            for (var o : r.itemOutputs()) {
                var stack = o.stack().copy();
                stack.setCount(stack.getCount() * n);
                if (o.chance() >= 1) (o.byproduct() ? by : items).add(stack);
                row(Component.translatable("mi.check.out", stack.getHoverName()), stack.getCount()
                        + (o.chance() < 1 ? String.format(Locale.ROOT, "  %.1f%%", o.chance() * 100) : ""), true);
            }
            if (!items.isEmpty() || !by.isEmpty()) capacity("item_space", ports.outputsFit(items, by));
            List<TemperedFluid> main = new ArrayList<>(), other = new ArrayList<>();
            for (var f : r.fluidOutputs()) {
                (f.byproduct() ? other : main).add(new TemperedFluid(f.fluid(), f.amount() * n, f.temperature(), f.pressure(), r.fluidPurity(f)));
                row(Component.translatable("mi.check.out", MiPlatform.get().fluidName(f.fluid())), f.amount() * n + " mB", true);
            }
            if (!main.isEmpty() || !other.isEmpty()) capacity("tank_space", ports.fluidOutputsFit(main, other));
        }

        void capacity(String key, boolean fits) { row(label(key), fits ? "✓" : "×", fits); }
    }
}
