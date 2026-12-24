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
3. Hold a prefabricated panel kit and click a rim beam toward its opening. Wall, window, door surround, and roll-up door kits are vertical. Roof panels, ceiling panels, and optional mezzanine decks are horizontal. Build driving surfaces at one consistent height using sturdy blocks such as stone and concrete. Install a separately crafted vanilla door in a personnel surround.
4. Craft floor markings from paper and dye. Look away from blocks and sneak-use the stack to choose its pattern. Placement follows your facing. Use a wrench to rotate a placed marking or sneak-wrench to change its pattern. Use dye directly on a marking to recolor it.

For a **receiving shed**, use a two-by-two bay footprint. The front gets one roll-up door and one wall, one side gets a personnel door, and the rear gets a window for daylight. Allocate a staging bay inside the roll-up door and mark a pedestrian route along the wall. Four roof panels cover the shed. Build solid level flooring to both sides of the door sill.

For a **two-story distribution warehouse**, repeat the perimeter one level higher. Put three mezzanine decks in the middle frame and reserve the fourth opening for the freight elevator. Put pallet racks along one wall, leaving a clear aisle to approach shelves straight on. Extend the lobby floor flush with the elevator platform at every stop. A wall bay is four blocks tall from one shared sill to the next.

## Store and move goods

Place a pallet and use a **Pallet Crate** or **Bundle Straps** on it. Crates have nine slots for mixed goods. Bundles accept four stacks of one item from the `warehousemod:bulk_materials` tag. Open a package while it is staged on the floor or a rack. Sneak-wrench an empty package to detach it.

Click the middle of a three-block-wide space on sturdy flooring to place a rack bay. The shelves are one block apart, with three pallet positions on each of the three levels. Place bays directly beside each other for longer rows. A pallet jack can serve floor pallets and bottom shelves. A forklift can serve all three levels. Face the forks toward the shelf and stop before transferring. A loaded pallet keeps its package and contents when handled, picked up after dismantling, or reloaded from a save.

Right-click equipment to mount it. Use **W/S** to drive and **A/D** to steer. **R/F** raise and lower the forks or basket. **G** transfers a pallet. Drive forklifts with the forks stowed. Scissor lifts can drive with the basket raised and travel at half speed above halfway. Compact and tall scissor lifts rise three and six blocks respectively. Look at or drive powered equipment to see its charge gauge, or use a wrench while sneaking to pack a stowed, unoccupied, unloaded vehicle.

## Power and freight elevator

- Feed furnace fuel to the generator and place a charging dock beside it. Park powered equipment close to the dock to charge, including while seated. Use the generator or dock to open its energy screen and manage generator fuel. The generator supplies 40 FE/t and the dock can deliver up to 100 FE/t from its buffer. Other Forge Energy sources can supply the dock, roll-up door, or elevator.
- Right-click a roll-up door or use a redstone signal. With 100 FE available, it moves immediately and uses that charge. Otherwise, it takes about three seconds to open or close one row at a time. Feed energy at the lowest corner of the insert. The door waits for a clear opening before closing.
- Face the elevator controller into a clear 3×3 shaft, with its top flush with the bottom lobby floor. Install a Freight Elevator Winch directly below the controller. Leave room around the shaft for two enclosed sides and gates at both ends. Leave three clear blocks above the deck at every stop. Call stations face the same direction, sit two blocks to the left of the controller, and are one block above their lobby floor. Link the bottom station first by using a wrench on the controller and then on the station. Link one to three additional stations, at least three blocks apart, within a 24-block rise.
- Use a call station to summon the lift. Right-click the deck when aboard to open the floor controls. A gate opens only where the car is parked beside a full landing floor. Drivers can also use **R/F**. Park the equipment and its load entirely on the platform before departing. For an older elevator, fit the winch and use a wrench on the controller to install the enclosure.

The Python script at `tools/generate_resources.py` regenerates the checked-in recipes, textures, and models using the standard library.
