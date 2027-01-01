# Industrial Continuum (InCon) Player Manual

Welcome to **Industrial Continuum (InCon, mod ID `mi`)**. This mod centers on multiblock industrial plants, real thermodynamic and metallurgical processes, synchronized AC/DC power grids, unattended mining and maintenance, and dual-ISA native firmware PLCs. Start with a hand crusher and brick furnace, then grow into integrated steelworks, nonferrous refineries, petrochemical crackers, cleanroom wafer fabs, an interactive reverse engineering lab, and a networked fleet of programmable controllers.

For exact dimensions, port rules and complete recipes of all 63 facilities, see the [Facility Reference](manual-reference.en.md). For line sizing and ratios, see [production ratios](balance.md) (Chinese). For PLC programming, hardware selection and assembly, see the [PLC guide](plc.md) and [assembly reference](plc-asm.md). For engineering properties and optional MI-P inspection, see [MI-P documentation](mi-p.md); for tech-pack interoperability, see the [compatibility matrix](compat.md).

**Before upgrading a world, back it up and switch off unused heaters.** Furnaces, boilers and electric heaters with a thermostat can draw fuel, heat or power to warm up and hold temperature even when inputs are missing or the batch quota is zero. If your PLC used to save energy by cutting the feed or setting the quota to zero, write `.heat := 0` to turn off the heater or `.run := 0` to stop the machine. Read `.on` to confirm shutdown. See the [brick furnace example](../mi-plc/examples/kiln.c).

### Seven In-Game Guides (Patchouli)

With Patchouli installed, every player receives the green **Industrial Foundations** book on first joining a world, and all seven guide recipes unlock automatically in the recipe book:

| Guide | Cover | How to obtain | What it covers |
|---|---|---|---|
| **Industrial Foundations** | Green | Starter gift (spare: book + stick) | Day-one steelworks, building rules, T0–T2 tech path, energy, fluids, logistics, safety and worldgen |
| **Senior Engineer’s Guide** | Blue | Book + flint | All 62 3D layouts & trial runs, AC/DC synchronized grids, T3–T5 & MI-P service parts, all 18 R&D lab projects, maintenance and PLC hardware |
| **PLC Fundamentals** | Red | Book + redstone dust | Test bench wiring, basic rules, LD, FBD, SFC, ST, Unicode strings, shared `#@use` libraries, forcing and F8 fault jump |
| **PLC Advanced Control** | Purple | Book + redstone + repeater | Factory Controller orders, inventory transactions, 64-PLC rooms, fiber/wireless trunks, SPI cards, HID input, displays/GBR888, BIOS, MMU paging and 16 MHz clocks |
| **PLC: Mastering MI-C** | Cyan | Book + redstone + copper ingot | Complete freestanding MI-C textbook: types & ABI, preprocessor, 7 standard headers, shared headers, full `miplcstd.h`, bare-metal MMU/DMA/BIOS and C/ASM interop |
| **PLC: Mastering MI-CISC** | Brown | Book + redstone + iron ingot | Dual-mode CISC II (16-bit) & CISC III (32-bit FPU), register aliases, CR0/CR_LIMIT, SIB addressing, hardware RLO ladder ops, 16 HW Function Blocks, atomic blocks and all 204 opcodes |
| **PLC: Mastering MI-RISC** | Gray | Book + redstone + gold ingot | RISC I/II/III fixed 32-bit architecture, 5 formats, barrel shifter, full predication, `ADDA`/`SUBA`, multi-register frames, FPU vs soft-float and all 53 opcodes |

Every core facility in MI is a multiblock: throughput, power draw, purity, temperature, pressure and yield come from the physical structure and operating conditions rather than upgrade cards inside a single block. Facilities expose clear capabilities and physical limits; plant layout, byproduct loops, grid stability and control software are yours to engineer.

## 1 Building Multiblocks

1. **Lay out the shell**: follow the dimensions in the [Facility Reference](manual-reference.en.md) or project the 3D hologram from the **Senior Engineer’s Guide**, centering the controller on the front face (facing outward). Fixed and modular structures form in all 8 horizontal/mirrored orientations.
2. **Swap casing for ports**: replace permitted casing cells with the ports you need—item input/output, fluid input/output, LV/MV/HV/EHV/UHV energy, shaft, line link, heat or maintenance ports—within each type's min/max rules.
   - **Item and fluid ports are optional**: every process controller includes small internal storage (9 input slots, 9 output slots, plus 3 output fluid tanks when no fluid ports are fitted). You can form a plant without ports and move items by hand in its screen, though fluids and gases cannot enter or leave without fluid ports (and full internal tanks halt production). Fit ports whenever automating or piping fluids.
3. **Forming and diagnostics**: structures form automatically once complete. Right-clicking any member block (controller, casing, glass or port) with a **wrench** checks and forms immediately, printing the exact first wrong or missing cell in chat if unformed. Empty-hand right-clicking an unformed controller reports missing blocks instead of opening a screen. Blocks with native wrench actions (breakers, gearboxes, valves) keep their own action—wrench another member cell instead. Sneak-right-clicking a controller with a wrench rotates its facing.
4. **Once formed**: casings merge into seamless connected textures and ports open. Output ports automatically push products into adjacent inventories, pipes, conveyors or downstream input ports, overflowing into internal storage if blocked. Internal storage never auto-pushes; breaking the controller drops its items and spills its fluids (counting toward pollution).

**Modular structures** (coke oven, flotation plant, copper-zinc plant, electrolysis plant, alumina refinery, aluminum potline, petrochemical plant, wafer fab, fluid tank, steam turbine, gas turbine, battery bank, flow battery, mining rig) consist of a head, repeating middle sections and a tail. Adding sections scales capacity, parallel batches or output up to each plant's limit.

**Module slots**: specialized internal cells unlock capabilities when fitted with matching modules:
- Acid plant & copper-zinc plant head: **catalyst bed** enables sulfuric acid synthesis.
- Flotation plant sections: **flotation cell**, **magnetic separator** or **eddy current separator**.
- Machining center (4 stations): **lathe**, **milling machine**, **drill press**, **grinder** (or researched **5-axis spindle**, worth two milling machines). All operations listed by a recipe must be present; duplicate tools run in parallel.
- Chemical reactor (2 slots): mix **agitator**, **heating jacket**, **cooling coil** and **catalyst bed** for target reactions.
- Reverse engineering lab (3 slots): **precision sectioning stage**, **microscopy station** and **composition spectrometer**.

### Screens & Status

**Facility screen**: right-click any block of a formed structure with an empty hand to open its screen; sneak-right-click a port to open the port's own screen, or sneak-right-click the controller/casing for a quick chat status readout. Right-clicking any member while holding a matching wear replacement performs a manual swap; holding ordinary blocks or tools behaves normally.
- Left and right 3×3 grids map to item input and output ports (Shift-click moves items in; arrows cycle multiple ports; the final page is **Internal** storage).
- The center shows progress, on/off control and recipe selection; the right sidebar lists fluid levels (hover for temperature, pressure and purity), energy/shaft telemetry and exposed data points. Facilities without item ports automatically use a compact layout.
- Single-block machines (ports, valves, motors, gearboxes, assembly benches, robotic arms, sorters, sensors, pumps, blowers, basic controllers, environment monitors, chimneys and outfalls) also open screens on empty-hand right-click.

**Optional overlays & previews**:
- **Jade**: inspect any member block of a formed structure for live status, reason codes, progress, temperature, fluids, power and wear life; aim at pipes for temperature/pressure ratings, flow and corrosion level.
- **JEI & native EMI**: dedicated categories for every process (time, energy, temperature, pressure, purity, cleanliness, required modules and byproduct chances) plus a rotatable, sliceable 3D **Multiblock Structure** view with full bill of materials (press U on a wrench or R on a controller). Unified ingots are hidden cleanly.
- **Ponder** (bundled with Create on 1.21.1): hold **W** on any facility controller for a layer-by-layer animated build walkthrough highlighting ports and modules.
- **Viewing windows**: replace casing beside/above steam turbine rotor stages, machining center walls/roof or reactor module slots with **industrial glass** to watch animated rotors, machine tools and agitators run at actual speed.

**Status and sleep**: top indicators show machine state (off, idle, running, blocked, maintenance, faulted) and exact reason codes (no input, output full, no power, too cold, low pressure, low purity, low cleanliness, missing module, flooded, worn out, overpressure, hardware fault). Idle plants sleep with near-zero server cost and wake immediately when inputs arrive; faults latch until resolved.

### Check a stalled batch

Press **D** or click **?** beside the status line. On a converter, use the arrows to preview `mi:converter/steel`. A reading of `1008 / 1296 mB (−288)` calls for another 288 mB of hot metal. Metal below 1200 °C is excluded and its temperature is shown separately. Scroll to see the remaining checks. Select **Ports** and click a row to return to the world with that port highlighted for ten seconds.

Browsing never charges the machine or changes the recipe. **Lock recipe** restricts the next charge to your selection. **Auto** restores automatic matching. PLC writes affect the same setting. Once a batch starts, its inputs are already paid for. The panel checks its operating conditions and space for guaranteed recipe outputs. Random drops and material quality can change actual space requirements. Equipment without generic process recipes opens directly on the port list.

**Follow a blockage.** Sneak-use a multimeter on a pipe with no flow. Check for a source and compare the inlet pressure with the receiving pressure. If a valve is closed, use **Locate** to highlight it. Probe that valve directly. A 100% setting with 0% effective opening calls for a redstone check. On a cable the meter can locate an adjacent open breaker. With a phase reference it also shows AC frequency and phase angle.

**Capture a pulse.** Sneak-use the portable oscilloscope on a redstone lamp fed through a repeater. Send a pulse, press **Hold** and switch A and B between input and output. Each channel scales independently. Compare the readouts for magnitude. Select a 40, 120 or 240 tick window. Redstone is sampled every tick. Lines are read every five ticks from the most recent network solution. Closing the scope clears the traces.

### Service & Spares

**Wear parts**: jaw plates, blast furnace refractory linings, EAF carbon electrodes, machining tools, drawing dies, rolling stand rolls, turbine blades and generator windings, mining rig cutter picks and catalyst beds wear with use (accelerated by overheating or reverse power) and stop the plant when exhausted.

**Manual and unattended replacement**:
- Manual swap: right-click any member of a formed structure while holding enough replacement parts (stop/cool first if safety conditions apply).
- Automatic maintenance: install a **maintenance port** (`mi:maintenance`, max 1 per structure) in a port cell. It offers **4 spare slots** (accepting only valid replacements for that plant) and **2 scrap slots** (receiving spent parts; worn jaw plates, tools, dies, rolls, blades and picks remelt in the EAF). Spares placed in ordinary item inputs are never used for maintenance.
- **Hot-swap vs safe-shutdown swap**: machining tools, drawing dies and catalyst beds hot-swap in 2–5 s without stopping. Jaw plates, electrodes, furnace linings, rolls, cutter picks, turbine blades and windings require the plant to be stopped and safe (e.g. blast furnace below 600 °C, turbines below 300 rpm), entering maintenance mode until complete.
- **Control commands**: trigger swaps via PLC (`<dev>.<part>.replace := 1`), basic controller (`REPLACE <dev> <part>`) or Factory Controller (`CALL("mi:maintain", ...)`). Monitor `<dev>.maint` (`0` idle, `1` swapping, `2` missing spares, `3` rejected by safety condition), `<dev>.<part>.remaining` (`0–1`), `.spares`, `.swapping` and `.life_factor`. Writing `<stand>.roll := 1/2/3` on a rolling stand switches roll profiles and returns the old roll with remaining durability intact to the scrap slot.

### Blueprints & Builders

**Engineering blueprint**: craft from 8 paper around 1 lapis lazuli. Right-click an unformed controller to project the full structure: missing cells show cyan ghost frames, wrong cells red frames, and the action bar names the expected vs actual block under your crosshair. Right-click air to cycle layer views; sneak-right-click air to clear. New modular plants start at minimum length.

**Plan a larger plant.** Sneak-right-click the controller with the Engineering Blueprint. For an electrolysis plant, use **+** to select four cells and **Mirror** to flip the layout. North is up. Scroll over the plan to change floors. Left- or right-click cyan cells to cycle through ports or modules. Fit at least one power port. The list on the right counts missing parts. Red lines show port limits, missing roles and required modules. Scroll over the list to read more. Click the group number to change segment families.

**Apply plan** saves your choices to the controller and starts the projection. The auto-builder will leave a designated port cell empty until you supply the correct part. It will not remove old walls. Stop your equipment and clear obstructions before extending the line. **Cancel** discards the draft. **Use defaults** clears the saved plan.

**Auto builder**: place against an unformed controller, attach a chest of building blocks and supply LV power. It places one block every 5 ticks bottom-up (1 kJ per block), automatically forming the plant on completion. It only fills air, never breaks wrong blocks, and skips cells lacking materials.

### Copy a Production Line

**Config Copier** (single-device safe copy): sneak-right-click a source machine to capture settings, right-click a matching target to apply, with optional label/binding prefix remapping. Like the Create 6.0.11 safe-NBT schematic bridge, it copies **only settings**—never items, fluids, stored energy, wear, programmed chips, prismarine screens, rolls or pump drain authorization.

**Factory Surveyor & Factory Builder** (whole-line construction from real materials):
1. **Survey**: sneak-right-click two opposite corners with a Factory Blueprint (inclusive, skips air). Maximum 64 blocks per edge, 32,768 volume and 2,048 non-air blocks. Only layout and safe settings are stored.
2. **Stage and align**: place a single chest or barrel directly beneath a **Factory Builder** containing plain, unrenamed materials. Right-click the builder with the blueprint, then open its screen. Construction anchors one block south and expands east, south and up. In **Layout**, rotate, mirror and press Enter to save a prefix for labels and bindings.
3. **Preview and build**: enable **Preview** and hold the blueprint to verify placement; check **Parts** for red shortages and supply everything before starting. Matching blocks already in place are skipped; obstacles or shortages pause construction until cleared. Cancelling keeps placed blocks.
4. **Optional PLC commissioning**: by default only empty PLC chassis are placed. Enable **Fit PLC** to take one CPU, one RAM and one blank ROM per sourced program in chest order and flash them (leaving controllers stopped). Missing libraries or build failures return parts and keep source pending; binary-only chassis record ROM requirements only. Wrench each machine to form, then verify bindings, drain permissions and room pairings before starting.

### Cleanrooms & Rolling

**Cleanroom** (spatial structure): enclose a completely sealed room (floor and ceiling included) with **clean wall panels** and **clean glass** (use iron doors or iron trapdoors—open doors always count as leaks). Embed a **cleanroom controller** into a wall from outside (facing inward) and place **HEPA filter units** in the ceiling or walls. The controller flood-fills up to 32,768 interior blocks (max 64 per edge). Once sealed and powered (5 W/m³, min 100 W), it purges for 30 s and grants every facility inside a cleanliness bonus of `min(4, filters × 128 ÷ volume)` on top of its own filters. Any breach removes the bonus on the next 5-second rescan.

**Hot rolling line order** (composite structure): chain from a **Continuous Caster** through link ports into **0–6 Rolling Stands**, up to **1 Flying Shear** and up to **1 Coiler** in strict order. If the caster reports an invalid line, check downstream station order, counts and link port facings.

### Chunk Loading & Admin

**Industrial chunk loader**: draws 2 kW LV AC to keep its 3×3 chunk area loaded while powered, releasing after 40 ticks (2 s) without power. Overlapping loaders release safely by reference count. Back critical loaders with a supercapacitor or battery bank.

**Server administration**:
- `/mi profile [count]` (op level 2): ranks formed multiblocks by average logic tick time (µs); `/mi profile reset` clears stats.
- **Legacy placeholders & save migration**: removed block IDs remap to legacy placeholders that report their old ID and drop stored items when broken; controllers and structure indices migrate cleanly via `mi_data_version`.

## 2 Getting Started (from day one to your first steel)

You can start with iron and bronze and design your own plant using the eight steps below. For a working line to copy, craft a **First Steel Plan**. The drawing includes its own power supply and uses Overworld materials. You can leave PLCs and research for later.

**Mark the site.** Combine one paper, one coal and one raw iron. Face into a clear 16×16 site with 11 blocks of headroom. Right-click the top of the near left corner. Hold the plan in your offhand to place blocks. With the plan in your main hand, sneak and scroll to page through the materials. Right-click air to change layers. After layer 11 you see the whole plant. Sneak and right-click air to hide it. Check red frames for a wrong block, facing or blocked cavity. With Ponder installed, hold W over the plan for a tour.

**Gather supplies.** The 702 blocks exclude the foundation. Start with 310 refractory bricks, 152 machine casings, 121 coke oven bricks and 36 smooth stone. Follow the list for each layer. Craft the furnace gas outlet from a fluid output port, a piston and purple dye. Check that all eight controllers have formed.

**Start cold.** Right-click a fluid inlet with a water bucket. Add one bucket above the caster controller. Fill the boiler with 16 buckets of water, then add 16 coal. Check that the turbine gains speed and the LV blower feeds air to the converter. Put 52 coal in the four-chamber coke oven and 8 raw iron plus 2 limestone in the blast furnace. Coke transfers automatically. Use raw iron for this run. Concentrate yields a different amount. The boiler, coke oven and furnace burn fuel to hold temperature even when short of ingredients. Switch them off during long breaks.

**Check the result.** Take nine steel ingots from the item output above the shear. Leave the remaining 1,008 mB of pig iron in the converter inlet for the next heat. Before repeating, make room for condensate, tar, both gases and both slags. Refill fuel, coolant and feedstock.

### Step 1: Hand Crusher

Craft a **Hand Crusher** from vanilla materials (stick top-center, flint center, cobblestone sides and bottom). Bring food—cranking costs hunger—and keep at least one air block open above it.

1. Right-click with 1 raw iron, then empty-hand right-click **8 times** and pick up the crushed iron before loading the next piece.
2. Direct smelting yields 1 ingot per raw iron; hand crushing averages **1.5 ingots** (1 guaranteed crushed ore + 50% bonus).
3. Raw copper, sphalerite, bauxite, cassiterite, magnetite, hematite and chalcopyrite all crush here; cobblestone also crushes to gravel and sand. Set aside 3 crushed copper and 1 crushed tin for bronze.

### Step 2: Brick Furnace

Smelt 4 iron ingots in a vanilla furnace to craft a **wrench**. Craft the **Brick Furnace Controller** (furnace + 7 brick blocks) and build a **3×3×3** shell with 24 more brick blocks (solid base, controller centered on front, hollow center on upper two layers). Right-click the controller with the wrench to form.

1. Fit 1–2 item ports on the front or use internal storage directly.
2. Start the empty furnace with **4 coal or charcoal** in the input. At **1100 °C**, add crushed iron ore. Each takes about 10 seconds to smelt. If left empty, the furnace holds 1150 °C and keeps burning fuel. Switch it off between runs.
3. Next load **3 crushed copper + 1 crushed tin** together to smelt **4 bronze ingots** (if a single-metal recipe triggers first, stop and lock the bronze recipe).
4. Stockpile iron and bronze ingots for casings, ports, the coke oven and the blast furnace.

**Optional PLC control**

The built-in thermostat is enough to reach the next stage.

To control the heater yourself, open “Furnace Preheat” in the cyan MI-C guide. Name the furnace `kiln`, connect a data cable to your PLC, put a lever beside the PLC and run [kiln.c](../mi-plc/examples/kiln.c).

### Step 3: Coke Oven

Craft coke oven bricks from bricks and sand and build a modular **Coke Oven** (head 3×1×5; 1–2 sections are plenty to start) with at least 1 item input, 1 item output and 2 fluid outputs (coal tar and coke oven gas).

1. Coal alone heats the oven. Four coal add heat but cannot make a batch. Start the four-chamber plan with 52 so each chamber still has 8 coal for coking above **1000 °C**.
2. Each section turns **8 coal → 6 coke + 250 mB coal tar + 600 mB coke oven gas** every 60 s (bituminous coal yields 7 coke). Logs dry-distill into charcoal and pine oil (an early flotation reagent substitute).
3. If batch two stalls, make sure tar and gas outlets have space. Blast furnaces burn coke only, so keep the coke oven running early.

### Step 4: Blast Furnace and Hot Blast Stove

Build a **5×5×11 Blast Furnace** from refractory bricks (ports fit on bottom, tuyere and top layers).

1. **First heat.** Load 8 raw iron, 4 coke and 2 limestone, plus additional coke for heating. At **1200 °C** the batch yields 2,304 mB of pig iron, 2 slag and 2,000 mB of blast furnace gas. Touch the iron outlet to the converter inlet. Use the dedicated byproduct port for gas.
2. **After switching to iron concentrate**, connect a hot blast stove. Eight concentrate yield 1,152 mB of pig iron. Supplying 1,600 mB of air at 800 °C or hotter cuts recipe time from 10 to 6.7 seconds and coke from 4 to 3. The hot blast recipe requires concentrate.
3. Watch refractory lining life (100 running hours, faster wear above 1800 °C) and keep 32 refractory bricks on hand.

### Step 5: First Power

Build a **3×3×5 Small Coal Boiler** burning coal, charcoal or spare blast furnace gas (~30 s warm-up) to produce 120 mB/s of **10 bar low-pressure steam** (copper pipe handles this).

1. Pipe steam into a **3×2×3 Small Steam Engine** for 120 rpm, up to 20 kW shaft power (80% exhaust condenses back to 60 °C water for boiler return).
2. Connect its shaft port to a **3×3×4 Jaw Crusher** to automate crushing. Flowing water can also power a single-block **Water Wheel** (up to 2 kW) or **Large Water Wheel** (up to 6 kW) with zero fuel.
3. Add a **Grinding & Flotation Plant** (head 5×3×4 + 1–8 sections) with pine oil to raise iron recovery to ~**2.5 ingots per raw iron**. A **Steam Hammer** (3×3×4) forges ingots into plates directly from low-pressure steam.

### Step 6: Electricity

Build a modular **Steam Turbine Generator** (head 3×1×3 + 1–8 rotor stages; start with iron rotors and upgrade to forged steel rotors for full steam flow) to generate **MV AC** power.

1. Run MV copper cable to a **Substation** (3×3×4, MV → LV, 500 kW, 98% efficiency), fit an LV **breaker** on the output and pull LV copper cable.
2. Circuit caps are **32 kW** for LV and **1 MW** for MV; split heavy loads across dedicated feeders.
3. **Power check**: place an **Air Blower** (LV 8 kW, 200 mB/s compressed air) against a dedicated fluid inlet and wire LV. Rising compressed air confirms the full power chain. When demand grows, step up to a **Large Coal Boiler** (5×5×9, producing 40 bar high-pressure steam—switch to **steel pipe**).

### Step 7: First Steel

1. Build a **5×5×6 Converter** (autothermal, no fuel). Feed 1,296 mB of molten pig iron (≥ 1200 °C) and 4,000 mB compressed air into separate inlets (plus 0–2 scrap steel for bonus yield) to blow 1,296 mB molten steel and 1 steel slag in 20 s.
2. Build a minimal casting line: place a **Continuous Caster** (3×3×4) with its output link port flush against a **Flying Shear** (3×3×4) input link port.
3. Supply LV power (8 kW) and dedicated cooling water (144 mB steel + 50 mB water per ingot) and collect 9 steel ingots.
4. Insert **1–6 Rolling Stands** (fitted with rolls) between caster and shear/coiler for shapes: 1/2 flat stands → 1/2 plates; 3 groove stands → 2 rods; 4 groove stands + coiler → 4 wires; 2 piercing stands → 1 pipe. For small batches, use a **Forge Press** (3×3×3) for plates and **Drawing Bench** (5×3×2) for rods/wire.

### Step 8: Parts and Assembly

1. Build a **5×5×4 Machining Center** with lathe, milling machine, drill press and grinder modules (lathe/mill crafting requires heat-treated tools) to make gears, machined shafts, steel balls, bearings, bolts and turbine blades; add **cutting fluid** (100 mB heavy oil + 900 mB water in an agitated reactor) to double tool life.
2. Verify with 1 steel rod → 8 bolts using lathe + drill press.
3. Fastening-only assemblies (motor/pump assemblies) work on the unpowered **Assembly Bench** (20 s per op); welding/testing electronics (control boards, advanced control boards and researched lines) require chained **3×3×3 Assembly Stations** (robot arm, welding unit, test bench; 4 s per step at full line).

With your first steelworks running, advance through Chapter 3 into nonferrous metallurgy, petrochemicals, HV grids, silicon fabs, reverse engineering and PLC automation.

## 3 Tech Path

| Era | Key Facilities | Milestones & Capabilities |
|---|---|---|
| **T0 Early** | Hand Crusher, Brick Furnace, Coke Oven | Iron/copper/tin/bronze ingots, coke, coal tar, pine oil |
| **T1 Iron & Steam** | Blast Furnace, Hot Blast Stove, Small Boiler, Small Steam Engine, Steam Hammer, Water Wheels, Steam Turbine, Substation, Jaw Crusher, Flotation Plant | Concentrates, pig iron, LV/MV power, early lead-acid storage |
| **T2 Steel & Chem** | Converter, EAF, Rolling Line, Forge Press, Drawing Bench, Heat Treatment, Copper-Zinc Plant, Acid Plant, Electrolysis, Alumina Refinery, Aluminum Potline, Machining Center, Assembly Line, Oil Pump, Petrochemical Plant, Chemical Reactor | Steel/aluminum/high-purity Cu & Zn/alloys, chlor-alkali, plastics, mechanical parts & control boards |
| **T3 HV & Alloys** | Direct Reduction Furnace, HV Substation, Stainless Pipe, Rectifier/Inverter Stations | Sponge iron, Cr/Ni stainless & alloy steel, synthetic rubber, HV grids & AC/DC conversion |
| **T4 Electronics & PLC** | Crystal Puller, Wafer Fab, Cleanroom, Battery Bank, Programmable Controller (PLC), Dot-Matrix Display | Electronic silicon, wafers, ICs, advanced control boards, dual-ISA MIRM PLC automation |
| **T5 Advanced** | Cubic Press, Gas Turbine, Heat Recovery Boiler, Precision Casting, Flow Battery, EHV/UHV Substations, Reverse Engineering Lab, Stationary Mining Rig | Industrial diamond, tungsten carbide, PGMs, white LEDs, combined-cycle power, superalloy blades, superconducting cable, 18 R&D routes & unattended mining |
| **T6 Plant Control** | Factory Controller, Telemetry Board, PLC Server Room, Fiber/Wireless Trunks, SPI Expansion, Custom BIOS & Paged High-Speed RAM | Order book, 64-station centralized ops, 16 MHz / 256 MiB / GBR888 bare-metal platform |

Industrial chains reward integration: 1 raw iron via crushing → flotation → blast furnace yields ~**2.5 ingots**; copper and zinc via smelting → electrolysis yield **1.25 high-purity ingots**; recycling aluminum scrap in an EAF uses only **5.5%** of primary smelting energy.

### Non-ferrous Metallurgy

- **Copper-Zinc Plant** (modular, 5×3×4 coal smelter head + 1–8 electrolysis sections): smelts copper concentrate + quartz sand + coal into copper anodes, slag and SO₂; roasts zinc concentrate to calcine; roasts sulfur/nether sulfur to SO₂; reduces galena to lead. Anodes and calcine buffer internally (64 each). Fitting a **catalyst bed** in the head converts SO₂ + compressed air into sulfuric acid in an internal tank (overflowing above 1000 mB). Electrolysis sections refine high-purity copper and zinc in parallel.
- **Sulfuric Acid Plant** (3×3×5, catalyst bed) & **Electrolysis Plant** (modular 5×2×3, 1–8 cells): handle external SO₂, anodes, electronic-grade copper refining, **chlor-alkali** (brine → caustic soda + chlorine + hydrogen) and gallium recovery.
- **Alumina Refinery** (modular 5×2×3, 1–4 digesters): bauxite concentrate + caustic soda + **≥ 10 bar steam** → alumina + red mud; also makes cryolite and hydrothermal Overworld quartz.
- **Aluminum Reduction Potline** (modular 5×2×3, 2–16 pots, DC power): electric heating at ~**960 °C** reduces alumina + carbon anodes in molten cryolite to molten aluminum. 8 pots draw 480 kW and match one 4-section alumina refinery; dropping below 920 °C halts output.
- **Ratio-based Alloying (Electric Arc Furnace 5×5×5)**: brass and bronze have no fixed recipes. When no other recipe matches, the EAF draws 9 items proportional to the copper, zinc, tin and off-spec alloy stock in its inputs: brass requires 60–70% Cu / 30–40% Zn (e.g. 6 Cu + 3 Zn), bronze 85–92% Cu / 8–15% Sn (e.g. 8 Cu + 1 Sn), yielding 1,296 mB molten alloy (300 kW, 20 s). Ratios outside every range produce 9 **off-spec alloy ingots** tagged with their composition that must be remelted with missing metal.

### Machining and Assembly

- **Machining Center** (5×5×4, 4 tool stations): cuts gears, shafts, steel balls, bearings, bolts and turbine blades. Workpieces route automatically between stations; duplicate tools parallelize bottlenecks (and a researched **5-axis spindle** counts as two mills). Each active tool uses 6 kW, yields 20% steel scrap, and wears tools every 500 parts (×1.5 quenched/tempered, ×3 carbide, ×2 with 50 mB **cutting fluid** per part).
- **Assembly Bench**: unpowered 9-input bench (20 s/op) for fastening-only recipes without non-consumed inputs. Supports hoppers, arms and belts.
- **Assembly Line**: chain **3×3×3 Assembly Stations** via link ports with **Assembly Robot** (fastening), **Welding Unit** (welding) or **Test Bench** (testing) modules (4 kW, 4 s/step). Outputs exit at any station with an item output port once all ops complete.

### Petrochemicals

- **Oil Survey & Pumping**: right-click a **Prospector** to find the nearest Overworld oil reservoir (500k–5M mB) within 3×3 chunks. A **3×3×5 Oil Pump** (8 kW LV or shaft) yields 50 mB/s crude oil plus **40% associated natural gas** via a second fluid output (vents safely if unused), dropping to 10% flow after 90% depletion without ever running dry.
- **Separate the outlets.** Craft an item or fluid output with a comparator to make its byproduct port. Pipe crude from the ordinary outlet and run a second line from the fluid byproduct port to the reduction furnace. An existing plant with no dedicated port continues to share the ordinary outlets.
- **Field coking.** Fit a chemical reactor with a heating jacket and an agitator. Feed 1,000 mB of crude and 100 mB of water through separate inlets. After 15 s at 24 kW the main outlet delivers 300 mB of fuel oil for the turbine and the item byproduct port delivers one coke dust. A second reactor with the same modules turns four dust and 100 mB of water into one carbon electrode in 20 s at 12 kW. This compact line suits a remote mine. Use the tower for a wider range of fractions.
- **Basic Petrochemical Plant** (modular, 3×3×3 head + distillation trays):
  - At ≥ 350 °C, 1,000 mB crude oil splits every 10 s into 300 naphtha, 250 diesel, 200 fuel oil, 150 heavy oil and 100 refinery gas. At zero reflux, fewer than five trays yield only light mix and heavy oil. Two pumps supply one five-tray tower.
  - **Short towers**　Open the controller and press D. Use the buttons to set 50% reflux on a four-tray tower or 100% on three trays. Both reach five effective stages. Per 1,000 mB of crude, four trays take 15 s and an extra 125 kJ. Three trays take 20 s and an extra 250 kJ. Keep the furnace at or above 350 °C to maintain progress. Changes take effect on the next charge. Electronic-grade rectification still requires five physical trays.
  - **Backpressure**　Naphtha and fuel gas fill internal tanks first. Excess fuel gas uses the dedicated byproduct outlet when fitted. If it backs up, the whole batch waits. From a PLC set `REFLUX` (0–100) and read `ACTIVE_REFLUX`, `EFFECTIVE_TRAYS` and `REBOILER_POWER` (W).
  - Internal naphtha feeds the steam cracker (12 bar ethylene, propylene, fuel gas). Cracking yield depends on coil temperature: none below 780 °C, baseline at 850 °C, **peak ethylene at 875 °C (~×1.06)**, more propylene cooler, overcracking to fuel gas above 900 °C. Default control holds 865 °C and can be overridden via PLC.
  - Supplying polymerization catalyst polymerizes ethylene/propylene internally into pellets (90% catalyst recovery). With ≥ 5 trays at ≥ 60 °C, the tower also rectifies industrial trichlorosilane to electronic grade (1,000 → 900 mB).
- **Chemical Reactor** (3×3×4, 2 module slots, 20 bar relief valve): handles standalone polymerization, naphtha → butadiene → synthetic rubber, TiCl₄ / V₂O₅, catalysts, flotation reagent, copper-clad boards, cutting fluid, Haber ammonia, tungsten chemistry, EAF dust zinc recovery, plastic pyrolysis, seawater concentration and vanadium electrolyte.

**From air separation to continuous processing**

1. Drain the supply line. Change the compressor from its 150 bar default to 8 bar before connecting the blower. Run brine through the cold side of a heat pump and cooling water through the hot side. Insulate the route to the cold box and deliver brine at −5 °C or colder. Reserve separate tanks for nitrogen, oxygen and argon. Return the 20 °C brine from the byproduct port to the pump.
2. Supply MV and try 1,000 mB of air with 250 mB of brine. After 80 ticks expect 780 mB high-purity nitrogen, 210 mB oxygen and 10 mB argon. With all four stages occupied, budget 96 kW for one charge every 20 ticks. If discharge stops, check the small argon tank and the return line first.
3. Compress nitrogen and electrolytic hydrogen separately to 14 bar. Equip the continuous reactor with a heating jacket and leave an iron ingot in the input. Each 250 mB of high-purity nitrogen and 750 mB of hydrogen yield 500 mB of ammonia. Mix ammonia, oxygen, water and gypsum in an agitated line for fertilizer you can use directly on crops. Use the argon in a heated line for electronic-grade polysilicon deposition.
4. To switch products, press D, select Ports and hold the feed. When the in-process count reaches zero, reconnect the pipes and resume feeding. A PLC can write `HOLD_FEED` and read `IN_FLIGHT` and `FLOW_STAGES`. A power cut pauses the line with the contents still inside.
5. Fit an agitator and cooling coil for polyethylene or rubber. Each charge returns one spent catalyst. Regenerate four spent charges with 200 mB hydrogen in an ordinary stirred chemical reactor. You get three fresh charges back, so add one for every four used.

**Commissioning a dust recovery line**

- Fit an agitator to a chemical reactor. Feed eight portions of arc furnace dust and half a bucket each of sulfuric acid and water for a bucket of zinc slurry. If a heating jacket is installed too, press D to pin the slurry recipe. The heated route still produces zinc dust directly.
- Press the slurry into 900 mB leachate and two slag. Add 100 mB flotation reagent at the extraction column. Send 600 mB purified solution to crystallization, return 200 mB acid to leaching and collect sludge for a separate press. Supply 500 mB brine at or below 0 °C to the crystallizer. Chill the return for reuse. Feed five zinc sulfate crystals and 500 mB water to electrolysis for five high-purity zinc ingots.
- On a separate extraction line, 500 mB heavy oil and 50 mB naphtha give 300 mB lubricating oil and 100 mB fuel oil. The machining center accepts two optional feeds per workpiece. Oil alone (10 mB) saves a quarter of normal wear, cutting fluid alone (50 mB) saves half and both save three quarters. The machine meters both at admission. Adding oil during an output jam only benefits later work.

### T3

- **Direct Reduction Furnace** (3×3×6 refractory): reduces 4 iron concentrate → 3 sponge iron using 500 mB natural gas (30 kW LV + 250 mB flue gas) or 1,000 mB hydrogen (40 kW), feeding the EAF without coke; also reduces tungsten oxide to tungsten powder.
- **Chromium, Nickel & Specialty Steels**: deep **chromite** reduces with coke to ferrochrome; mid-deep **pentlandite** floats and electro-wins to high-purity nickel. EAF smelts **stainless steel** (6 steel + 2 ferrochrome + 1 Ni) and **alloy steel** (8 steel + 1 ferrochrome) for casting, rolling and machining.
- **Stainless Pipe** (800 °C, 100 bar, 1,500 mB/s, corrosion-resistant), **Synthetic Rubber**, and **HV Power** (0.2 mΩ/block ACSR cable, HV ports/breakers and **3×3×5 HV Substation**, 20 MW, 98.5%).

### Materials & Metallurgy Additions

- **Six extra deposits**: cassiterite, magnetite, hematite, chalcopyrite, bituminous coal (cokes 8 → 7) and natural cryolite.
- **Heat Treatment Furnace** (3×3×3, electric 880 °C, 820–950 °C range): **water quench + temper** (20 s, hardness +2, life ×1.5), **brine quench** (10 s, hardness +3, life ×1.25), **sand anneal** (30 s, hardness −1, life ×0.8, resets prior treatment).
- **Forge Press** (3×3×3) & **Drawing Bench** (5×3×2): direct ingot → plate forging and **forged steel turbine rotors** (vanilla-crafted iron rotors work in steam turbines only with reduced flow, halved at all-iron; gas turbines require forged steel); ingot → rod → 2 wire drawing (dies wear every 800 items).
- **Scrap & Byproduct Loops**: shred iron scrap/casings in the jaw crusher → magnetic & eddy-current separation in flotation → EAF remelt; recover zinc from EAF dust; pyrolyze plastics; turn slag into **slag cement** (dye-free concrete powder), steel slag into bone meal, tailings into sand, red mud into bricks, quartz sand into glass, polypropylene into string, galena into lead (sheathed LV cable & T1 **lead-acid battery modules**), gallium slag into gallium, hot-dip galvanized steel plates, and **bronze bushings** (gearbox/motor alternative that preserves shaft condition with MI-P).
- **Vanilla Materials in Core**: basalt → rock wool; Nether quartz → single-use quartz crucibles; diamond → diamond dust → diamond wire saws; gold → gold bonding wire; End sperrylite → Pt/Rh/Ir → Pt-Rh thermocouples; coke → graphite + Fe-Ni catalyst → **Cubic Press** (3×3×3, 1550 °C, 200 kW) industrial diamond; Haber ammonia; ancient debris (wolframite) → netherite scrap + tungsten → tungsten carbide tools/dies; netherite → arc contacts; blaze powder → thermoelectric legs (high-range sensors & **thermoelectric generators**, 6% waste heat to LV DC); GaN-on-Si → white LEDs & industrial LED lamps (LV 100 W, light 15).
- **Seawater & Pit Drainage**: ocean/beach **Seawater Pump** (fouls over ~3 in-game days to half flow; brush clean or fit a prismarine intake screen) and **3×3×3 Seawater Intake** (9 submerged screens, up to 4,500 mB/s at 3 J/mB, stops at moderate water pollution). Ordinary **Water Pumps** preserve water sources by default; pit drainage requires switching to drain mode, choosing an intake face, granting local **drain authorization** and abutting a formed tank fluid input with 1,000 mB free (4,000 J / 20 ticks per isolated source block).

### T4 Electronics & Storage

- **Electronic Silicon**: quartz sand + coke → metallurgical silicon → trichlorosilane → petrochemical tower rectification (≥ 5 trays, ≥ 60 °C) to **electronic grade** → Siemens polysilicon.
- **Crystal Puller** (3×3×4, LV 30 kW): 4 electronic polysilicon + 1 quartz crucible → 1 silicon boule (60 s).
- **Wafer Fab** (modular 5×2×3, 1 HEPA slot/section): cleanliness ≥ 2 slices boules + diamond wire saws into 8 wafers; cleanliness ≥ 4 produces 4 ICs from wafers, electronic copper, gold wire, photoresist and sulfuric acid.
- **Battery Storage Station** (modular 5×2×3, 1–16 sections, DC): 100 MJ / 250 kW per standard module (doubled with researched high-density modules), 95% charge/discharge efficiency.

### T5 Manufacturing

- **Gas Turbine** (modular 3×1×3) & **Heat Recovery Boiler** (3×3×4): burns gas/liquid fuels at 35% thermal efficiency (800 kW fuel/stage) and exhausts 550 °C gas into the HRSB for fuel-free 40 bar steam—~**50% combined-cycle efficiency** with a steam turbine. Blades last 400 h (4 superalloy blades/stage).
- **Superalloy & Precision Casting Furnace** (3×3×4): EAF smelts 6 Ni + 2 ferrochrome + 1 Al; casting furnace (≥ 1350 °C) pours into ceramic shells for superalloy turbine blades.
- **Superconductors & Flow Battery**: TiCl₄ + Al → titanium sponge → Ti-Sn wire → zero-resistance EHV **superconducting cable**. **Flow Battery Station** (modular 5×2×3) scales energy by vanadium electrolyte volume (50 kJ/mB, up to 800 MJ / 1 MW per section, 90% efficiency).
- **EHV & UHV Grids**: **EHV Substation** (5×3×5, 200 MW, 99%) and **UHV Substation** (7×3×6, 1 GW, arc contacts + UHV breaker).

### Reverse Engineering Lab

Build a **5×3×3 Reverse Engineering Lab** fitted with a precision sectioning stage, microscopy station and composition spectrometer, MV+ power and cleanliness ≥ **2** (roof filters or cleanroom).

1. **Strip a sample**: place 1 nether star + 1 intact sample in the controller's **Internal** input, open the Workbench, press **T** for the roadmap and confirm teardown (once per project, 100 kJ; external ports are never consumed).
2. **Free virtual simulation**: click any red failed metric to jump to the first limit violation, step with Left/Right, inspect all three instruments, click **Clone** for a yellow reference trace and tweak one parameter at a time. Simulation, undo and sharing layout codes are **100% free**.
3. **Paid physical validation**: load trial materials in Internal input with an empty Internal output slot and click **Physical Trial**. Standard takes 1 set, material-saving or high-throughput takes 3 sets (memory bus tiers 2 & 3 take 2 and 3 sets), plus 100 kJ/set. **Pass and fail both consume the full batch.** Passing awards 1 reusable **technical dossier**.
4. **Mass production & copying**: keep the dossier in the machine's item input or assembly line head (it is **never consumed**). Copy a dossier with 8 paper + 1 ink sac + 1 advanced control board.

All **18 R&D Lab Projects** (step-by-step tuning in the **Senior Engineer’s Guide** and [PLC lab automation](plc.md#用-plc-记录实验)):

| # & Project | Teardown Sample | Unlocks & Specializations |
|---|---|---|
| 1 Battery Cell | Battery Module | High-density battery module (counts as 2 in a bank); saving / throughput |
| 2 IGBT Valve | Power Valve | IGBT valve (halves converter station losses); saving / throughput |
| 3 5-Axis Spindle | Milling Machine | 5-axis spindle (counts as 2 mills); saving / throughput |
| 4 Processor II / III | Integrated Circuit | RISC/CISC Tier II & III CPUs (shared across ISAs; Tier III needs no 2nd star); saving |
| 5 Network (Wired / Wireless) | SPI Network Card | Wired unlocks 8 KiB/t fast NIC/port/switch/fiber; wireless unlocks 4 KiB/t radio bridge |
| 6 Blade Casting | Superalloy Blade | Doubled casting batch; saving (1 shell / 4 blades) & throughput (560 t) |
| 7 Rubber Polymer | Synthetic Rubber | 12 rubber / 1,000 mB butadiene (80% catalyst return); saving (900 mB) & throughput (560 t) |
| 8 Wire Stability | Ti-Sn Wire | 8 wires/batch in EAF; saving (3 Cu → 16 wires) & throughput (840 t) |
| 9 Dust Recovery | EAF Dust | 8 dust → 4 zinc dust + 2 slag; saving (350 mB acid) & throughput (280 t) |
| 10 Memory Bus | RAM III (256 KiB) | Unlocks **4 MHz 1 MiB**, **8 MHz 8 MiB** & **16 MHz 64 MiB** high-speed SRAM (upgraded in cleanliness-4 Wafer Fab; up to **256 MiB** total) |
| 11 Thermal barriers | Refractory bricks | Fire barrier bricks in the arc furnace. Retrofit the large boiler a brick at a time to cut shell losses by up to 35%. |
| 12 Rotor balancing | Forged steel turbine rotor | Cast balanced rotors in precision casting. Steam and gas turbine efficiency increases in proportion to the share replaced, up to 8% relative. |
| 13 Once-through boiler | Large coal boiler controller | Forge supercritical coils for the boiler and insulated pipe. Use barrier bricks in the boiler and balanced rotors throughout the turbine. |
| 14 Cascade cooling | Industrial heat pump | Upgrade the pump in precision casting. Each pass handles up to 500 mB per side. Use it to chill brine for air separation. |
| 15 Gas purification | HEPA filter | Split 2,000 mB of air into electronic-grade nitrogen (1,560 mB), oxygen (420 mB) and argon (20 mB) for the next three processes. |
| 16 Tool edge geometry | Carbide tool | Bond industrial diamonds to tools in the arc furnace with electronic-grade oxygen. Tool life doubles compared with carbide. |
| 17 Wafer overlay | Integrated circuit | At cleanliness 4, use electronic-grade nitrogen, wafers, copper, bonding wire and photoresist to print six ICs per batch. |
| 18 Coated conductors | Superconducting wire | Use electronic-grade argon, superconducting wire, copper wire and alumina in the arc furnace to make four zero-resistance UHV cable sections. |

**Pilot runs and scale-up**. Press **T** for the research tree. Use **PgUp / PgDn** to select Thermal or Precision. Rows 11–18 are table numbers. The original number keys still work, including **0** for memory.

A standard dossier lets you produce immediately. To pursue material savings or higher throughput, craft two blanks from one steel plate, one glass pane and one sheet of paper. Take **one blank, a standard production charge and the standard dossier** to the plant in the table. Select automatic mode or press **D** to pin the coupon recipe. The run uses the charge and keeps the dossier. You receive one matching coupon. The air separator also returns warm brine.

For example, a rotor pilot takes one regular rotor, one ceramic shell and 432 mB of molten superalloy at 1,350 °C or hotter. Bring the coupon back to your lab, select a specialization and supply three trial kits and 300 kJ. Replay for free before confirming. A failed physical trial still destroys the coupon and all three kits. For normal production, remove any remaining blanks and insert the desired dossier.

**Joint Dossier Routes**: placing two specialized dossiers together in one station unlocks cross-line shortcuts—**Powder Galvanizing** (casting saving + recovery throughput: 8 steel plates + 1 zinc dust → 8 galvanized plates in a heated reactor) and **Superconducting Cable** (polymer saving + wire throughput: 2 robot stations + test bench → 8 cables).

### Material Properties & MI-P Integration

Hold **Shift** over any item, block or fluid bucket to view its built-in engineering properties (density, specific heat, hardness, strength, toughness, thermal/electrical conductivity and phase temperatures). With the optional **MI-P (ModernIndustry-Physics)** add-on installed, ore grade, tool wear, speed and thermal/pressure drift grade batches across 8 positions (`0–8`, legacy items count as 8), and cables, heat pipes, shafts, gearboxes, motors, heaters and turbines support **material-based assembly and in-place part swapping** (including bronze-bushing gearboxes and right-clicking cables with wires to re-core them, affecting real resistance, I²R heat, torque limits and lifetime). See [MI-P documentation](mi-p.md).

### Milestones (advancements)

Press L, pick an era and hover over a node for a practical next step. Pick up the item or stand within 24 blocks of the controller when the structure forms. Lines suggest an order. Skipping a milestone is fine. Equipment and research requirements still apply.

<!-- milestones:start -->
- **T0** (9 milestones)  Crush ore, warm the brick furnace and mark out a 16×16 steel plant.
- **T1** (13 milestones)  Follow steam from boiler to turbine. Check the blower on the LV side of the substation.
- **T2** (23 milestones)  Connect caster to shear for ingots. Add stands later, then branch into machining, nonferrous metals or oil.
- **T3** (19 milestones)  Check voltage conversion, water treatment and cooling before feeding a continuous reactor.
- **T4** (14 milestones)  Follow a wafer into a PLC, or automate material handling and maintenance.
- **T5** (14 milestones)  Recover turbine exhaust, try an unattended mine and validate a second process with a pilot coupon.
- **T6** (12 milestones)  Connect two PLCs. Compare upload times, read an SPI device and drive a wall with your own program.
<!-- milestones:end -->

## 4 Energy

- **Shaft Power & Torque**: electric motors (LV 10 kW, 120 rpm, 90%), steam turbines, small steam engines and water wheels drive shaft networks. Connected shafts form one rigid body; torque above source max **stalls** the shaft, while power shortage slows it via ω = P / T. **Gearboxes** (97% efficiency, 2,000 N·m max output) step speed ×2, ×4, ×1/2 or ×1/4; stepping up multiplies input torque.
- **Five Voltage Tiers & Line Loss**: LV (400 V / 32 kW), MV (10 kV / 1 MW), HV (110 kV / 20 MW), EHV (500 kV / 200 MW), UHV (1,000 kV / 1 GW). Real current drives I²R losses, scaled on AC networks by `1 + L / 1000`. Keep substations close to loads and transmit long distances at high voltage.
- **Protection & Auto-Reset**: **Breakers** trip on ~1 s average overload (wrench sets 25/50/75/100%, empty-hand or PLC `.close` recloses; substation breaker modules also accept `RECLOSE`). **Overvoltage Protectors** prevent low-voltage port burnout on higher-voltage lines. Overspeed trips reset once turbines coast below 300 rpm; generator protection lockouts clear after 30 s.
- **Storage & FE Interop**: LV/MV Supercapacitors (500 kJ / 5 MJ), Flywheel (20 MJ shaft), Battery Bank, Flow Battery, and the **Grid-Tie Converter** (1 FE = 2.5 J, 5% conversion loss, selectable LV/MV/HV, direction and AC/DC).

### AC and DC

Each electrically isolated cable network takes its current type (AC, DC or undetermined) from attached sources; cables carry either:

![AC and DC blocks](img/acdc_blocks.png)

- **Sources & Loads**: steam/gas turbines are AC grid-forming; batteries, flow batteries, DC generators and thermoelectric generators are DC; grid-following inverters require an existing AC grid-forming source. Motors, blowers, pumps, arms and general plants need AC; electrolysis, aluminum potlines, copper-zinc plants and battery charging need DC; resistive loads (heat tracing, LED lamps) accept either.
- **Faults & DC Breakers**: wrong current type causes near-short trips/burnout on coils/batteries or zero output on electrochemical plants. Joining live AC and DC nets trips a **DC breaker** at the junction or burns out the meeting cable. Ordinary breakers cannot interrupt DC—always use **DC Breakers** (LV–EHV, work on both AC and DC).
- **Conversion Stations**: single-block Rectifier (96%), Inverter (96%), DC Generator (16 kW, 90%); Rectifier Station (3×3×4, 97%), Inverter Station (3×3×4, 96%), **Grid-Forming Inverter** (3×3×4, 96%, islanded AC grids), DC-DC Converter (3×3×4, 96%); and **HVDC Converter Station** (5×3×5, EHV 200 MW, 98.5%, wrench/PLC flips rectify/invert; beats AC losses beyond ~2,000 blocks).

![Current type mismatch](img/acdc_mismatch.png)

**Commission one AC feeder**

1. Place an **AC Distribution Board** directly above a cable. It selects the phase for loads connected to that section. Circuits without boards retain their existing behavior. A board engages branch-current and impedance calculations across the AC bus. Generators share the load in proportion to available energy. Use the multimeter's second page for phase currents, neutral current and cable temperature.
2. Run a load on phase A. A 400 V, 32 kW LV circuit can deliver about 10.7 kW on one phase. Switch to ABC or split three similar loads across A, B and C. Check that the neutral current falls. Unbalanced and reactive loads occupy cable capacity. Line losses heat cables and high temperatures reduce their rating.
3. Watch reactive power while starting a motor directly. Let it stop and try soft start for a two-second ramp. Each capacitor step supplies 1/16 of the selected phase rating. Add one step at a time until Q approaches zero. Negative Q indicates overcompensation.
4. Put a second board over the upstream breaker and increase its overcurrent delay. Leave the branch delay at zero. Both protection tests open real breakers. Water over the cabinet terminals also causes an earth fault. Drain the water, reset the relay indication, then close the breaker separately. The board reports a missing AC breaker when it cannot trip one.

Read `LIVE`, `P` (W), `Q` (var), `VA`, `PF`, `IA/IB/IC`, `NEUTRAL` (A), `UNBAL` (%) and `TRIP` (0 ready, 1 earth, 2 short, 3 overcurrent, 4 missing protection). Write `PHASE` (0 ABC, 1–3 single phase), `CAP` (0–8), `SOFT`, `DELAY` (0–3 steps of 10 ticks) and `RESET`. Reset does not reclose the breaker.

### Synchronization

Connected AC networks share one synchronized frequency and phase (`miGridFrequency` game rule: 50 or 60 Hz). Closing a breaker or cable between two live AC systems requires all **three sync conditions**: phase difference **±10°**, frequency difference **±0.2 Hz** and voltage difference **±5%**.

![Synchroscope, sync relay and generator protection](img/acdc_sync.png)

- **Protection & UFLS**: a **Synchroscope** beside a breaker displays live Δf, ΔV and phase angle (redstone high when in-window); a **Sync Relay** blocks out-of-sync closure; **Generator Protection** trips and locks out for 30 s on out-of-sync shocks or reverse power (motoring a fuel-starved turbine at 5× blade wear). Under-frequency load shedding drops 25% of loads below 97% rated frequency and 50% below 95%, restoring automatically.
- **Manual/PLC Sync & PMU**: PLCs adjust turbine `SETPOINT_RPM` (±5%) and `EXCITATION` (90–110%), or grid-forming inverter `FREQUENCY` (±1 Hz) and `PHASE_OFFSET`, reading synchroscope points before writing `CLOSE`. **Phasor Measurement Units (PMUs)** measure absolute phase against the world time reference so distant grids can be synchronized remotely.

![Synchroscope screen](img/acdc_synchroscope.png)

**Black start and load sharing**

1. Connect the DC output of a charged battery bank to a **grid-forming inverter station** at the same voltage tier. Give its AC outlet a separate bus with large loads disconnected. Close the DC feeder and check frequency with a PMU. A grid-following inverter needs an existing AC reference.
2. Start pumps, fuel supply and controls. Check the synchroscope before closing the turbine breaker. Bring loads online in stages. For the island test, verify fuel supply and adequate generation before isolating the starting inverter and other feeds.
3. Press D on the turbine panel to adjust droop by hand. For PLC control, label two equally rated turbines `gwest` and `geast`, wire their data ports and keep their speed setpoints equal. Step this ST program once. Compare `GRID_LOAD` (W) and check that both report the same `FREQUENCY` (Hz).

```st
gwest.DROOP := 2;
geast.DROOP := 4;
```

Droop measures the frequency decrease from no load to rated power as a percentage of nominal frequency. At 50 Hz, 2% gives a 1 Hz drop at full load. Below both limits, the west unit supplies about two thirds of the load and the east unit supplies one third. Other turbines pick up any shortfall and frequency recovers as load falls. Extra output ports share the same turbine rating.

`DROOP` defaults to 0. Positive settings are limited to 0.5%–10%. Enable it on every turbine directly supplying the same AC bus. Other types of generation, reverse power or a disabled governor select the original allocation. Use a breaker and synchronizing relay for live connections.

## 5 Fluids

MI fluids track **temperature, pressure and purity**. Networks solve every 5 ticks from pressure differential (`source pressure + head` vs receiver back-pressure; flow scales by √(ΔP / 1 bar) up to 4× rated).

| Pipe | Max Temp | Max Pressure | Rated Flow | Notes |
|---|---:|---:|---:|---|
| Copper Pipe | 250 °C | 16 bar | 500 mB/s | Early water and 10 bar LP steam |
| Steel Pipe | 600 °C | 64 bar | 1,000 mB/s | 40 bar HP steam and petrochemicals |
| Insulated / Heat-Traced Steel | 600 °C | 64 bar | 1,000 mB/s | 1/10 heat loss; heat-traced uses up to 100 W/block LV to prevent freezing/condensation |
| Refractory-Lined Pipe | 1,800 °C | 6 bar | 500 mB/s | Molten metals, low heat loss, corrosion-resistant |
| Stainless Steel Pipe | 800 °C | 100 bar | 1,500 mB/s | Resists sulfuric acid, chlorine, caustic soda, TiCl₄ |
| Insulated Supercritical Pipe | 700 °C | 280 bar | 3,000 mB/s | 245 bar steam at 600 °C from the once-through boiler, insulated and corrosion resistant |
| High-Pressure Pipe | 400 °C | 250 bar | 2,000 mB/s | Matches Gas Compressor output |

- Exceeding pipe temperature burns through, exceeding pressure bursts, freezing plugs liquid lines, and corrosive fluids advance corrosion 1 stage per 8 m³ (leaking past stage 3).
- **Fluid Tanks** (modular 3×1×4, 16 m³/section, 16 bar rated) stratify up to 4 fluids by density, accept insulation in glass cells and heating jackets in the tail roof. Fit a **Safety Relief Valve** on pressurized tanks. Without one, intake blocks above 16 bar and the tank ruptures above the burst pressure (64 bar by default). Isolate the inlet, repair the structure and form it again with a wrench. Reloading the world or chunk preserves damage.
- **Dismantling a tank**　Drain it first. Each free cell in the original footprint can hold a 1,000 mB liquid source. Collecting that source with a bucket preserves temperature, pressure and purity. Gas, partial buckets and liquid that cannot be placed are lost.
- **Gas Compressor** (MV 100 kW): compresses gas from back to front up to 2–250 bar (default 150 bar, `.pressure` writable); use High-Pressure Pipe on the outlet.

### Return turbine condensate to the boiler

1. Commission the turbine with a normal fluid outlet for the original warm-water return. To add external cooling, shut down, drain and replace one outlet with a **fluid byproduct port**. Form the turbine again. All spent steam now goes to the byproduct port, even if an ordinary outlet remains fitted.
2. Pipe exhaust steam through insulated steel pipe to the red rear inlet of a **surface condenser**. Route the amber front outlet to boiler feedwater. Cooling water enters the teal side and leaves the blue side hot. The circuits stay separate and the boiler return keeps the steam purity.
3. Connect blue to the rear of a **cooling tower**. Feed LV AC from below and leave air above the fan. Run the front outlet back to teal with a water pump on a makeup branch. Prime before opening the steam valve. Each 1,000 mB of exhaust circulates 6,000 mB of coolant. A 25 °C supply leaves at about 47 °C and the tower evaporates about 246 mB. The boiler gets the full 1,000 mB back.
4. If steam flow stops, check for backed-up exhaust, blocked returns, fan clearance, power and coolant level. Hot supply water also stops condensation. Read `IN`, `OUT`, `SERVICE_IN`, `SERVICE_OUT` (mB), `FLOW` (mB/s), `THERMAL_W` and `POWER` (W) from a PLC. The tower reports cumulative makeup demand as `EVAPORATED`.

### Split steam, preheat feed and chill brine

- **Distribution**　Feed a steam header from behind. Front and both sides draw on the same inventory. Fit another header on a high-pressure branch and enable reduction (`REDUCE=1`) to supply low-pressure steam. Pressure can only decrease, capped at 10 bar. Connect heat pipe above or below to recover up to 600 J per mB. Drain the outlet before changing grades.
- **Preheating**　A plate exchanger cools the red-to-amber stream and warms the teal-to-blue one. Both need supply and outlet space. No power is required. If the temperature difference is too small, use `BYPASS=1` to pass both fluids through unchanged.
- **Refrigeration**　Feed water or brine to the red inlet of an industrial heat pump. Supply separate cooling water at teal. Connect LV AC and set `TARGET` to −10 °C. Brine can go below zero, while water stays at or above 1 °C. A warmer target or cooler service water reduces power cost. Drain before dismantling.

## 6 Logistics

- **Three Conveyor Tiers**: Standard (2.5 blocks/s), Fast (5 blocks/s) and Express (10 blocks/s)—unpowered, mixable, 1 stack of up to 16 items per block, auto-picking drops and dropping off open ends.
- **Sorter**: right-click with an item to filter (matching items branch left, others continue straight; sneak-empty clears); networked `.divert` and `.filter` writable.
- **Robotic Arm**: LV powered (500 J/transfer, ~1 kW), grabs a stack behind and places ahead, filterable and redstone-pausable.
- **Logistics Funnel**: attaches to any inventory face (extracting up to 16 items every 8 ticks onto belts/inventories and accepting items from belts/arms into its host inventory).
- **Golden Rule**: **inserting into ordinary chests/barrels requires a Logistics Funnel**; belts and arms cannot push directly into chests, though multiblock item outputs still push directly into adjacent containers.

### Dose a batch into an overhead silo

1. Place an uphill conveyor facing the direction of travel. Put the next belt one block higher. Craft a single uphill belt into a downhill belt and place it one block below the high exit. Leave headroom above both slopes.
2. Line up a chest, weigh feeder and bucket elevator drive. Both drives take LV AC and feed from the rear. Stack two casings over the elevator and put a bulk silo in front of the top one. Stop the feeder and put 11 coal in the chest.
3. Under Calibration, enter 250 g per item and a target of 1300 g. Save both fields and start. Expect five coal at the silo. At 1250 g the next item would overshoot. Set the next target to 1500 g and tare to deliver the remaining six. A target of zero means continuous feed. Auto calibration uses density and material form volume, assuming one litre for untyped portions and 1000 g if material data is missing.
4. The 27-slot silo accepts one product and grade at a time. Feed from above or the sides, discharge through the front or bottom. Use a comparator or read `COUNT`, `CAPACITY` and `FILL` (0 to 1). On the feeder write `UNIT_G` and `TARGET`, read `WEIGHT` and pulse `TARE=1` once per new batch.

**Choosing a route.** Elevators lift through 1–32 casings. For short horizontal runs add 1–12 straight flights to a screw drive. For bends, aim 1–48 directional ducts along the path from a powder injector. Supply compressed air by pipe or an adjacent powered air blower. Powder ducts accept only `mi:bulk_powders`. Other bulk equipment accepts `mi:bulk_materials`. Move finished goods on belts.

**Troubleshooting.** All four drives expose writable `RUN` and report `COUNT`, `LENGTH`, `MOVED`, `ENERGY` and `STATUS`. Codes are 0 off, 1 waiting for feed, 2 invalid route, 3 outlet blocked, 4 no power, 5 no air, 6 dose complete, 7 next item too heavy, 8 wrong material, 9 moving. The drive retains undelivered cargo. For code 2, check missing sections, arrows and chunk loading.

### Build an overhead line that returns empty crates

1. Place two freight terminals four blocks apart. Leave the first loading and switch the second to unload. Put a bridge crane two blocks above the loader, facing the receiver. Lay four straight runway beams ending directly above the receiver. Leave one block of clearance under the runway and a clear shaft at each end.
2. Connect all three machines to LV AC. Put a freight crate or vanilla shulker box in the top slot and goods in the 27 slots below. Set the target to 13 and feed 13 named iron ingots. The loader packs the crate, the hoist transfers it and the receiver unpacks it. The empty carrier travels back. Empty the receiving buffer before the next delivery. Dispatch partial batches manually if needed. Containers cannot be nested.
3. A bridge spans 1–16 blocks and serves docks 2–5 blocks below. Gantries span up to 48 and reach down 8 blocks. At both ends, install a column of gantry legs on either side, beginning level with the runway and extending at least two blocks to a solid foundation. After a power loss the brake engages when stored energy runs out. A broken or resized span holds the load. Restore the original runway, clearance and supply. Breaking the hoist drops its cargo.

**Moving molten metal.** Use ladle stations at both ends. Put one refractory ladle in the loader, connect a molten-metal pipe and set a target in mB, up to 12,960. Connect an outlet pipe at the receiver. Ladles cool with time, even in inventory. Below the solidus, connect a heat pipe and enable heat tracing to restore flow. Metals and purity grades stay separate. Inspection never resets the cooling clock.

**Controls.** Write `UNLOAD`, `TARGET`, `SEAL` at the stations. Read `READY`, `CARRIER`, `STOCK`. Ladle stations also accept `HEAT` and report `TEMP` (°C) and `FROZEN`. Write `RUN` at the hoist and read `SPAN`, `LOAD`, `RETURN`, `PROGRESS` and `MOVED`. The latter counts delivered carriers, including empty returns.

### Leave room for maintenance

1. Build a two-block-wide deck of Steel Grating beside the line. Face the yellow edges of Steel Steps toward arriving players. Move one block forward for every block of rise. Walk the route and check for two clear blocks overhead.
2. Stand on the deck facing outward to place Safety Railings. Leave a gap at the landing for a Safety Gate. Right-click with an empty hand to swing it, or pulse redstone to open and close it. Keep the swing side clear.
3. Raise Pipe Rack Posts beside the deck. Face the side of the span to place Steel Girders level with the post caps. Use Wall Brackets at the wall. Run actual pipes and cables above the supports and check continuity with a meter.

Fluid pipes sit on saddles above posts, girders and brackets. Swap the support for another pipe to get a downward connection.

**Wire a service branch.** Connect an LV storage bank to an LV Switch Cabinet. Feed an LV Stack Light through LV Cable Trays, which connect to regular LV cables. The lamp draws 100 W. With power and no signal the lower green lens lights up. Put a separately powered PLC beside the lamp. Try `SIGNAL 4` for the middle amber lens and `SIGNAL 15` for the top red one. The ranges are 0, 1–7 and 8–15.

Label the cabinet `panel` and connect its data cable to the PLC through a Data Junction Box. Pulse `panel.open := 1` to isolate the lamp. Even with redstone still high, it goes dark once its buffer runs out. When safe, pulse `panel.close := 1` and check `panel.closed` and `panel.tripped`. The box branches a data cable. Use a network switch to link PLCs to each other.

**Mark the branch.** Place a Route Plate on a floor or the side of a block. Name the plate on an anvil before placing it, or use a named name tag. Right-click with an empty hand to cycle right, down, left, up and text only. Sneak and right-click with an empty hand to read the full inscription without turning the arrow. Dye changes the arrow color. Paper clears the lettering. Short labels such as `Steam S1` are easier to read.

The arrow shows the intended direction and stays put if flow reverses. A Config Copier transfers text, ink and direction while retaining the destination mount. Check actual flow with a meter.

## 7 Control

**Storage events**　With a compatible storage add-on, name the rack `rack` and connect its controller to your data cable. Run `IF rack.mi_event = 1 AND rack.mi_event_value = 5 THEN SIGNAL 15` on a Basic Controller. After its first scan, deposit five items in a single transfer. The controller should output a redstone signal of 15.

Event code 2 means withdrawal, and 0 means no event. Each reader can consume one transfer per source per scan. Check actual stock after reconnecting or when `rack.mi_event_lost` is positive.

Data cables join sensors, actuators and controllers into one data domain addressed as `label.field` (name devices via name tag or GUI). Link distant sites with facing **Microwave Relays** (256-block line of sight; opaque blocks or unloaded chunks break the link). Right-click a cable with a **Network Monitor** to list all devices and primary readings, or sneak-right-click a controller to inspect all exposed points.

**14 Sensors**: Temperature (600 °C), High-Range Temp (1300 °C), Pt-Rh Temp (1800 °C), Optical Pyrometer (Overworld-only, facilities to 1300 °C in 10 °C steps), Vibration (0.5–10.5 mm/s wear velocity, floor 2), High-Sensitivity Vibration (0.01 precision, no floor), Pressure (bar), Level (mB), Inventory (total count, integrates AE2/RS2/storage mods), Power (W/J), Flow (mB/s), Speed (rpm), Item Counter and Structure Status (0–5).

**Basic Controller**: built-in RISC I with 16 KiB ROM/RAM (no chips needed, default 10-tick scan) running English/Chinese `IF / THEN / ELSE` rules (`START`, `STOP`, `VALVE`, `SIGNAL`, `REPLACE`). Missing sensor inputs safely skip the entire rule including `ELSE`.

### Programmable Logic (T4)

**Programmable Controllers (PLCs)** execute compiled **MIRM dual-ISA native firmware** on removable CPU, ROM and SRAM chips (fit a **Backplane** in BP to expand S2–S4 SRAM and N1–N4 EEPROM/FRAM retention, plus optional UPS backup).

- **Eight authoring paths**: mix **LD (Ladder)**, **FBD (Function Blocks)**, **SFC (Sequential Function Charts)** and **ST (Structured Text with `FUNCTION`, `FUNCTION_BLOCK`, early `RETURN`, default/named arguments, Unicode `STRING[1..255]`, `VAR RETAIN`, declared arrays, background `TASK`s and `#@use` shared data-pack libraries)**; write **MI-C** (`miplcstd.h`, 7 standard headers, local & server headers); or hand-write **MI-RISC ASM (`.mrasm`)** and **MI-CISC ASM (`.mcasm`)**.
- **Five CPUs & Dynamic Clocks**: `CPU I (risc_1)` 8-bit, `High-Speed Processor (cisc_2)` 16-bit, `RISC CPU II (risc_2)` 16-bit, `CISC CPU III (cisc_3)` 32-bit FPU and `RISC CPU III (risc_3)` 32-bit FPU. Firmware can program `MI_CPU_HZ` up to **1 / 4 / 16 MHz** across tiers I/II/III, paired with researched high-speed SRAM (up to 4×64 MiB = **256 MiB** paged RAM) and board DMA.
- **Dot-Matrix Displays & Custom BIOS**: attach a 640×360 panel for live monochrome boot status, 40×22 terminal or canvas (28,800 B shared SRAM; sneak-right-click turns off display and frees RAM). Fit a ROM in the **B** slot on any PLC or Factory Controller to run custom boot/input/display BIOS firmware—including **GBR888 true-color scanout** (691,200 B).
- **Debugging & Portability**: single-step while stopped, force variables/points (`name=value` / `-name`), **F8 jump to faulting source/header line**, F3+H `MIRM`/`MAP` SHA-256 verification, program cards, copy package / share codes and `.mirm` binary export/import.
- Full tutorials live in the five dedicated PLC in-game books: **PLC Fundamentals**, **PLC Advanced Control**, **PLC: Mastering MI-C**, **PLC: Mastering MI-CISC** and **PLC: Mastering MI-RISC**, plus the online [PLC guide](plc.md) and [CLI README](../mi-plc/README.md).

**Set up plant utilities**　Label a steam header, heat pump and weigh feeder `steam`, `cold` and `coal`. Wire them to the PLC with data cable. Stop the PLC, flash this ST program to ROM and step once. Check that the header reduces pressure, the chiller targets −10 °C and the scale shows a 1,300 g target with a 250 g unit mass. Connect power and materials before running.

```st
steam.REDUCE := 1;
cold.TARGET := -10;
coal.UNIT_G := 250;
coal.TARGET := 1300;
```

- Select `BYPASS` to pass both streams through a plate exchanger or heat pump unchanged. A dock uses `UNLOAD` to select direction and `TARGET` for an item count or ladle volume in mB.
- Set `PHASE` (0–3), `CAP` (0–8), `DELAY` (0–3) and `SOFT` on a distribution board. Pulse `RESET` to reset protection, `TARE` to clear the scale or `SEAL` to close a partial load. Clear the pulse on the next scan.

### Factory Network (T6)

- **Unified Control Surface**: conveyors, sorters, arms, funnels, pumps, gearboxes, breakers, HVDC converters and all facilities expose live control points (`.run`, `.speed`, `.divert`, `.filter`, `.ratio`, `.closed`/`.close`/`.open`/`.setting`, `.inverting`, `.quota`, `.batches`, `.recipe`). Plants with built-in control loops expose `.sp`, manual actuator override (`0–100%`, `-1` returns to auto) and `.auto`; `.relief` and `.overspeed` allow bounded safety-limit tuning.
- **Factory Controller, Orders & PLC Rooms**: 4× default CPU budget over a plain PLC, built-in order book and async `CALL("mi:...")` commands (orders, recipe tree, 2-phase inventory reserve/commit/release, dispatch, energy, maintenance, remote PLC status/flash/start/stop and SPI). Manage up to **64 paired PLCs in 8 groups** over copper (1 KiB/t), fast wireless bridges (4 KiB/t) or optical fiber (8 KiB/t) with authorized remote flashing, pinned-frame diffing and batch single-stepping. **X0 / X1** slots accept SPI analog (ADC/PWM), base/fast NIC and BIOS-driven HID keyboard/mouse cards.
- **Telemetry Board**: wall display plotting history curves with limit-alarm redstone output.

## 7.5 Mod Compatibility

Industrial Continuum automatically loads isolated compatibility adapters for Create, Mekanism, Immersive Engineering, AE2, Refined Storage 2, JEI, EMI, Jade, Ponder, Patchouli and KubeJS. Choose **Original**, **InCon Balanced** (default) or **Custom** presets at world creation ("More → Industrial Continuum Compatibility…") or toggle adapters in `config/mi-common.toml`. See the [compatibility matrix](compat.md) for the complete C0–C3 ecosystem table, data-driven `unification.json`, Almost Unified config, relocation blacklists and KubeJS `mi:process` schema.

### Create

- **Power Coupler**: front connects Create shafts, back connects MI shafts, bidirectional stress ↔ watts conversion (default 1 SU = 4 W).
- **Safe Schematics & Protection**: integrates Create 6.0.11 `SafeNbtWriterRegistry` (settings only, zero duplication); all 113 `#mi:multiblock_members` are tagged `#create:non_movable`.
- **Interop & Balance**: crushing wheels crush MI ores; mechanical press makes MI plates; MI Balance tunes crushing bonus to 50% and brass to 2 Cu + 1 Zn = 3.

### Mekanism

- **Public Chemical API & Fluid-State Filter**: MI fluid ports expose Mekanism chemical handlers (7 industrial fluids 1:1), strictly filtering out non-default temperature/pressure/purity stacks so thermal and electronic-grade stages cannot be bypassed.
- **Power & Balance**: FE via Grid-Tie Converter; MI Balance scales ore processing to 1.5/2/2.5/3×; multiblock members are blacklisted from Cardboard Boxes.

### Immersive Engineering

- **Interop & Fuels**: crusher, metal press and arc furnace process MI materials; diesel generators burn MI diesel/fuel oil; MI boilers/gas turbines burn biodiesel (36 kJ/mB); coal tar joins `c:creosote` and coke shares `c:coal_coke`.
- **Balance**: MI Balance caps ore crushing to 1.5× (raw ore 1:1) while preserving byproducts and finite veins.

### Applied Energistics 2

- **Read-only Network Inventory**: sensors, funnels and PLC `mi:inventory_count` read powered ME networks (Refined Storage 2 works identically); MI never extracts from ME (deep storage belongs to MI: Storage).
- **Materials & Protection**: jaw crusher grinds Certus Quartz into quartz sand; MI silicon joins `c:silicon`; multiblocks are blacklisted from Spatial IO.

## 7.6 Safety

**Client config** (`config/mi-client.toml`): switch temperature (`CELSIUS` / `KELVIN`) and pressure (`BAR` / `KPA`) across screens, tooltips, JEI, EMI and Jade; set `render.detail` (`FULL`, `REDUCED`, `MINIMAL`); toggle `render.waterTint`.

**Workplace Hazards** (creative immune; configurable via `hazards` and `hazardDamageMultiplier`):

| Hazard | Effect |
|---|---|
| Active furnaces, boilers, EAF, gas turbine, petrochem plant | Burn and fire (fire resistance protects) |
| Active substations, converter stations, battery banks | Electric shock, knockback, slowness |
| Energized HV / EHV / UHV bare lines | Severe electrocution, slowness & weakness (LV/MV insulated cables and unpowered lines are safe) |
| Superconducting cable | Cryogenic freeze damage |
| Active crushers, rolling stands, turbines & spinning shafts | Entanglement damage and knockback |
| Molten metals | Lava-like burn and fire |
| Sulfuric acid, vanadium electrolyte / caustic soda | Armor-piercing chemical burn, poison/weakness |
| Naphtha, photoresist / crude, heavy oil, tar | Nausea or viscous slowness |

**Environmental Engineering**: chunks track air, water and soil pollution (mild/moderate/severe at 1,000 / 4,000 / 12,000), decaying and spreading every 400 ticks by wind and connected water—slowing crops, reducing animal breeding, halting water pumps at moderate water pollution (with murky tinting) and weakening players in severe air pollution. Mitigate with **Flue Gas Scrubbers** (3×3×5), **Water Treatment Plants** (5×3×3), **Tailings Ponds** (5×5×2, capacity 4,096, settles 12/min), **Environment Monitors**, trees and **Soil Conditioner**.

![Active facilities at night](img/effects_night.png)

## 8 World Generation

- **Ore Deposits**: concentrated multi-chunk Overworld veins—sphalerite, bauxite (shallow), fluorite (deep rare), rock salt (arid biomes), limestone, chromite (deep), pentlandite (mid-deep), cassiterite, magnetite (mid-deep), hematite (shallow), chalcopyrite, bituminous coal (shallow) and cryolite (small rare veins). Built for prospecting and stationary mining rigs; vanilla iron/copper remain for early game.
- **Grades & Deepslate**: poor/medium/rich grades (0.7 / 1 / 1.5× drops); deepslate variants bump grade by one tier and require an iron pickaxe.
- **Mining Tiers**: stone pickaxe (sphalerite, bauxite, fluorite, rock salt, bituminous coal, cryolite, Nether sulfur); iron pickaxe (magnetite, hematite, cassiterite, chalcopyrite, all deepslate ores); diamond pickaxe (chromite, pentlandite, End sperrylite).
- **Nether & End**: **Nether native sulfur** burns fuel-free in the copper-zinc smelter for 1,000 mB SO₂ (double sulfur concentrate yield); sparse **End sperrylite** refines to Pt, Rh and Ir.
- **Existing Worlds**: new veins generate in new chunks only; oil reservoirs follow the world seed and are located with a Prospector.

## 9 Known Limitations

- Use dedicated handling equipment for loose bulk and powders. Finished goods use conveyors, sorters, robotic arms and logistics funnels (external pipe mods such as Pipez, LaserIO, Integrated Tunnels, XNet, Modular Routers and SFM interoperate cleanly).
- AC frequency follows grid-forming source speed or parallel governor curves. Sub-cycle waveforms are outside the simulation.
- Factory Controllers do not include a black-box auto-scheduler: splitting orders, reserving stock and handling faults belong to player programs (enable the built-in `mi_examples` data pack for complete reference programs).
- Use `mi-plc-cli.jar cluster` to test control signals, SPI devices and simulated network links. Try [kiln.micluster](../mi-plc/examples/kiln.micluster) for temperature hysteresis or [network.micluster](../mi-plc/examples/network.micluster) for delayed and lost packets. Test actual logistics, authorized remote flashing, start commands and keyboard or mouse input in the game.
- Extended minerals (ilmenite, rutile, zircon) and advanced metallurgy live in **MI: Physics (MI-P)**; dedicated bulk warehousing belongs to **MI: Storage**. Industrial Continuum Core runs completely standalone.
