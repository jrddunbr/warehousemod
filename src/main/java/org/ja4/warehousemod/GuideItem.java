package org.ja4.warehousemod;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;

final class GuideItem extends Item {
    private static final List<String> PAGES = List.of(
        """
        WAREHOUSE MOD

        1  Steel bays
        2  Receiving shed
        3  Distribution warehouse
        4  Cargo
        5  Equipment
        6  Freight elevator
        """,
        """
        STEEL BAYS

        Frame Planner: click a corner to build a bay using your beams and bolts. Walls extend up and right. Sneak-use for a flat bay.

        A solid floor can replace a wall's bottom beam. Hold a panel kit in your offhand. High-Bay LED Lights hang below solid ceilings or Warehouse ceiling panels.
        """,
        """
        RECEIVING SHED

        Wall bays, top view
           [W][G]
        [W]      [W]
        [P]      [W]
           [D][W]

        W wall • G window
        P person • D roll-up

        101 beams, 112 bolts, 5 wall kits, 1 of each other wall kit, 4 roof kits. Mark walking space along the left wall.
        """,
        """
        DISTRIBUTION

        Use a 2 × 2 lower shell as in the shed. Deck three bays and leave one open for the lift. Repeat the perimeter above the mezzanine. Put racks along the sides.

        170 beams, 192 bolts, 16 wall inserts, 3 decks, 4 roofs, 1 elevator, 2 stations.
        """,
        """
        PALLET CARGO

        Use a crate or straps on a placed pallet. Crates take any loose goods. A bundle holds four stacks of one bulk item.

        Right-click to open. Wrench an empty package while sneaking to remove it. Rack bays are 3 wide, with shelves every block. Add bays beside each other or use a kit on the top bay to stack it.
        """,
        """
        DRIVE AND LIFT

        Steer with movement keys. R and F raise and lower. G transfers a pallet at the forks. Sneak-use with a wrench to pack a stowed, unloaded vehicle.

        Raised scissor lifts drive at half speed above halfway. Park by a charging dock to charge while seated.
        """,
        """
        FREIGHT ELEVATOR

        Use a Frame Kit on the center of a clear 3 × 3 floor. Stack kits to extend it. Power any frame block. Leave three-wide landings with three clear blocks above, and put call stations beside either side wall at landing height.

        Right-click a landing to call. On the deck, right-click it for floor controls. Drivers use R/F.
        """);

    GuideItem(Properties properties) {
        super(properties.component(DataComponents.WRITTEN_BOOK_CONTENT,
            new WrittenBookContent(Filterable.passThrough("Warehouse Building Guide"), "Warehouse Mod", 0,
                PAGES.stream().map(page -> Filterable.<Component>passThrough(Component.literal(page.strip()))).toList(), true)));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        player.openItemGui(player.getItemInHand(hand), hand);
        return InteractionResult.SUCCESS;
    }
}
