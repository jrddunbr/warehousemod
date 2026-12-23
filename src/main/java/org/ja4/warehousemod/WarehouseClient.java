package org.ja4.warehousemod;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = WarehouseMod.ID, value = Dist.CLIENT)
public final class WarehouseClient {
    private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(WarehouseMod.id("equipment"));
    private static final KeyMapping RAISE = new KeyMapping("key.warehousemod.raise", InputConstants.KEY_R, CATEGORY);
    private static final KeyMapping LOWER = new KeyMapping("key.warehousemod.lower", InputConstants.KEY_F, CATEGORY);
    private static final KeyMapping TRANSFER = new KeyMapping("key.warehousemod.transfer", InputConstants.KEY_G, CATEGORY);
    private static int previousVehicle = -1;
    private static byte previousKeys;
    private static int heartbeat;

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(WarehouseMod.VEHICLE.get(), Renderer::new);
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(RAISE);
        event.register(LOWER);
        event.register(TRANSFER);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(WarehouseMod.MACHINE_MENU.get(), MachineScreen::new);
    }

    @SubscribeEvent
    public static void input(MovementInputUpdateEvent event) {
        var client = Minecraft.getInstance();
        if (client.gui.screen() != null && client.player != null && client.player.getVehicle() instanceof Equipment) {
            event.getInput().keyPresses = Input.EMPTY;
        }
    }

    @SubscribeEvent
    public static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, WarehouseMod.id("equipment_charge"), WarehouseClient::chargeHud);
    }

    private static void chargeHud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        var client = Minecraft.getInstance();
        if (client.player == null || client.gui.hud.isHidden() || client.gui.screen() != null) return;
        Equipment vehicle = client.player.getVehicle() instanceof Equipment riding ? riding
            : client.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Equipment targeted ? targeted : null;
        if (vehicle == null || vehicle.kind() == Equipment.Kind.JACK) return;
        Component charge = Component.translatable("message.warehousemod.charge", vehicle.energy(), Equipment.CAPACITY);
        int w = Math.max(94, client.font.width(charge) + 12);
        int x = graphics.guiWidth() - w - 9;
        int y = graphics.guiHeight() - 48;
        graphics.fill(x, y, x + w, y + 25, 0xd321282e);
        graphics.text(client.font, charge, x + 6, y + 4, 0xffeaf2f5, false);
        graphics.fill(x + 6, y + 16, x + w - 6, y + 21, 0xff52606a);
        graphics.fill(x + 6, y + 16, x + 6 + (w - 12) * vehicle.energy() / Equipment.CAPACITY, y + 21, 0xff58c28e);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        boolean transfer = false;
        while (TRANSFER.consumeClick()) transfer = true;
        if (client.player == null || !(client.player.getVehicle() instanceof Equipment vehicle)
            || vehicle.getControllingPassenger() != client.player || client.getConnection() == null) {
            previousVehicle = -1;
            return;
        }
        byte keys = 0;
        if (client.gui.screen() == null) {
            if (RAISE.isDown()) keys |= Equipment.Controls.UP;
            if (LOWER.isDown()) keys |= Equipment.Controls.DOWN;
            if (transfer) keys |= Equipment.Controls.TRANSFER;
        }
        if (keys != previousKeys || vehicle.getId() != previousVehicle || ++heartbeat >= 15) {
            client.getConnection().send(new Equipment.Controls(vehicle.getId(), keys));
            previousKeys = keys;
            previousVehicle = vehicle.getId();
            heartbeat = 0;
        }
    }

    static final class State extends EntityRenderState {
        Equipment.Kind kind = Equipment.Kind.JACK;
        CargoBlock.Load load = CargoBlock.Load.NONE;
        float yaw;
        float extension;
    }

    private static final class Renderer extends EntityRenderer<Equipment, State> {
        private static final RenderType MATERIAL =
            RenderTypes.entityCutout(WarehouseMod.id("textures/entity/equipment.png"));
        private static final int TYRE = 0x242a32;
        private static final int CHASSIS = 0x374552;
        private static final int YELLOW = 0xe5a72d;
        private static final int ORANGE = 0xe4743c;
        private static final int STEEL = 0x8597a1;
        private final ModelPart wheels = model(cubes()
            .addBox(-10, 0, -8, 4, 5, 5).addBox(6, 0, -8, 4, 5, 5)
            .addBox(-10, 0, 4, 4, 5, 5).addBox(6, 0, 4, 4, 5, 5));
        private final ModelPart chassis = model(cubes().addBox(-8, 3, -9, 16, 3, 18));
        private final ModelPart forklift = model(cubes().addBox(-8, 5, -10, 16, 5, 6)
            .addBox(-7, 5, -4, 14, 3, 10).addBox(-7, 36, -9, 14, 1.5f, 14));
        private final ModelPart guard = model(cubes()
            .addBox(-7, 8, -8, 1, 28, 1).addBox(6, 8, -8, 1, 28, 1)
            .addBox(-7, 8, 3, 1, 28, 1).addBox(6, 8, 3, 1, 28, 1)
            .addBox(-7, 35, -9, 14, 1, 14).addBox(-1, 9, 1, 2, 6, 2)
            .addBox(-3, 14, 0, 6, 1, 4));
        private final ModelPart seat = model(cubes().addBox(-3.5f, 16, -7, 7, 2, 6)
            .addBox(-3.5f, 18, -7, 7, 6, 1.5f).addBox(-2.5f, 8, -6, 5, 8, 4));
        private final ModelPart mast = model(cubes().addBox(-7, 4, 5, 2, 22, 3)
            .addBox(5, 4, 5, 2, 22, 3).addBox(-7, 24, 5, 14, 2, 3));
        private final ModelPart mastRails = model(cubes().addBox(-5, 0, 5.5f, 1.2f, 16, 1.2f)
            .addBox(3.8f, 0, 5.5f, 1.2f, 16, 1.2f).addBox(-0.55f, 0, 6, 1.1f, 16, 1.1f));
        private final ModelPart carriage = model(cubes().addBox(-7, 2, 7, 14, 4, 2)
            .addBox(-6, 6, 7, 1, 9, 1).addBox(5, 6, 7, 1, 9, 1)
            .addBox(-6, 14, 7, 12, 1, 1).addBox(-2, 6, 7, 1, 9, 1).addBox(1, 6, 7, 1, 9, 1));
        private final ModelPart jack = model(cubes().addBox(-7, 4, -8, 14, 2, 7)
            .addBox(-1, 5, -7, 2, 12, 2).addBox(-4, 16, -7, 8, 2, 2));
        private final ModelPart forks = model(cubes().addBox(-7, 2, 6, 14, 2, 2)
            .addBox(-6, 2, 7, 2.5f, 1.5f, 15).addBox(3.5f, 2, 7, 2.5f, 1.5f, 15));
        private final ModelPart tub = model(cubes().addBox(-8, 4, -8, 16, 4, 16)
            .addBox(-8, 7, -8, 16, 1, 2));
        private final ModelPart basket = model(cubes().addBox(-8, 9, -8, 16, 2, 16)
            .addBox(-8, 21, -8, 1, 1, 16).addBox(7, 21, -8, 1, 1, 16)
            .addBox(-8, 21, -8, 16, 1, 1).addBox(-8, 21, 7, 16, 1, 1)
            .addBox(-8, 11, -8, 1, 10, 1).addBox(7, 11, -8, 1, 10, 1)
            .addBox(-8, 11, 7, 1, 10, 1).addBox(7, 11, 7, 1, 10, 1));
        private final ModelPart arm = model(cubes().addBox(-0.7f, -0.7f, 0, 1.4f, 1.4f, 16));
        private final ModelPart pallet = model(cubes().addBox(-7, 3, 8, 14, 2, 14));
        private final ModelPart crate = model(cubes().addBox(-6, 5, 9, 12, 9, 12));
        private final ModelPart bundle = model(cubes().addBox(-6, 5, 9, 12, 7, 12));
        private final ModelPart straps = model(cubes()
            .addBox(-4, 5, 8.8f, 1, 7.3f, 12.4f).addBox(3, 5, 8.8f, 1, 7.3f, 12.4f));

        Renderer(EntityRendererProvider.Context context) {
            super(context);
            shadowRadius = 0.65f;
        }

        @Override
        public State createRenderState() { return new State(); }

        @Override
        public void extractRenderState(Equipment equipment, State state, float partial) {
            super.extractRenderState(equipment, state, partial);
            state.kind = equipment.kind();
            state.load = equipment.load();
            state.yaw = equipment.getYRot(partial);
            state.extension = equipment.extension();
        }

        @Override
        protected AABB getBoundingBoxForCulling(Equipment equipment, float partial) {
            return equipment.getBoundingBox().inflate(0.9, 0, 0.9).expandTowards(0, equipment.extension() + 1, 0);
        }

        @Override
        public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, -state.yaw);
            draw(wheels, TYRE, state, pose, collector);
            draw(chassis, CHASSIS, state, pose, collector);
            if (state.kind.basket) {
                draw(tub, state.kind == Equipment.Kind.TALL_LIFT ? ORANGE : YELLOW, state, pose, collector);
                drawScissor(state, pose, collector);
                pose.translate(0, state.extension, 0);
                draw(basket, YELLOW, state, pose, collector);
            } else {
                if (state.kind == Equipment.Kind.JACK) draw(jack, ORANGE, state, pose, collector);
                else {
                    draw(forklift, YELLOW, state, pose, collector);
                    draw(guard, CHASSIS, state, pose, collector);
                    draw(seat, TYRE, state, pose, collector);
                    draw(mast, CHASSIS, state, pose, collector);
                    pose.pushPose();
                    pose.translate(0, 0.24, 0);
                    pose.scale(1, 1.21f + state.extension, 1);
                    draw(mastRails, STEEL, state, pose, collector);
                    pose.popPose();
                }
                pose.translate(0, state.extension, 0);
                draw(forks, STEEL, state, pose, collector);
                if (state.kind == Equipment.Kind.FORKLIFT) draw(carriage, CHASSIS, state, pose, collector);
                if (state.load != CargoBlock.Load.NONE) draw(pallet, 0xad8052, state, pose, collector);
                if (state.load == CargoBlock.Load.CRATE) draw(crate, 0xc19360, state, pose, collector);
                if (state.load == CargoBlock.Load.BUNDLE) {
                    draw(bundle, 0x886140, state, pose, collector);
                    draw(straps, CHASSIS, state, pose, collector);
                }
            }
            pose.popPose();
            super.submit(state, pose, collector, camera);
        }

        private void drawScissor(State state, PoseStack pose, SubmitNodeCollector collector) {
            int sections = state.kind == Equipment.Kind.TALL_LIFT ? 4 : 2;
            float rise = (state.extension + 0.14f) / sections;
            for (int section = 0; section < sections; section++) {
                for (float side : new float[]{-0.33f, 0.33f}) {
                    for (int direction : new int[]{-1, 1}) {
                        float run = 0.83f * direction;
                        pose.pushPose();
                        pose.translate(side, 0.44 + section * rise, -run / 2);
                        pose.rotate(Axis.XP, (float) -Math.atan2(rise, run));
                        pose.scale(1, 1, (float) Math.hypot(rise, run));
                        draw(arm, STEEL, state, pose, collector);
                        pose.popPose();
                    }
                }
            }
        }

        private static CubeListBuilder cubes() { return CubeListBuilder.create().texOffs(0, 0); }

        private static ModelPart model(CubeListBuilder cubes) {
            MeshDefinition mesh = new MeshDefinition();
            mesh.getRoot().addOrReplaceChild("part", cubes, PartPose.ZERO);
            return LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("part");
        }

        private static void draw(ModelPart model, int rgb, State state, PoseStack pose, SubmitNodeCollector collector) {
            collector.submitModelPart(model, pose, MATERIAL, state.lightCoords, OverlayTexture.NO_OVERLAY,
                null, 0xff000000 | rgb, state.outlineColor);
        }
    }
}
