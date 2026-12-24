# Warehouse Mod

Warehouse Mod adds modular steel warehouses, pallet handling, and powered freight equipment to Minecraft. It runs on NeoForge with Java 25 and includes a survival recipe book and a craftable Warehouse Building Guide.

| Branch | Minecraft | NeoForge |
| --- | --- | --- |
| `neoforge-26.3` | 26.3 | 26.3.0.115 |
| `neoforge-26.4` | 26.4 | 26.4.0.34-beta |

Run `./gradlew build` to create the mod JAR under `build/libs`, `./gradlew runClient` for a development client, or `./gradlew build runGameTestServer` to run the in-world tests.

## Build a warehouse

Craft a **Frame Planner** from paper, a thin steel sheet, and a steel bolt. Right-click a foundation to start above the face you clicked, or click an existing beam to start on that beam. The outline shows the bay before you place it. A wall bay extends upward and to your right. Sneak-right-click with the planner to switch to horizontal bays, which extend forward and to your right.

A full bay uses 16 beams and 16 bolts. Click the top of a continuous solid floor to use it as the bottom edge of a wall bay. That uses 11 beams and 10 bolts. Start the next bay on the far corner of the last one to reuse the shared edge and its joints. Hold a window, wall, door, roof, ceiling, or deck kit in your offhand to fit it in the same click. The kit selects the bay orientation. For a ceiling, aim at the wall header or at the underside of a solid support. The panel fits to the underside of its horizontal frame. An obstructed placement leaves your inventory and the build intact.

### Manual construction

1. Craft **Steel I-Beams**, **Thin Steel Sheets**, **Steel Bolts**, and a **Wrench**. One iron ingot makes eight sheets. Each sheet can be turned into two bolts.
2. Make a five-by-five ring of I-beams with a three-by-three opening. Right-click near the joint between beam blocks with a wrench and bolts in your inventory. Adjacent bays can reuse a finished edge. Sneak-wrench a joint to undo it.
3. Hold a prefabricated panel kit and click a rim beam toward its opening. Wall, window, door surround, and roll-up door kits are vertical. Roof panels, ceiling panels, and optional mezzanine decks are horizontal. Build driving surfaces at one consistent height using sturdy blocks such as stone and concrete. Install a crafted **Centered Personnel Door** in a personnel surround for a door that sits flush with the wall. The surround also accepts vanilla doors.

To fit a roof from a scissor lift, hold a **Roof Panel Kit**, look up through a completed frame, and right-click anywhere inside the opening within normal reach.
4. Craft floor markings from paper and dye. Look away from blocks and sneak-use the stack to choose its pattern. Placement follows your facing. Use a wrench to rotate a placed marking or sneak-wrench to change its pattern. Use dye directly on a marking to recolor it.

For a **receiving shed**, use a two-by-two bay footprint. The front gets one roll-up door and one wall, one side gets a personnel door, and the rear gets a window for daylight. Allocate a staging bay inside the roll-up door and mark a pedestrian route along the wall. Four roof panels cover the shed. Build solid level flooring to both sides of the door sill.

For a **two-story distribution warehouse**, repeat the perimeter one level higher. Put three mezzanine decks in the middle frame and reserve the fourth opening for the freight elevator. Put pallet racks along one wall, leaving a clear aisle to approach shelves straight on. Extend the lobby floor flush with the elevator platform at every stop. A wall bay is four blocks tall from one shared sill to the next.

## Store and move goods

Place a pallet and use a **Pallet Crate** or **Bundle Straps** on it. Crates have nine slots for mixed goods. Bundles accept four stacks of one item from the `warehousemod:bulk_materials` tag. Open a package while it is staged on the floor or a rack. Sneak-wrench an empty package to detach it.

Click the middle of a three-block-wide space on sturdy flooring to place a rack bay. The shelves are one block apart, with three pallet positions on each of the three levels. Place bays beside each other for longer rows, or use another rack kit on the top bay to add three levels. Dismantle a stack from the top to keep the lower bays in place. A pallet jack serves floor pallets and bottom shelves. A forklift reaches four blocks above its driving surface. Face the forks toward the shelf and stop before transferring. A loaded pallet keeps its package and contents when handled, picked up after dismantling, or reloaded from a save.

Look up and use a **High-Bay LED Light** on the underside of a ceiling block, upper slab, steel beam, or Warehouse roof or ceiling panel. The chain adjusts to meet the surface. The fixture emits light level 15.

Right-click equipment to mount it. Use **W/S** to drive and **A/D** to steer. **R/F** raise and lower the forks or basket. **G** transfers a pallet. Forklifts can drive with raised forks when the forks, mast, and load have clearance. Scissor lifts can drive with the basket raised and travel at half speed above halfway. Compact and tall scissor lifts rise three and six blocks respectively. Look at or drive powered equipment to see its charge gauge, or use a wrench while sneaking to pack a stowed, unoccupied, unloaded vehicle.

## Power and freight elevator

- Feed furnace fuel to the generator and place a charging dock beside it. Park powered equipment close to the dock to charge, including while seated. Use the generator or dock to open its energy screen and manage generator fuel. The generator supplies 40 FE/t and the dock can deliver up to 100 FE/t from its buffer. Other Forge Energy sources can supply the dock, roll-up door, or elevator.
- Right-click a roll-up door or use a redstone signal. With 100 FE available, it moves immediately and uses that charge. Otherwise, it takes about three seconds to open or close one row at a time. Feed energy at the lowest corner of the insert. The door waits for a clear opening before closing.
- Use a **Freight Elevator Frame Kit** on the center floor block of a clear 3×3 space. The side facing you becomes the front. Use another kit on the parked frame to add four blocks of height. Connect a Forge Energy source to any frame block.
- Build a flat, three-block-wide landing directly beside either end of the frame, with three blocks of clear headroom. The frame detects the landing and forms a gate that opens when the car arrives. Place an **Elevator Call Station** beside either side wall at landing height to summon the car. A station links automatically, and the controls on the car can reach detected floors without their own stations.
- Use a call station to summon the lift. Right-click the deck when aboard to open the floor controls. Drivers can also use **R/F**. Park the equipment and its load entirely on the platform before departing. Older elevators use a separate winch and wrench-linked stations.

The Python script at `tools/generate_resources.py` regenerates the checked-in recipes, textures, and models using the standard library.

## License

Warehouse Mod is licensed under the [MIT License](LICENSE).
