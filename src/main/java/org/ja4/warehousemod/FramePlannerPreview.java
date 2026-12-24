package org.ja4.warehousemod;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

@EventBusSubscriber(modid = WarehouseMod.ID, value = Dist.CLIENT)
final class FramePlannerPreview {
    private static final ContextKey<Preview> PREVIEW = new ContextKey<>(WarehouseMod.id("frame_planner_preview"));

    private record Preview(BayBlock.Geometry bay, boolean grounded, int color) {
        void draw(PoseStack.Pose pose, VertexConsumer buffer, Vec3 camera) {
            int lowerRow = grounded ? 0 : -1;
            Vec3 a = Vec3.atCenterOf(bay.cell(-1, lowerRow)).subtract(camera);
            Vec3 b = Vec3.atCenterOf(bay.cell(3, lowerRow)).subtract(camera);
            if (grounded) {
                a = a.add(0, -0.5, 0);
                b = b.add(0, -0.5, 0);
            }
            Vec3 c = Vec3.atCenterOf(bay.cell(3, 3)).subtract(camera);
            Vec3 d = Vec3.atCenterOf(bay.cell(-1, 3)).subtract(camera);
            if (!grounded) line(pose, buffer, a, b);
            line(pose, buffer, b, c);
            line(pose, buffer, c, d);
            line(pose, buffer, d, a);
        }

        private void line(PoseStack.Pose pose, VertexConsumer buffer, Vec3 from, Vec3 to) {
            Vec3 direction = to.subtract(from).normalize();
            vertex(pose, buffer, from, direction);
            vertex(pose, buffer, to, direction);
        }

        private void vertex(PoseStack.Pose pose, VertexConsumer buffer, Vec3 point, Vec3 direction) {
            buffer.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(color)
                .setNormal(pose, (float) direction.x, (float) direction.y, (float) direction.z).setLineWidth(3);
        }
    }

    @SubscribeEvent
    static void extract(ExtractLevelRenderStateEvent event) {
        Minecraft client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || player.isSpectator() || client.gui.screen() != null || client.gui.hud.isHidden()
            || !(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        var planner = player.getMainHandItem();
        if (!planner.is(WarehouseMod.FRAME_PLANNER.get())) return;
        var level = event.getLevel();
        var kit = player.getOffhandItem().getItem() instanceof BayBlock.Kit panel ? panel : null;
        var bay = FramePlanner.target(level, hit.getBlockPos(), hit.getDirection(), player.getDirection(), planner, kit);
        boolean grounded = bay.grounded(level);
        boolean blocked = bay.frame(grounded).stream().anyMatch(pos -> level.isOutsideBuildHeight(pos)
            || !level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos)
            || !level.getBlockState(pos).is(WarehouseMod.BEAM.get()) && !level.getBlockState(pos).canBeReplaced());
        if (!blocked && kit != null) {
            blocked = bay.cells(kit.kind()).stream().anyMatch(pos -> !level.getBlockState(pos).canBeReplaced());
        }
        event.getRenderState().setRenderData(PREVIEW, new Preview(bay, grounded, blocked ? 0xfffa605e : 0xff55ddff));
    }

    @SubscribeEvent
    static void submit(SubmitCustomGeometryEvent event) {
        var state = event.getLevelRenderState();
        Preview preview = state.getRenderData(PREVIEW);
        if (preview == null) return;
        Vec3 camera = state.cameraRenderState.pos;
        event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), RenderTypes.linesDepthBias(),
            (pose, vertices) -> preview.draw(pose, vertices, camera));
    }
}
