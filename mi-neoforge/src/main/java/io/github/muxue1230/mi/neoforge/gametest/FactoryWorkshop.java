package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.control.SensorBlock;
import io.github.muxue1230.mi.material.MiMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.muxue1230.mi.neoforge.gametest.FactoryLine.expect;

/** Finite raw stock, real crafting recipes, and one player-programmable redstone output per machine. */
final class FactoryWorkshop {
    private final ServerLevel world;
    private final BlockPos origin;
    private final Map<String, Cell> cells = new LinkedHashMap<>();

    record Cell(int cost, BlockPos plc, BlockPos supply, BlockPos tray, Container grid, Container outlet) {}

    FactoryWorkshop(ServerLevel world, BlockPos origin) {
        this.world = world;
        this.origin = origin;
    }

    Map<String, Cell> cells() { return cells; }

    private void install(BlockPos pos, BlockState state) {
        expect(world.isEmptyBlock(pos) && world.setBlock(pos, state, 3),
                "Workshop collision at " + pos.subtract(origin) + " for " + state);
    }

    private BlockPos sensor(BlockPos container, Direction side, String label) {
        var pos = container.relative(side);
        install(pos, MiControl.INVENTORY_SENSOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, side.getOpposite()));
        ((SensorBlock.SensorBlockEntity) world.getBlockEntity(pos)).setLabel(label);
        return pos;
    }

    void cell(String name, BlockPos port, Direction out, Direction behind, String recipe, int batches) {
        var tray = port.relative(out);
        var grid = tray.relative(behind);
        install(tray, Blocks.HOPPER.defaultBlockState().setValue(BlockStateProperties.FACING_HOPPER, out.getOpposite()));
        install(grid, Blocks.CRAFTER.defaultBlockState().setValue(BlockStateProperties.ORIENTATION,
                FrontAndTop.fromFrontAndTop(behind.getOpposite(), Direction.UP)));
        var inventory = (Container) world.getBlockEntity(grid);
        int cost = 0;
        expect(recipe.length() == 9, "Invalid crafter layout " + recipe);
        for (int slot = 0; slot < 9; slot++) {
            char symbol = recipe.charAt(slot);
            if (symbol == ' ') continue;
            var item = switch (symbol) {
                case 'S' -> MiMaterials.item(MiConstants.id("steel"), MiConstants.id("ingot")).orElseThrow();
                case 'R' -> MiMaterials.item(MiConstants.id("steel"), MiConstants.id("rod")).orElseThrow();
                case 'F' -> Items.FLINT;
                case 'B' -> Items.IRON_BLOCK;
                case 'I' -> Items.IRON_INGOT;
                case 'C' -> Items.COPPER_INGOT;
                default -> throw new IllegalArgumentException("Unknown ingredient " + symbol);
            };
            inventory.setItem(slot, new ItemStack(item, batches));
            cost++;
        }
        var side = out == Direction.UP ? Direction.NORTH : Direction.UP;
        var plc = grid.relative(behind);
        expect(world.isEmptyBlock(plc), "PLC obstructed at " + plc.subtract(origin));
        cells.put(name, new Cell(cost, plc, sensor(grid, side, "mill_" + name + "_supply"),
                sensor(tray, side, "mill_" + name + "_tray"), inventory, (Container) world.getBlockEntity(tray)));
    }

    /** A hopper belongs to the next segment at each turn. Never replace an existing machine or belt. */
    void route(BlockPos from, Direction direction, int count) {
        for (int i = 0; i < count; i++) {
            install(from.relative(direction, i), Blocks.HOPPER.defaultBlockState()
                    .setValue(BlockStateProperties.FACING_HOPPER, direction));
        }
    }

    void verify(List<String> events) {
        for (var entry : cells.entrySet()) {
            var cell = entry.getValue();
            expect(cell.grid.isEmpty() && cell.outlet.isEmpty(), "Undelivered crafter stock " + entry.getKey());
        }
        events.add("crafters=" + cells.size() + " inputs_consumed=true trays_empty=true");
    }
}
