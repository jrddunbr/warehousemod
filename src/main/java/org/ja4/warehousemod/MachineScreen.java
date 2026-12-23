package org.ja4.warehousemod;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class MachineScreen extends AbstractContainerScreen<MachineMenu> {
    private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("textures/gui/container/furnace.png");
    private Button down;
    private Button up;

    MachineScreen(MachineMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 176, 166); }

    @Override
    protected void init() {
        super.init();
        down = landingButton("menu.warehousemod.previous_floor", 13, MachineMenu.DOWN);
        up = landingButton("menu.warehousemod.next_floor", 90, MachineMenu.UP);
        updateButtons();
    }

    private Button landingButton(String key, int x, int direction) {
        return addRenderableWidget(Button.builder(Component.translatable(key), button ->
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, direction))
            .bounds(leftPos + x, topPos + 49, 73, 17).build());
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateButtons();
    }

    private void updateButtons() {
        down.visible = up.visible = menu.kind() == MachineBlock.Kind.ELEVATOR;
        down.active = menu.canSelect(MachineMenu.DOWN);
        up.active = menu.canSelect(MachineMenu.UP);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tick) {
        super.extractBackground(graphics, mouseX, mouseY, tick);
        int x = leftPos, y = topPos;
        graphics.blit(RenderPipelines.GUI_TEXTURED, BACKGROUND, x, y, 0, 0, imageWidth, imageHeight, 256, 256);
        graphics.fill(x + 8, y + 16, x + 168, y + 73, 0xffc6c6c6);
        graphics.fill(x + 14, y + 35, x + 162, y + 44, 0xff46535c);
        int charged = 148 * menu.energy() / Math.max(1, menu.capacity());
        graphics.fill(x + 14, y + 35, x + 14 + charged, y + 44, 0xff4e986a);
        if (menu.kind() == MachineBlock.Kind.GENERATOR) {
            graphics.fill(x + 20, y + 48, x + 38, y + 66, 0xff838383);
            graphics.outline(x + 20, y + 48, 18, 18, 0xff505050);
            graphics.fill(x + 75, y + 58, x + 155, y + 64, 0xff535353);
            graphics.fill(x + 75, y + 58, x + 75 + 80 * menu.fuelPercent() / 100, y + 64, 0xffda8d3d);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractLabels(graphics, mouseX, mouseY);
        Component energy = Component.translatable("message.warehousemod.charge", menu.energy(), menu.capacity());
        graphics.text(font, energy, 14, 22, 0xff30343a, false);
        if (menu.kind() == MachineBlock.Kind.GENERATOR) {
            graphics.text(font, Component.translatable("menu.warehousemod.fuel"), 75, 47, 0xff30343a, false);
        }
    }
}
