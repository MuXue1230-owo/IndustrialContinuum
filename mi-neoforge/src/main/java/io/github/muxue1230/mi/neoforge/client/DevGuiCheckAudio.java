package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.core.registry.MiSounds;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.effect.RunIndicator;
import io.github.muxue1230.mi.machines.power.ElectricMotorBlock;
import io.github.muxue1230.mi.machines.power.WaterPumpBlock;
import io.github.muxue1230.mi.multiblock.block.MiBlockStateProperties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.EnumSet;
import java.util.HashSet;

/** MI_GUICHECK_SCENE=audio, MI_GUICHECK_CREATE=1. Test world only. */
final class DevGuiCheckAudio {
    private static final BlockPos FIRST = new BlockPos(4, 90, 0);
    private static final int COUNT = 20;
    private static BlockPos motor(int n) { return FIRST.offset(n / 4, 0, n % 4); }
    private static final BlockPos LAST = motor(COUNT - 1);
    private static final BlockPos FAR = FIRST.east(32);
    private static final BlockPos PUMP = new BlockPos(-3, 90, 1);
    private static int starts, loops, stops, pumpStarts, pumpLoops, pumpStops;
    private static SoundInstance lastDrive, pumpVoice;
    private static float nominalDrive, nominalPump, nominalPitch;
    private static final java.util.Map<BlockPos, SoundInstance> drives = new java.util.HashMap<>();

    private DevGuiCheckAudio() {}

    static void tick(Minecraft mc, int t) {
        var manager = mc.getSoundManager();
        if (t == 0) {
            checkResources(mc);
            manager.addListener((sound, event, range) -> {
                if (sound.getLocation().equals(MiSounds.PUMP_SOUNDS.start().id())) pumpStarts++;
                else if (sound.getLocation().equals(MiSounds.PUMP_SOUNDS.stop().id())) pumpStops++;
                else if (sound.getLocation().equals(MiSounds.PUMP.id())) {
                    pumpVoice = sound;
                    pumpLoops++;
                }
                if (sound.getLocation().equals(MiSounds.MOTOR_RUN_SOUNDS.start().id())) starts++;
                else if (sound.getLocation().equals(MiSounds.MOTOR_RUN.id())) {
                    drives.put(BlockPos.containing(sound.getX(), sound.getY(), sound.getZ()), sound);
                    loops++;
                } else if (sound.getLocation().equals(MiSounds.MOTOR_RUN_SOUNDS.stop().id())) stops++;
                else return;
                com.mojang.logging.LogUtils.getLogger().info("[mi-audio] " + sound.getLocation() + " " + counts());
            });
            DevGuiCheck.server((level, sp) -> {
                for (int x : new int[]{0, 32})
                    level.setBlockAndUpdate(new BlockPos(x, 89, 0), Blocks.STONE.defaultBlockState());
                sp.teleportTo(.5, 90, .5);
            });
        }
        if (t == 20) {
            DevGuiCheck.server((level, sp) -> {
                for (int i = 0; i <= COUNT; i++) {
                    BlockPos pos = i == COUNT ? FAR : motor(i);
                    level.removeBlock(pos, false);
                    level.setBlockAndUpdate(pos, MiPower.ELECTRIC_MOTOR.get().defaultBlockState());
                }
            });
        }
        if (t >= 50 && t < 425) DevGuiCheck.server((level, sp) -> {
            if (t < 105) for (int i = 0; i < COUNT - 1; i++) drive(level, motor(i));
            if (t < 265) drive(level, LAST, t >= 115 && t < 185 ? 125 : 500);
            drive(level, FAR);
            if (t == 340) sp.teleportTo(32.5, 90, .5);
            if (t == 396) sp.teleportTo(.5, 90, .5);
        });
        if (t == 45) require(!powered(mc, FIRST) && !powered(mc, LAST), "idle drives");
        if (t == 325) require(powered(mc, FAR) && !drives.containsKey(FAR), "distant station already running");
        if (t == 95 || t == 245 || t == 383) {
            int expectedStops = t == 95 ? 0 : t == 245 ? COUNT - 1 : COUNT;
            require(starts == COUNT && loops == (t == 383 ? COUNT + 1 : COUNT) && stops == expectedStops, "edges at " + t);
            for (int i = 0; i < COUNT; i++) {
                boolean running = t == 95 || t == 245 && i == COUNT - 1;
                if (t != 383) require(powered(mc, motor(i)) == running, "power at " + i);
                var sound = drives.get(motor(i));
                require(sound != null && manager.isActive(sound) == running, "voice at " + i);
                if (running) require(sound.isLooping() && sound.getDelay() == 0 && sound.getVolume() > 0
                        && !sound.getSound().shouldStream(), "static loop at " + i);
            }
            if (t == 383) require(powered(mc, FAR) && drives.containsKey(FAR) && manager.isActive(drives.get(FAR)),
                    "walk into active station");
        }
        if (t == 95) {
            lastDrive = drives.get(LAST);
            nominalDrive = lastDrive.getVolume();
        }
        if (t == 165 || t == 245) {
            boolean light = t == 165;
            int band = mc.level.getBlockState(LAST).getValue(RunIndicator.LOAD);
            require(lastDrive == drives.get(LAST) && manager.isActive(lastDrive) && band == (light ? 2 : 8),
                    "drive phase lost or wrong delivered work band " + band);
            float volume = lastDrive.getVolume();
            require(light ? volume < .75f * nominalDrive : volume > .94f * nominalDrive, "drive gain " + volume);
        }
        if (t == 328) require(!powered(mc, LAST) && stops == COUNT && !manager.isActive(drives.get(LAST)), "actual stop");
        if (t == 460) {
            require(starts == COUNT && loops == COUNT + 1 && stops == COUNT
                    && drives.values().stream().noneMatch(manager::isActive), "departure");
            DevGuiCheck.server((level, sp) -> {
                level.removeBlock(PUMP, false);
                level.setBlockAndUpdate(PUMP, MiPower.WATER_PUMP.get().defaultBlockState());
                var source = PUMP.below();
                for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL)
                    level.setBlockAndUpdate(source.relative(d), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(source.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(source, Blocks.WATER.defaultBlockState());
            });
        }
        if (t > 460 && t <= 605) DevGuiCheck.server((level, sp) -> {
            var pump = (WaterPumpBlock.PumpBlockEntity) level.getBlockEntity(PUMP);
            if (t == 528) pump.writeControl("SPEED", 25);
            if (t == 605) pump.writeControl("RUN", 0);
            pump.take(1000);
            pump.accept(200, 0);
        });
        if (t == 515) {
            require(pumpVoice != null && manager.isActive(pumpVoice), "missing pump voice");
            nominalPump = pumpVoice.getVolume();
            nominalPitch = pumpVoice.getPitch();
        }
        if (t == 590) {
            var pump = (WaterPumpBlock.PumpBlockEntity) mc.level.getBlockEntity(PUMP);
            require(pump.animRpm() == 30 && pumpLoops == 1 && manager.isActive(pumpVoice), "pump phase or speed");
            require(pumpVoice.getVolume() < nominalPump * .75f && pumpVoice.getPitch() < nominalPitch * .85f,
                    "pump did not follow delivered flow");
            com.mojang.logging.LogUtils.getLogger().info("[mi-audio] pump 100% -> 25%, rpm={}, gain={} -> {}, pitch={} -> {}",
                    pump.animRpm(), nominalPump, pumpVoice.getVolume(), nominalPitch, pumpVoice.getPitch());
        }
        if (t == 668) {
            require(pumpStarts == 1 && pumpLoops == 1 && pumpStops == 1 && !manager.isActive(pumpVoice),
                    "pump transitions " + pumpStarts + "/" + pumpLoops + "/" + pumpStops);
            com.mojang.logging.LogUtils.getLogger().info("[mi-audio] PASS " + counts());
            mc.stop();
        }
    }

    /** Resolve against the real client registries, loaded subtitle keys and resource packs. */
    private static void checkResources(Minecraft mc) {
        var missing = EnumSet.allOf(MachineTrack.class);
        var machineSounds = new HashSet<ResourceLocation>();
        int mapped = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!MiConstants.MOD_ID.equals(id.getNamespace())) continue;
            var track = MachineTrack.of(block);
            if (track == null) continue;
            var state = block.defaultBlockState();
            require(state.hasProperty(MiBlockStateProperties.ACTIVE) || state.hasProperty(BlockStateProperties.POWERED),
                    "no synchronized power flag for " + id);
            missing.remove(track);
            var cycle = track.cycle;
            machineSounds.add(cycle.start().id());
            machineSounds.add(cycle.run().id());
            machineSounds.add(cycle.stop().id());
            mapped++;
        }
        require(missing.isEmpty(), "unreachable machine tracks " + missing);
        int assets = 0;
        var random = RandomSource.create(1);
        for (var id : BuiltInRegistries.SOUND_EVENT.keySet()) {
            if (!MiConstants.MOD_ID.equals(id.getNamespace())) continue;
            var event = mc.getSoundManager().getSoundEvent(id);
            require(event != null && event.getWeight() > 0, "missing event " + id);
            var subtitle = event.getSubtitle();
            require(subtitle != null && !subtitle.getString().startsWith("subtitles.mi."), "missing subtitle " + id);
            var sound = event.getSound(random);
            require(mc.getResourceManager().getResource(sound.getPath()).isPresent(), "missing audio " + id);
            if (machineSounds.remove(id)) require(sound.shouldPreload() && !sound.shouldStream(), "preload " + id);
            assets++;
        }
        require(machineSounds.isEmpty(), "missing machine sounds " + machineSounds);
        com.mojang.logging.LogUtils.getLogger().info("[mi-audio] mapped={} tracks={} resources={}",
                mapped, MachineTrack.values().length, assets);
    }

    private static boolean powered(Minecraft mc, BlockPos pos) {
        var state = mc.level.getBlockState(pos);
        require(state.is(MiPower.ELECTRIC_MOTOR.get()), "motor missing at " + pos);
        return state.getValue(BlockStateProperties.POWERED);
    }

    private static void drive(ServerLevel level, BlockPos pos) {
        drive(level, pos, 500);
    }

    private static void drive(ServerLevel level, BlockPos pos, int input) {
        if (level.getBlockEntity(pos) instanceof ElectricMotorBlock.MotorBlockEntity motor) {
            motor.endpoint(EnergyMedium.MECHANICAL).extract(500);
            motor.endpoint(EnergyMedium.ELECTRIC).accept(input, 0);
        }
    }

    private static String counts() {
        return "starts=" + starts + " loops=" + loops + " stops=" + stops;
    }

    private static void require(boolean ok, String label) {
        if (!ok) throw new IllegalStateException("[mi-audio] " + label + " " + counts());
    }
}
