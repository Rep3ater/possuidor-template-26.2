package ladysnake.requiem.client.god;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import ladysnake.requiem.common.god.GodColorUtil;
import ladysnake.requiem.common.god.GodCutsceneStage;
import ladysnake.requiem.common.god.GodModCompatHandler;
import ladysnake.requiem.common.god.GodSeveredHeadHelper;
import ladysnake.requiem.common.god.GodTintedAxeHelper;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Film-inspired 3D character animation & cinematography renderer for the God cutscene system.
 * Implements non-linear easing curves, anticipation wind-ups, overlapping limb action,
 * torso/hip weight shifts, continuous breathing & idle secondary motion, backlit sunset
 * silhouette rim-lighting, multi-act extended kill sequences, and 3D axe/head props.
 */
public final class GodCutsceneRenderer {
    private static final Set<Integer> PUSHED_ENTITIES = new HashSet<>();
    private static final Map<HumanoidModel<?>, HumanoidSnapshot> ACTIVE_SNAPSHOTS = new IdentityHashMap<>();
    private static final ItemStack PLAIN_IRON_AXE = new ItemStack(Items.IRON_AXE);
    private static final ItemStack SEVERED_HEAD_STACK = new ItemStack(Items.PLAYER_HEAD);

    private record PartSnapshot(
        float x, float y, float z,
        float xRot, float yRot, float zRot,
        float xScale, float yScale, float zScale,
        boolean visible
    ) {
        static PartSnapshot capture(ModelPart p) {
            return new PartSnapshot(p.x, p.y, p.z, p.xRot, p.yRot, p.zRot, p.xScale, p.yScale, p.zScale, p.visible);
        }

        void restore(ModelPart p) {
            p.x = x;
            p.y = y;
            p.z = z;
            p.xRot = xRot;
            p.yRot = yRot;
            p.zRot = zRot;
            p.xScale = xScale;
            p.yScale = yScale;
            p.zScale = zScale;
            p.visible = visible;
        }
    }

    private record HumanoidSnapshot(
        PartSnapshot head,
        PartSnapshot hat,
        PartSnapshot body,
        PartSnapshot rightArm,
        PartSnapshot leftArm,
        PartSnapshot rightLeg,
        PartSnapshot leftLeg
    ) {
        static HumanoidSnapshot capture(HumanoidModel<?> m) {
            return new HumanoidSnapshot(
                PartSnapshot.capture(m.head),
                PartSnapshot.capture(m.hat),
                PartSnapshot.capture(m.body),
                PartSnapshot.capture(m.rightArm),
                PartSnapshot.capture(m.leftArm),
                PartSnapshot.capture(m.rightLeg),
                PartSnapshot.capture(m.leftLeg)
            );
        }

        void restore(HumanoidModel<?> m) {
            head.restore(m.head);
            hat.restore(m.hat);
            body.restore(m.body);
            rightArm.restore(m.rightArm);
            leftArm.restore(m.leftArm);
            rightLeg.restore(m.rightLeg);
            leftLeg.restore(m.leftLeg);
            syncPlayerOverlays(m);
        }
    }

    public static void captureAndResetModel(HumanoidModel<?> model) {
        ACTIVE_SNAPSHOTS.put(model, HumanoidSnapshot.capture(model));
        resetModelDefaults(model);
    }

    public static void restoreSnapshottedModel(HumanoidModel<?> model) {
        HumanoidSnapshot snap = ACTIVE_SNAPSHOTS.remove(model);
        if (snap != null) {
            snap.restore(model);
        }
    }

    public static void syncOverlays(HumanoidModel<?> model) {
        syncPlayerOverlays(model);
    }

    private GodCutsceneRenderer() { }

    public static void onRenderHand(RenderHandEvent event) {
        if (GodCutsceneClientState.shouldHideFirstPersonHand()) {
            event.setCanceled(true);
        }
    }

    /**
     * Whole-body PoseStack transforms with non-linear easing, anticipation, weight shifts,
     * ragdoll knee-buckling, sitting, high-jump stomping, and pinning the God backward.
     */
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        GodCutsceneStage stage = GodCutsceneClientState.stage();
        if (stage == GodCutsceneStage.NONE) {
            return;
        }
        LivingEntity entity = event.getEntity();
        int id = entity.getId();
        boolean isGod = (id == GodCutsceneClientState.godEntityId());
        boolean isTarget = (id == GodCutsceneClientState.targetEntityId());
        if (!isGod && !isTarget) {
            if (stage.isInVoidDomain() && GodCutsceneClientState.isLocalPlayerParticipant()) {
                // Hide bystander mobs during the Desolate Sunset Void Plains domain expansion
                event.setCanceled(true);
            }
            return;
        }

        GodCutsceneClientState.enforceCombatantRotations();

        float partialTick = event.getPartialTick();
        float progress = GodCutsceneClientState.getStageProgress(partialTick);
        float timer = GodCutsceneClientState.getTimerFraction(partialTick);
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        PUSHED_ENTITIES.add(id);

        if (isGod) {
            switch (stage) {
                case LUNGE -> {
                    float arcPitch = Mth.lerp(GodCutsceneStage.easeInOutCubic(timer), 52.0F, 112.0F);
                    applyLocalBodyRotation(pose, bodyYaw, 0.65D, arcPitch, 0.0F);
                }
                case STAGE_2_STOMACH_KICK -> {
                    float recoil = GodCutsceneStage.easeOutBack(GodCutsceneStage.subPhase(progress, 0.16F, 0.65F), 1.35F);
                    float bend = recoil * 32.0F;
                    applyLocalBodyRotation(pose, bodyYaw, 0.85D, bend, 0.0F);
                }
                case STAGE_3_AXE_THROW -> {
                    if (timer >= 0.35F) {
                        float impact = GodCutsceneStage.easeOutBack(GodCutsceneStage.subPhase(timer, 0.35F, 0.72F), 1.6F);
                        applyLocalBodyRotation(pose, bodyYaw, 0.9D, -26.0F * impact, 0.0F);
                    }
                }
                case STAGE_4_DECISION_QTE -> {
                    float sway = Mth.sin((GodCutsceneClientState.stageTicks() + partialTick) * 0.15F) * 3.5F;
                    applyLocalBodyRotation(pose, bodyYaw, 0.9D, -18.0F + sway, 0.0F);
                }
                case STAGE_5_FINISH_LEAP, STAGE_5_DEEPEN_1, STAGE_6_DEEPEN_2, STAGE_7_DEEPEN_3, STAGE_8_CLIMAX_KILL -> {
                    float tilt = (stage == GodCutsceneStage.STAGE_5_FINISH_LEAP)
                        ? Mth.lerp(GodCutsceneStage.easeInQuart(progress), -18.0F, -78.0F)
                        : -78.0F;
                    double drop = (stage == GodCutsceneStage.STAGE_5_FINISH_LEAP)
                        ? Mth.lerp(GodCutsceneStage.easeInQuart(progress), 0.0D, -0.38D)
                        : -0.38D;
                    pose.translate(0.0D, drop, 0.0D);
                    applyLocalBodyRotation(pose, bodyYaw, 0.65D, tilt, 0.0F);
                }
                default -> { }
            }
        } else if (isTarget) {
            switch (stage) {
                case STAGE_1_DEATH_DECAPITATION -> {
                    if (timer >= 0.19F) {
                        float kneeP = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(timer, 0.19F, 0.46F));
                        float fallP = GodCutsceneStage.easeInQuart(GodCutsceneStage.subPhase(timer, 0.36F, 0.72F));
                        pose.translate(0.0D, -0.35D * kneeP - 0.35D * fallP, 0.0D);
                        applyLocalBodyRotation(pose, bodyYaw, 0.65D, -84.0F * fallP, 18.0F * fallP);
                    }
                }
                case STAGE_2_DEATH_HEAD_CRUSH -> {
                    if (timer >= 0.30F) {
                        float kneeDrop = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(timer, 0.30F, 0.46F));
                        float flatFall = GodCutsceneStage.easeInQuart(GodCutsceneStage.subPhase(timer, 0.46F, 0.68F));
                        pose.translate(0.0D, -0.38D * kneeDrop - 0.32D * flatFall, 0.0D);
                        applyLocalBodyRotation(pose, bodyYaw, 0.45D, 88.0F * flatFall, 0.0F);
                    }
                }
                case STAGE_3_EXPLODE_QTE -> {
                    float amp = 0.02F + timer * 0.09F;
                    float t = (GodCutsceneClientState.stageTicks() + partialTick) * 3.2F;
                    pose.translate(Math.sin(t) * amp, 0.0D, Math.cos(t * 1.4F) * amp);
                }
                case STAGE_3_DEATH_BODY_EXPLODE -> {
                    if (timer < 0.27F) {
                        float arch = GodCutsceneStage.easeInOutCubic(timer / 0.27F);
                        float tremor = Mth.sin((GodCutsceneClientState.stageTicks() + partialTick) * 3.6F) * 0.045F * arch;
                        pose.translate(tremor, 0.0D, -tremor);
                        applyLocalBodyRotation(pose, bodyYaw, 0.9D, -28.0F * arch, 0.0F);
                    }
                }
                case STAGE_4_DECISION_QTE -> {
                    pose.translate(0.0D, -0.52D, 0.0D);
                }
                default -> { }
            }
        }
    }

    /**
     * Conjugates whole-body pitch and roll by (180 - bodyYaw) so that rotations applied in
     * onRenderLivingPre (before LivingEntityRenderer#setupRotations) always tilt the entity
     * along its own local forward/backward and left/right axes at any compass orientation.
     */
    private static void applyLocalBodyRotation(
        PoseStack pose,
        float bodyYaw,
        double pivotY,
        float localPitchDeg,
        float localRollDeg
    ) {
        pose.translate(0.0D, pivotY, 0.0D);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
        if (Math.abs(localPitchDeg) > 1.0E-3F) {
            pose.mulPose(Axis.XP.rotationDegrees(localPitchDeg));
        }
        if (Math.abs(localRollDeg) > 1.0E-3F) {
            pose.mulPose(Axis.ZP.rotationDegrees(localRollDeg));
        }
        pose.mulPose(Axis.YP.rotationDegrees(-(180.0F - bodyYaw)));
        pose.translate(0.0D, -pivotY, 0.0D);
    }

    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity entity = event.getEntity();
        int id = entity.getId();
        PoseStack pose = event.getPoseStack();

        boolean wasPushed = PUSHED_ENTITIES.remove(id);
        if (wasPushed) {
            pose.popPose();
        }

        EntityModel<?> rawModel = event.getRenderer().getModel();
        if (rawModel instanceof HumanoidModel<?> hm) {
            HumanoidSnapshot snap = ACTIVE_SNAPSHOTS.remove(hm);
            if (snap != null) {
                snap.restore(hm);
            }
        }

        GodCutsceneStage stage = GodCutsceneClientState.stage();
        if (stage == GodCutsceneStage.NONE) {
            return;
        }

        boolean isGod = (id == GodCutsceneClientState.godEntityId());
        boolean isTarget = (id == GodCutsceneClientState.targetEntityId());
        if (!isGod && !isTarget) {
            return;
        }

        float partialTick = event.getPartialTick();
        float progress = GodCutsceneClientState.getStageProgress(partialTick);
        float timer = GodCutsceneClientState.getTimerFraction(partialTick);
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = LightTexture.FULL_BRIGHT;

        // Render Glowing Sunset Backlight Rim-Light Silhouette Contour
        if (stage.isInVoidDomain() && !(stage == GodCutsceneStage.STAGE_3_DEATH_BODY_EXPLODE && isTarget && timer >= 0.27F)) {
            renderSunsetRimSilhouette(event, entity, pose, buffers, partialTick);
        }

        if (isGod) {
            renderGodProps(entity, stage, progress, timer, partialTick, pose, buffers, light);
        } else {
            renderVictimProps(entity, stage, progress, timer, partialTick, pose, buffers, light);
        }
    }

    /**
     * Renders a backlit golden/colorset sunset rim-light contour around the character's 3D silhouette.
     * Uses RenderType.entityTranslucentEmissive with the entity's actual texture so Iris/Oculus shaders
     * apply native HDR bloom and Customizable Player Models (CPM) remains compatible.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void renderSunsetRimSilhouette(
        RenderLivingEvent.Post<?, ?> event,
        LivingEntity entity,
        PoseStack pose,
        MultiBufferSource buffers,
        float partialTick
    ) {
        if (GodModCompatHandler.isCpmLoaded()) {
            return;
        }
        EntityModel model = event.getRenderer().getModel();
        if (model == null) {
            return;
        }
        net.minecraft.resources.ResourceLocation tex = ((net.minecraft.client.renderer.entity.EntityRenderer) event.getRenderer()).getTextureLocation(entity);
        if (tex == null) {
            return;
        }
        int sunsetGlow = GodColorUtil.lerpRgb(GodCutsceneClientState.secondaryColor(), 0xFFFFB84D, 0.38F);
        int alpha = GodModCompatHandler.isShaderPackInUse() ? 110 : 72;
        int rimArgb = (alpha << 24) | (sunsetGlow & 0xFFFFFF);

        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
        pose.scale(-1.028F, -1.024F, 1.028F);
        pose.translate(0.0F, -1.501F, -0.022F);

        VertexConsumer consumer = buffers.getBuffer(RenderType.entityTranslucentEmissive(tex));
        model.renderToBuffer(pose, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, rimArgb);
        pose.popPose();
    }

    private static void renderGodProps(
        LivingEntity god,
        GodCutsceneStage stage,
        float progress,
        float timer,
        float partialTick,
        PoseStack pose,
        MultiBufferSource buffers,
        int light
    ) {
        Minecraft mc = Minecraft.getInstance();
        float bodyYaw = Mth.rotLerp(partialTick, god.yBodyRotO, god.yBodyRot);

        switch (stage) {
            case STAGE_1_AXE_INTRO, STAGE_1_AXE_QTE, STAGE_1_DEATH_DECAPITATION -> {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
                float swing;
                double tx = -0.42D;
                double ty = 1.38D;
                double tz = -0.42D;
                if (stage == GodCutsceneStage.STAGE_1_AXE_INTRO) {
                    float e = GodCutsceneStage.easeOutBack(progress, 1.25F);
                    swing = Mth.lerp(e, -85.0F, -32.0F);
                } else if (stage == GodCutsceneStage.STAGE_1_AXE_QTE) {
                    swing = Mth.lerp(progress, -32.0F, 28.0F);
                } else {
                    // 4-Act Decapitation Axe motion
                    if (timer < 0.19F) {
                        float windup = GodCutsceneStage.easeInOutCubic(timer / 0.19F);
                        swing = Mth.lerp(windup, 15.0F, -75.0F);
                        tx = Mth.lerp(windup, -0.42D, -0.62D);
                    } else if (timer < 0.72F) {
                        float cleave = GodCutsceneStage.easeOutBack(GodCutsceneStage.subPhase(timer, 0.19F, 0.36F), 1.4F);
                        swing = Mth.lerp(cleave, -75.0F, 92.0F);
                        tx = Mth.lerp(cleave, -0.62D, 0.45D);
                    } else {
                        // Act IV: Lowering axe to side and flicking blood off blade
                        float lower = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(timer, 0.72F, 0.95F));
                        swing = Mth.lerp(lower, 92.0F, 45.0F);
                        ty = Mth.lerp(lower, 1.25D, 0.78D);
                    }
                }
                pose.translate(tx, ty, tz);
                pose.mulPose(Axis.XP.rotationDegrees(swing));
                pose.mulPose(Axis.YP.rotationDegrees(90.0F));
                pose.scale(1.18F, 1.18F, 1.18F);
                mc.getItemRenderer().renderStatic(
                    PLAIN_IRON_AXE,
                    ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    light,
                    OverlayTexture.NO_OVERLAY,
                    pose,
                    buffers,
                    god.level(),
                    god.getId()
                );
                pose.popPose();
            }
            case STAGE_3_AXE_THROW -> {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
                if (timer < 0.35F) {
                    float flyT = GodCutsceneStage.easeInQuart(timer / 0.35F);
                    double zDist = Mth.lerp(flyT, -2.95D, -0.24D);
                    pose.translate(0.0D, 1.22D + Math.sin(flyT * Math.PI) * 0.45D, zDist);
                    pose.mulPose(Axis.XP.rotationDegrees(flyT * 1080.0F));
                } else {
                    float wobble = GodCutsceneStage.dampedSpring((timer - 0.35F) * 10.0F, 18.0F, 4.0F) * 14.0F;
                    pose.translate(0.0D, 1.18D, -0.22D);
                    pose.mulPose(Axis.XP.rotationDegrees(125.0F + wobble));
                }
                pose.scale(1.18F, 1.18F, 1.18F);
                mc.getItemRenderer().renderStatic(
                    PLAIN_IRON_AXE,
                    ItemDisplayContext.FIXED,
                    light,
                    OverlayTexture.NO_OVERLAY,
                    pose,
                    buffers,
                    god.level(),
                    god.getId()
                );
                pose.popPose();
            }
            case STAGE_4_DECISION_QTE, STAGE_4_FLEE_CLEAN, STAGE_4_FLEE_LATE_THROW -> {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
                double pullOut = (stage == GodCutsceneStage.STAGE_4_FLEE_CLEAN || stage == GodCutsceneStage.STAGE_4_FLEE_LATE_THROW)
                    ? -GodCutsceneStage.easeInOutCubic(progress) * 0.48D
                    : 0.0D;
                pose.translate(0.0D, 1.18D, -0.22D + pullOut);
                pose.mulPose(Axis.XP.rotationDegrees(125.0F));
                pose.scale(1.18F, 1.18F, 1.18F);
                mc.getItemRenderer().renderStatic(
                    PLAIN_IRON_AXE,
                    ItemDisplayContext.FIXED,
                    light,
                    OverlayTexture.NO_OVERLAY,
                    pose,
                    buffers,
                    god.level(),
                    god.getId()
                );
                pose.popPose();
            }
            case STAGE_5_FINISH_LEAP, STAGE_5_DEEPEN_1, STAGE_6_DEEPEN_2, STAGE_7_DEEPEN_3, STAGE_8_CLIMAX_KILL -> {
                // During STAGE_8_CLIMAX_KILL Act III-IV (timer >= 0.62), the player has wrenched the Cleaver out of God's chest!
                if (stage == GodCutsceneStage.STAGE_8_CLIMAX_KILL && timer >= 0.62F) {
                    break;
                }
                float merge = stage.axeMergeProgress(GodCutsceneClientState.qteProgress());
                double depth = merge * 0.36D;
                if (stage == GodCutsceneStage.STAGE_8_CLIMAX_KILL && timer >= 0.50F) {
                    float pull = GodCutsceneStage.easeInQuart(GodCutsceneStage.subPhase(timer, 0.50F, 0.62F));
                    depth -= pull * 0.45D;
                }

                int mergedPrimary = GodColorUtil.lerpRgb(0xFFFFFFFF, GodCutsceneClientState.primaryColor(), merge);
                int mergedSecondary = GodColorUtil.lerpRgb(0xFFFFFFFF, GodCutsceneClientState.secondaryColor(), merge);
                ItemStack renderAxe = (merge > 0.03F)
                    ? GodTintedAxeHelper.createGodKillerAxe(mergedPrimary, mergedSecondary, "God")
                    : PLAIN_IRON_AXE;

                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
                pose.translate(0.0D, 0.72D - depth * 0.42D, -0.45D + depth * 0.35D);
                pose.mulPose(Axis.XP.rotationDegrees(45.0F));
                pose.scale(1.24F, 1.24F, 1.24F);
                mc.getItemRenderer().renderStatic(
                    renderAxe,
                    ItemDisplayContext.FIXED,
                    light,
                    OverlayTexture.NO_OVERLAY,
                    pose,
                    buffers,
                    god.level(),
                    god.getId()
                );
                pose.popPose();
            }
            default -> { }
        }
    }

    private static void renderVictimProps(
        LivingEntity victim,
        GodCutsceneStage stage,
        float progress,
        float timer,
        float partialTick,
        PoseStack pose,
        MultiBufferSource buffers,
        int light
    ) {
        Minecraft mc = Minecraft.getInstance();
        float bodyYaw = Mth.rotLerp(partialTick, victim.yBodyRotO, victim.yBodyRot);

        if (stage == GodCutsceneStage.STAGE_1_DEATH_DECAPITATION && timer >= 0.19F) {
            // Render the victim's severed head flying off in a realistic slow-motion ballistic arc and bouncing on the sand
            float headT = GodCutsceneStage.subPhase(timer, 0.19F, 0.85F);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            double hx = headT * 1.45D;
            double bounce = (headT < 0.68F)
                ? (1.42D + Math.sin((headT / 0.68F) * Math.PI) * 1.45D - (headT / 0.68F) * 1.15D)
                : (0.27D + Math.abs(Math.sin(((headT - 0.68F) / 0.32F) * Math.PI * 2.0D)) * 0.28D * (1.0D - headT));
            double hz = headT * 2.15D;
            pose.translate(hx, bounce, hz);
            pose.mulPose(Axis.XP.rotationDegrees(headT * 620.0F));
            pose.mulPose(Axis.ZP.rotationDegrees(headT * 410.0F));
            pose.scale(0.95F, 0.95F, 0.95F);
            mc.getItemRenderer().renderStatic(
                SEVERED_HEAD_STACK,
                ItemDisplayContext.FIXED,
                light,
                OverlayTexture.NO_OVERLAY,
                pose,
                buffers,
                victim.level(),
                victim.getId()
            );
            pose.popPose();
        } else if (stage == GodCutsceneStage.STAGE_1_DISARM
                || stage == GodCutsceneStage.STAGE_2_SMASH_INTRO
                || stage == GodCutsceneStage.STAGE_2_SMASH_QTE
                || stage == GodCutsceneStage.STAGE_2_STOMACH_KICK
                || stage == GodCutsceneStage.STAGE_3_EXPLODE_INTRO
                || stage == GodCutsceneStage.STAGE_3_EXPLODE_QTE) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            pose.translate(-0.36D, 1.12D, -0.35D);
            pose.mulPose(Axis.XP.rotationDegrees(-35.0F));
            mc.getItemRenderer().renderStatic(
                PLAIN_IRON_AXE,
                ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                light,
                OverlayTexture.NO_OVERLAY,
                pose,
                buffers,
                victim.level(),
                victim.getId()
            );
            pose.popPose();
        } else if (stage == GodCutsceneStage.STAGE_8_CLIMAX_KILL && timer >= 0.62F) {
            // Act III-IV: Player holds the newly forged, glowing God Killer's Cleaver in their right hand!
            ItemStack cleaver = GodTintedAxeHelper.createGodKillerAxe(
                GodCutsceneClientState.primaryColor(),
                GodCutsceneClientState.secondaryColor(),
                "God"
            );
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            pose.translate(-0.42D, 1.05D, -0.38D);
            pose.mulPose(Axis.XP.rotationDegrees(-25.0F));
            pose.scale(1.25F, 1.25F, 1.25F);
            mc.getItemRenderer().renderStatic(
                cleaver,
                ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                light,
                OverlayTexture.NO_OVERLAY,
                pose,
                buffers,
                victim.level(),
                victim.getId()
            );
            pose.popPose();
        }
    }

    /**
     * Film-grade 3D limb & torso animation engine with non-linear easing, anticipation,
     * overlapping action, pivot weight shifts, and continuous breathing secondary motion.
     */
    public static void animateHumanoid(LivingEntity entity, HumanoidModel<?> model, float ageInTicks) {
        // Restore any un-popped snapshot on this shared model instance
        HumanoidSnapshot lingering = ACTIVE_SNAPSHOTS.remove(model);
        if (lingering != null) {
            lingering.restore(model);
        }

        // Always sanitize fields that vanilla HumanoidModel#setupAnim fails to reset (zRot and visible)
        model.head.zRot = 0.0F;
        model.hat.zRot = 0.0F;
        model.body.zRot = 0.0F;
        model.rightLeg.zRot = 0.0F;
        model.leftLeg.zRot = 0.0F;
        model.head.visible = true;
        model.hat.visible = true;
        model.body.visible = true;
        model.rightArm.visible = true;
        model.leftArm.visible = true;
        model.rightLeg.visible = true;
        model.leftLeg.visible = true;
        if (model instanceof PlayerModel<?> pm) {
            pm.hat.visible = true;
            pm.jacket.visible = true;
            pm.rightSleeve.visible = true;
            pm.leftSleeve.visible = true;
            pm.rightPants.visible = true;
            pm.leftPants.visible = true;
        }

        GodCutsceneStage stage = GodCutsceneClientState.stage();
        if (stage == GodCutsceneStage.NONE) {
            if (GodSeveredHeadHelper.isEatingBleedingHead(entity)) {
                ACTIVE_SNAPSHOTS.put(model, HumanoidSnapshot.capture(model));
                float chew = Mth.sin(ageInTicks * 1.85F) * 0.14F;
                model.rightArm.xRot = -1.48F + chew;
                model.rightArm.yRot = -0.28F;
                model.leftArm.xRot = -1.48F - chew;
                model.leftArm.yRot = 0.28F;
                model.head.xRot = 0.22F + chew * 0.85F;
                syncPlayerOverlays(model);
            }
            return;
        }

        int id = entity.getId();
        boolean isGod = (id == GodCutsceneClientState.godEntityId());
        boolean isTarget = (id == GodCutsceneClientState.targetEntityId());
        if (!isGod && !isTarget) {
            return;
        }

        // Snapshot vanilla's post-setupAnim state so it can be restored in onRenderLivingPost
        ACTIVE_SNAPSHOTS.put(model, HumanoidSnapshot.capture(model));
        resetModelDefaults(model);

        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float time = GodCutsceneClientState.stageTicks() + partialTick;

        if (stage == GodCutsceneStage.LUNGE) {
            if (isGod) {
                float swimPhase = time * 0.65F;
                model.body.xRot = 0.18F;
                model.rightArm.xRot = -2.2F + Mth.cos(swimPhase) * 0.85F;
                model.rightArm.yRot = -0.35F + Mth.sin(swimPhase) * 0.45F;
                model.rightArm.zRot = 0.25F;
                model.leftArm.xRot = -2.2F + Mth.cos(swimPhase) * 0.85F;
                model.leftArm.yRot = 0.35F - Mth.sin(swimPhase) * 0.45F;
                model.leftArm.zRot = -0.25F;
                model.rightLeg.xRot = Mth.sin(swimPhase * 1.3F) * 0.48F;
                model.leftLeg.xRot = -Mth.sin(swimPhase * 1.3F) * 0.48F;
                model.head.xRot = -0.65F;
                syncPlayerOverlays(model);
            }
            return;
        }

        float p = GodCutsceneClientState.getStageProgress(partialTick);
        float timer = GodCutsceneClientState.getTimerFraction(partialTick);

        if (isGod) {
            animateGodLimbs(model, stage, p, timer, time);
        } else {
            animateVictimLimbs(model, stage, p, timer, time);
        }

        // Layer subtle organic breathing, shoulder rise/fall, and head micro-adjustments on top
        applyBreathingAndSecondaryMotion(model, stage, isGod, time);
        // Couple shoulder pivots to torso rotation (body.yRot, body.xRot) so arms stay naturally connected to the torso
        coupleShouldersToTorso(model);
        syncPlayerOverlays(model);
    }

    private static void resetModelDefaults(HumanoidModel<?> m) {
        m.head.visible = true;
        m.hat.visible = true;
        m.body.visible = true;
        m.rightArm.visible = true;
        m.leftArm.visible = true;
        m.rightLeg.visible = true;
        m.leftLeg.visible = true;

        m.head.setPos(0.0F, 0.0F, 0.0F);
        m.head.setRotation(0.0F, 0.0F, 0.0F);
        m.hat.setPos(0.0F, 0.0F, 0.0F);
        m.hat.setRotation(0.0F, 0.0F, 0.0F);
        m.body.setPos(0.0F, 0.0F, 0.0F);
        m.body.setRotation(0.0F, 0.0F, 0.0F);
        m.rightArm.setPos(-5.0F, 2.0F, 0.0F);
        m.rightArm.setRotation(0.0F, 0.0F, 0.0F);
        m.leftArm.setPos(5.0F, 2.0F, 0.0F);
        m.leftArm.setRotation(0.0F, 0.0F, 0.0F);
        m.rightLeg.setPos(-1.9F, 12.0F, 0.0F);
        m.rightLeg.setRotation(0.0F, 0.0F, 0.0F);
        m.leftLeg.setPos(1.9F, 12.0F, 0.0F);
        m.leftLeg.setRotation(0.0F, 0.0F, 0.0F);
    }

    private static void applyBreathingAndSecondaryMotion(
        HumanoidModel<?> m,
        GodCutsceneStage stage,
        boolean isGod,
        float time
    ) {
        boolean heavyBreathing = (!isGod && stage.isQteActive())
            || (isGod && (stage == GodCutsceneStage.STAGE_2_STOMACH_KICK
                || stage == GodCutsceneStage.STAGE_3_EXPLODE_INTRO
                || stage == GodCutsceneStage.STAGE_3_DEATH_BODY_EXPLODE
                || stage == GodCutsceneStage.STAGE_4_DECISION_QTE));

        float rate = heavyBreathing ? 0.26F : 0.14F;
        float depth = heavyBreathing ? 0.55F : 0.25F;
        float breath = Mth.sin(time * rate);
        float micro = Mth.cos(time * 0.09F);

        m.body.y += -breath * depth;
        m.head.y += -breath * (depth * 0.85F);
        m.rightArm.y += -breath * depth;
        m.leftArm.y += -breath * depth;

        m.rightArm.zRot += 0.045F + breath * 0.035F;
        m.leftArm.zRot += -0.045F - breath * 0.035F;
        m.head.zRot += micro * 0.025F;
        m.body.zRot += Mth.sin(time * 0.07F) * 0.018F;
    }

    private static void coupleShouldersToTorso(HumanoidModel<?> m) {
        if (Math.abs(m.body.yRot) > 1.0E-4F || Math.abs(m.body.xRot) > 1.0E-4F) {
            float cosY = Mth.cos(m.body.yRot);
            float sinY = Mth.sin(m.body.yRot);
            m.rightArm.x = -cosY * 5.0F;
            m.rightArm.z = sinY * 5.0F;
            m.leftArm.x = cosY * 5.0F;
            m.leftArm.z = -sinY * 5.0F;
        }
    }

    private static void animateGodLimbs(
        HumanoidModel<?> m,
        GodCutsceneStage stage,
        float p,
        float timer,
        float time
    ) {
        // Overlapping action phase offsets (torso leads, shoulders follow, arms & head lag slightly)
        float pTorso = GodCutsceneStage.easeInOutCubic(p);
        float pArm = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.clamp01(p - 0.08F));
        float pHead = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.clamp01(p - 0.12F));

        switch (stage) {
            case STAGE_0_GRAB_QTE -> {
                // Predatory forward weight shift with right shoulder driving into the chest grab
                float strike = GodCutsceneStage.easeOutBack(p, 1.35F);
                m.body.xRot = 0.22F * strike;
                m.body.yRot = -0.28F * strike;
                m.rightArm.xRot = -1.58F + Mth.sin(time * 0.45F) * 0.08F;
                m.rightArm.yRot = -0.18F;
                m.leftArm.xRot = -0.65F;
                m.leftArm.yRot = -0.35F;
                m.rightLeg.xRot = -0.28F;
                m.rightLeg.z = -1.8F;
                m.leftLeg.xRot = 0.34F;
                m.leftLeg.z = 1.8F;
                m.head.xRot = 0.16F;
                m.head.yRot = 0.14F;
            }
            case DOMAIN_EXPANSION -> {
                // Deliberate, godlike lift: left hand raises victim by the neck while right arm sweeps skyward
                m.body.xRot = Mth.lerp(pTorso, 0.15F, -0.12F);
                m.body.yRot = Mth.lerp(pTorso, 0.22F, -0.18F);
                m.leftArm.xRot = Mth.lerp(pArm, -1.45F, -1.92F);
                m.leftArm.yRot = 0.18F;
                m.rightArm.xRot = Mth.lerp(pArm, -0.65F, -2.65F);
                m.rightArm.zRot = Mth.lerp(pArm, 0.15F, 0.48F);
                m.head.xRot = Mth.lerp(pHead, 0.12F, -0.26F);
            }
            case STAGE_1_AXE_INTRO -> {
                // Anticipation reach: torso twists right as right arm reaches deep into the void to draw the axe
                m.body.yRot = Mth.lerp(pTorso, -0.12F, 0.46F);
                m.leftArm.xRot = -1.82F;
                m.leftArm.yRot = 0.22F;
                m.rightArm.xRot = Mth.lerp(pArm, -1.25F, -2.18F);
                m.rightArm.yRot = Mth.lerp(pArm, -0.95F, -0.52F);
                m.rightArm.zRot = 0.48F;
                m.head.yRot = Mth.lerp(pHead, -0.35F, 0.18F);
            }
            case STAGE_1_AXE_QTE -> {
                // Tense slow-motion cleave closing in on the victim's neck
                m.body.yRot = Mth.lerp(pTorso, 0.46F, -0.25F);
                m.leftArm.xRot = -1.82F;
                m.rightArm.xRot = Mth.lerp(pArm, -2.18F, -1.35F);
                m.rightArm.yRot = Mth.lerp(pArm, -0.52F, 0.22F);
                m.head.xRot = 0.16F;
            }
            case STAGE_1_DEATH_DECAPITATION -> {
                // 4-Act Cinematic Decapitation (140 ticks):
                if (timer < 0.19F) {
                    // Act I: Deep anticipation wind-up in silence
                    float w = GodCutsceneStage.easeInOutCubic(timer / 0.19F);
                    m.body.yRot = Mth.lerp(w, 0.25F, 0.62F);
                    m.body.xRot = Mth.lerp(w, 0.05F, -0.12F);
                    m.leftArm.xRot = -1.82F;
                    m.rightArm.xRot = Mth.lerp(w, -1.65F, -2.25F);
                    m.rightArm.yRot = Mth.lerp(w, -0.35F, -0.88F);
                    m.head.yRot = -0.28F * w;
                } else if (timer < 0.45F) {
                    // Act II: Explosive horizontal cleave + follow-through overshoot & damped recoil
                    float cleave = GodCutsceneStage.easeOutBack(GodCutsceneStage.subPhase(timer, 0.19F, 0.34F), 1.55F);
                    float recoil = GodCutsceneStage.dampedSpring((timer - 0.22F) * 8.0F, 14.0F, 3.5F) * 0.12F;
                    m.body.yRot = Mth.lerp(cleave, 0.62F, -0.58F) + recoil;
                    m.body.xRot = Mth.lerp(cleave, -0.12F, 0.24F);
                    m.rightArm.xRot = Mth.lerp(cleave, -2.25F, -1.05F);
                    m.rightArm.yRot = Mth.lerp(cleave, -0.88F, 0.85F) + recoil;
                    m.leftArm.xRot = Mth.lerp(cleave, -1.82F, -0.45F);
                    m.rightLeg.xRot = -0.25F;
                    m.leftLeg.xRot = 0.28F;
                } else if (timer < 0.74F) {
                    // Act III: Stillness as God watches the headless body collapse onto the desert sand
                    float settle = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(timer, 0.45F, 0.74F));
                    m.body.yRot = Mth.lerp(settle, -0.58F, -0.18F);
                    m.body.xRot = Mth.lerp(settle, 0.24F, 0.08F);
                    m.rightArm.xRot = Mth.lerp(settle, -1.05F, -0.42F);
                    m.rightArm.yRot = Mth.lerp(settle, 0.85F, 0.25F);
                    m.leftArm.xRot = -0.22F;
                    m.head.xRot = Mth.lerp(settle, 0.18F, 0.36F);
                } else {
                    // Act IV: Lowers axe and snaps wrist to flick blood off the blade
                    float flickP = GodCutsceneStage.subPhase(timer, 0.74F, 0.92F);
                    float snap = GodCutsceneStage.anticipationStrike(flickP);
                    m.body.yRot = Mth.lerp(snap, -0.18F, 0.15F);
                    m.rightArm.xRot = Mth.lerp(snap, -0.42F, -0.18F);
                    m.rightArm.zRot = 0.15F + snap * 0.38F;
                    m.head.xRot = 0.22F;
                }
            }
            case STAGE_1_DISARM -> {
                float recoil = GodCutsceneStage.easeOutBack(p, 1.4F);
                m.body.yRot = -0.48F * recoil;
                m.body.xRot = -0.16F * recoil;
                m.rightArm.xRot = -0.95F;
                m.rightArm.yRot = -0.98F * recoil;
                m.leftArm.xRot = -0.65F;
                m.head.xRot = -0.22F;
                m.head.yRot = 0.28F * recoil;
            }
            case STAGE_2_SMASH_INTRO, STAGE_2_SMASH_QTE -> {
                float closeIn = (stage == GodCutsceneStage.STAGE_2_SMASH_INTRO)
                    ? (GodCutsceneStage.anticipationStrike(p) * 0.42F)
                    : (0.42F + pTorso * 0.58F);
                m.body.xRot = 0.18F * closeIn;
                m.rightArm.xRot = -1.62F;
                m.leftArm.xRot = -1.62F;
                m.rightArm.yRot = Mth.lerp(closeIn, -1.05F, -0.20F);
                m.leftArm.yRot = Mth.lerp(closeIn, 1.05F, 0.20F);
                m.head.xRot = 0.26F;
            }
            case STAGE_2_DEATH_HEAD_CRUSH -> {
                // 4-Act Omni-Man Head Crush (150 ticks):
                if (timer < 0.30F) {
                    // Act I: Visceral two-handed grip & shaking shoulder pressure as God leans full weight inward
                    float press = GodCutsceneStage.easeInQuart(timer / 0.30F);
                    float strain = Mth.sin(time * 2.8F) * (0.03F + press * 0.08F);
                    m.body.xRot = Mth.lerp(press, 0.14F, 0.32F);
                    m.rightArm.xRot = -1.62F + strain;
                    m.leftArm.xRot = -1.62F - strain;
                    m.rightArm.yRot = Mth.lerp(press, -0.24F, -0.14F);
                    m.leftArm.yRot = Mth.lerp(press, 0.24F, 0.14F);
                    m.head.xRot = Mth.lerp(press, 0.22F, 0.38F);
                } else if (timer < 0.50F) {
                    // Act II: Catastrophic clap! Hands slam together with damped spring shockwave
                    float shock = GodCutsceneStage.dampedSpring((timer - 0.30F) * 10.0F, 18.0F, 3.5F) * 0.15F;
                    m.body.xRot = 0.36F + shock;
                    m.rightArm.xRot = -1.58F;
                    m.leftArm.xRot = -1.58F;
                    m.rightArm.yRot = -0.03F + shock;
                    m.leftArm.yRot = 0.03F - shock;
                    m.head.xRot = 0.42F;
                } else if (timer < 0.72F) {
                    // Act III: Slowly parts blood-stained hands and watches the corpse drop to the desert sand
                    float openP = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(timer, 0.50F, 0.72F));
                    m.body.xRot = Mth.lerp(openP, 0.36F, 0.12F);
                    m.rightArm.xRot = Mth.lerp(openP, -1.58F, -0.55F);
                    m.leftArm.xRot = Mth.lerp(openP, -1.58F, -0.55F);
                    m.rightArm.yRot = Mth.lerp(openP, -0.03F, -0.45F);
                    m.leftArm.yRot = Mth.lerp(openP, 0.03F, 0.45F);
                    m.head.xRot = Mth.lerp(openP, 0.42F, 0.52F);
                } else {
                    // Act IV: Steps right boot onto the fallen corpse, leans forearm on knee in cold mockery
                    float stepP = GodCutsceneStage.easeOutBack(GodCutsceneStage.subPhase(timer, 0.72F, 0.88F), 1.2F);
                    m.body.xRot = Mth.lerp(stepP, 0.12F, 0.34F);
                    m.rightLeg.xRot = Mth.lerp(stepP, 0.0F, -0.68F);
                    m.rightLeg.y = Mth.lerp(stepP, 12.0F, 9.2F);
                    m.rightLeg.z = Mth.lerp(stepP, 0.0F, -2.4F);
                    m.rightArm.xRot = Mth.lerp(stepP, -0.55F, -0.95F);
                    m.rightArm.yRot = Mth.lerp(stepP, -0.45F, 0.18F);
                    m.leftArm.xRot = 0.15F;
                    m.head.xRot = 0.55F;
                }
            }
            case STAGE_2_STOMACH_KICK -> {
                float hit = GodCutsceneStage.easeOutBack(GodCutsceneStage.subPhase(p, 0.15F, 0.75F), 1.3F);
                m.body.xRot = 0.42F * hit;
                m.rightArm.xRot = -0.82F * hit;
                m.rightArm.yRot = 0.42F * hit;
                m.leftArm.xRot = -0.82F * hit;
                m.leftArm.yRot = -0.42F * hit;
                m.rightLeg.xRot = 0.25F * hit;
                m.leftLeg.xRot = -0.22F * hit;
                m.head.xRot = 0.54F * hit;
            }
            case STAGE_3_EXPLODE_INTRO, STAGE_3_EXPLODE_QTE -> {
                // Slow, deliberate raise of the right arm while head lowers ominously
                float raise = (stage == GodCutsceneStage.STAGE_3_EXPLODE_INTRO) ? pTorso : 1.0F;
                m.body.xRot = Mth.lerp(raise, 0.25F, 0.08F);
                m.body.yRot = -0.18F * raise;
                m.rightArm.xRot = Mth.lerp(raise, -0.45F, -1.62F);
                m.rightArm.yRot = -0.08F;
                m.leftArm.xRot = 0.15F;
                m.leftArm.zRot = -0.14F;
                m.head.xRot = Mth.lerp(raise, 0.22F, 0.46F);
            }
            case STAGE_3_DEATH_BODY_EXPLODE -> {
                // 4-Act Telekinetic Body Detonation, Blood Face-Wipe & Exhausted Sigh (155 ticks):
                if (timer < 0.27F) {
                    // Act I: Telekinetic compression lift — hand rises and vibrates with condensing power
                    float lift = GodCutsceneStage.easeInOutCubic(timer / 0.27F);
                    float vib = Mth.sin(time * 2.5F) * 0.05F * lift;
                    m.body.yRot = -0.18F;
                    m.rightArm.xRot = Mth.lerp(lift, -1.62F, -1.85F) + vib;
                    m.head.xRot = Mth.lerp(lift, 0.46F, 0.22F);
                } else if (timer < 0.48F) {
                    // Act II: Fist clench detonation snap as blood splashes across God's face
                    float snap = GodCutsceneStage.easeOutBack(GodCutsceneStage.subPhase(timer, 0.27F, 0.38F), 1.6F);
                    m.body.xRot = 0.14F * snap;
                    m.rightArm.xRot = Mth.lerp(snap, -1.85F, -1.35F);
                    m.rightArm.yRot = 0.22F * snap;
                    m.head.xRot = 0.18F;
                    m.head.yRot = 0.15F * snap;
                } else if (timer < 0.76F) {
                    // Act III: Raises right forearm to brow, wipes blood across face, and flicks it onto the sand
                    float actP = GodCutsceneStage.subPhase(timer, 0.48F, 0.76F);
                    if (actP < 0.68F) {
                        float wipe = GodCutsceneStage.easeInOutCubic(actP / 0.68F);
                        m.rightArm.xRot = -1.98F;
                        m.rightArm.yRot = Mth.lerp(wipe, -0.42F, 0.48F);
                        m.head.xRot = 0.24F;
                        m.head.yRot = Mth.lerp(wipe, 0.15F, -0.25F);
                    } else {
                        float flick = GodCutsceneStage.easeOutBack((actP - 0.68F) / 0.32F, 1.4F);
                        m.rightArm.xRot = Mth.lerp(flick, -1.98F, -0.45F);
                        m.rightArm.yRot = Mth.lerp(flick, 0.48F, -0.35F);
                        m.rightArm.zRot = 0.45F * flick;
                        m.head.xRot = 0.28F;
                    }
                } else {
                    // Act IV: Deep inhale [0.76..0.85] followed by long, weary sigh and shoulder slump [0.85..1.00]
                    float actP = GodCutsceneStage.subPhase(timer, 0.76F, 1.0F);
                    if (actP < 0.38F) {
                        float inhale = GodCutsceneStage.easeInOutCubic(actP / 0.38F);
                        m.body.y = -0.75F * inhale;
                        m.body.xRot = Mth.lerp(inhale, 0.12F, -0.06F);
                        m.head.xRot = Mth.lerp(inhale, 0.28F, 0.05F);
                        m.rightArm.xRot = -0.15F;
                    } else {
                        float exhale = GodCutsceneStage.easeOutQuint((actP - 0.38F) / 0.62F);
                        m.body.y = Mth.lerp(exhale, -0.75F, 0.55F);
                        m.body.xRot = Mth.lerp(exhale, -0.06F, 0.34F);
                        m.head.xRot = Mth.lerp(exhale, 0.05F, 0.58F);
                        m.rightArm.xRot = Mth.lerp(exhale, -0.15F, 0.22F);
                        m.leftArm.xRot = Mth.lerp(exhale, 0.0F, 0.22F);
                    }
                }
            }
            case STAGE_3_AXE_THROW, STAGE_4_DECISION_QTE -> {
                m.body.xRot = -0.16F;
                m.head.xRot = -0.38F;
                m.rightArm.xRot = -0.95F;
                m.rightArm.yRot = -0.35F;
                m.leftArm.xRot = -0.95F;
                m.leftArm.yRot = 0.35F;
            }
            case STAGE_4_FLEE_CLEAN, STAGE_4_FLEE_LATE_THROW -> {
                m.rightArm.xRot = -1.25F + Mth.sin(p * 10.0F) * 0.18F;
                m.rightArm.yRot = 0.22F;
                m.leftArm.xRot = -1.25F - Mth.sin(p * 10.0F) * 0.18F;
                m.leftArm.yRot = -0.22F;
                m.head.xRot = 0.28F;
            }
            case STAGE_5_FINISH_LEAP, STAGE_5_DEEPEN_1, STAGE_6_DEEPEN_2, STAGE_7_DEEPEN_3 -> {
                float struggle = Mth.sin(time * 0.9F) * 0.14F;
                m.rightArm.xRot = -1.35F + struggle;
                m.rightArm.yRot = 0.25F;
                m.leftArm.xRot = -1.35F - struggle;
                m.leftArm.yRot = -0.25F;
                m.head.xRot = -0.32F + struggle * 0.5F;
            }
            case STAGE_8_CLIMAX_KILL -> {
                if (timer < 0.45F) {
                    // Act I-II: Final arch of agony as the divine core shatters
                    float arch = Mth.sin(GodCutsceneStage.subPhase(timer, 0.0F, 0.45F) * (float) Math.PI);
                    m.body.xRot = -0.28F * arch;
                    m.head.xRot = -0.55F * arch;
                    m.rightArm.xRot = -0.85F * arch;
                    m.rightArm.zRot = 0.65F;
                    m.leftArm.xRot = -0.85F * arch;
                    m.leftArm.zRot = -0.65F;
                } else {
                    // Act III-IV: God goes completely limp on the desert sand
                    float limp = GodCutsceneStage.easeOutQuint(GodCutsceneStage.subPhase(timer, 0.45F, 0.72F));
                    m.head.xRot = 0.35F * limp;
                    m.head.yRot = 0.42F * limp;
                    m.rightArm.xRot = 0.15F * limp;
                    m.rightArm.zRot = Mth.lerp(limp, 0.65F, 0.85F);
                    m.leftArm.xRot = 0.15F * limp;
                    m.leftArm.zRot = Mth.lerp(limp, -0.65F, -0.85F);
                }
            }
            default -> { }
        }
    }

    private static void animateVictimLimbs(
        HumanoidModel<?> m,
        GodCutsceneStage stage,
        float p,
        float timer,
        float time
    ) {
        switch (stage) {
            case STAGE_0_GRAB_QTE -> {
                float mash = Mth.sin(time * 1.4F) * 0.18F;
                m.body.xRot = -0.14F;
                m.rightArm.xRot = -1.35F + mash;
                m.rightArm.yRot = 0.28F;
                m.leftArm.xRot = -1.35F - mash;
                m.leftArm.yRot = -0.28F;
                m.rightLeg.xRot = 0.22F;
                m.leftLeg.xRot = -0.18F;
            }
            case DOMAIN_EXPANSION, STAGE_1_AXE_INTRO, STAGE_1_AXE_QTE -> {
                float kick = Mth.sin(time * 0.85F) * 0.38F;
                m.body.xRot = 0.12F;
                m.rightArm.xRot = -1.78F;
                m.rightArm.yRot = 0.32F;
                m.leftArm.xRot = -1.78F;
                m.leftArm.yRot = -0.32F;
                m.rightLeg.xRot = kick;
                m.leftLeg.xRot = -kick;
                m.head.xRot = -0.28F;
            }
            case STAGE_1_DEATH_DECAPITATION -> {
                if (timer < 0.19F) {
                    // Act I: Struggling weakly while suspended by neck
                    float kick = Mth.sin(time * 0.65F) * 0.22F;
                    m.rightArm.xRot = -1.68F;
                    m.leftArm.xRot = -1.68F;
                    m.rightLeg.xRot = kick;
                    m.leftLeg.xRot = -kick;
                } else {
                    // Act II-IV: Head severed; knees buckle and arms go limp
                    m.head.visible = false;
                    m.hat.visible = false;
                    float fall = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(timer, 0.19F, 0.65F));
                    m.body.xRot = 0.32F * (1.0F - fall);
                    m.rightArm.xRot = Mth.lerp(fall, -1.2F, 0.55F);
                    m.leftArm.xRot = Mth.lerp(fall, -1.2F, 0.42F);
                    m.rightLeg.xRot = Mth.lerp(fall, 0.65F, 0.15F);
                    m.leftLeg.xRot = Mth.lerp(fall, 0.55F, -0.12F);
                }
            }
            case STAGE_1_DISARM -> {
                float snatch = GodCutsceneStage.anticipationStrike(p);
                m.body.yRot = 0.38F * snatch;
                m.rightArm.xRot = Mth.lerp(snatch, -1.75F, -0.92F);
                m.rightArm.yRot = Mth.lerp(snatch, -0.35F, 0.48F);
                m.leftArm.xRot = -1.15F;
            }
            case STAGE_2_SMASH_INTRO, STAGE_2_SMASH_QTE -> {
                float strain = Mth.sin(time * 1.5F) * 0.14F;
                m.body.xRot = -0.12F;
                m.rightArm.xRot = -1.85F + strain;
                m.rightArm.zRot = 0.35F;
                m.leftArm.xRot = -1.85F - strain;
                m.leftArm.zRot = -0.35F;
            }
            case STAGE_2_DEATH_HEAD_CRUSH -> {
                if (timer < 0.30F) {
                    // Act I: Frantically clawing at God's wrists as skull is compressed
                    float panic = Mth.sin(time * 2.8F) * 0.22F;
                    m.rightArm.xRot = -1.85F + panic;
                    m.leftArm.xRot = -1.85F - panic;
                    m.rightLeg.xRot = panic * 0.8F;
                    m.leftLeg.xRot = -panic * 0.8F;
                } else {
                    // Act II-IV: Head obliterated; body slumps to knees then flat on desert floor
                    m.head.visible = false;
                    m.hat.visible = false;
                    float slump = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(timer, 0.30F, 0.65F));
                    m.rightArm.xRot = Mth.lerp(slump, -1.2F, 0.25F);
                    m.leftArm.xRot = Mth.lerp(slump, -1.2F, 0.25F);
                    m.rightLeg.xRot = Mth.lerp(slump, 0.75F, 0.08F);
                    m.leftLeg.xRot = Mth.lerp(slump, 0.75F, -0.08F);
                }
            }
            case STAGE_2_STOMACH_KICK -> {
                // Anticipation crouch -> explosive double-leg stomach kick -> smooth landing
                float kickArc = Mth.sin(GodCutsceneStage.easeInOutCubic(Math.min(1.0F, p * 1.25F)) * (float) Math.PI);
                m.body.xRot = -0.35F * kickArc;
                m.rightLeg.xRot = -1.62F * kickArc;
                m.leftLeg.xRot = -1.48F * kickArc;
                m.rightArm.xRot = 0.52F * kickArc;
                m.leftArm.xRot = 0.52F * kickArc;
            }
            case STAGE_3_EXPLODE_INTRO, STAGE_3_EXPLODE_QTE -> {
                float tremor = Mth.sin(time * 2.4F) * (0.08F + timer * 0.25F);
                m.rightArm.xRot = -1.15F + tremor;
                m.leftArm.xRot = -0.95F - tremor;
                m.head.yRot = tremor;
            }
            case STAGE_3_DEATH_BODY_EXPLODE -> {
                if (timer < 0.27F) {
                    // Act I: Lifted into the air in telekinetic agony before exploding
                    float lift = GodCutsceneStage.easeInOutCubic(timer / 0.27F);
                    float convulse = Mth.sin(time * 3.5F) * 0.18F * lift;
                    m.head.xRot = -0.58F * lift + convulse;
                    m.rightArm.xRot = 0.45F * lift + convulse;
                    m.rightArm.zRot = 0.75F * lift;
                    m.leftArm.xRot = 0.45F * lift - convulse;
                    m.leftArm.zRot = -0.75F * lift;
                    m.rightLeg.xRot = 0.35F * lift;
                    m.leftLeg.xRot = 0.35F * lift;
                } else {
                    // Act II-IV: Entire body vaporized into arterial spray!
                    m.head.visible = false;
                    m.hat.visible = false;
                    m.body.visible = false;
                    m.rightArm.visible = false;
                    m.leftArm.visible = false;
                    m.rightLeg.visible = false;
                    m.leftLeg.visible = false;
                }
            }
            case STAGE_3_AXE_THROW -> {
                // Full-body wind-up & high-velocity overhead axe hurl
                float throwT = GodCutsceneStage.anticipationStrike(Math.min(1.0F, timer * 2.2F));
                m.body.yRot = Mth.lerp(throwT, 0.48F, -0.42F);
                m.body.xRot = Mth.lerp(throwT, -0.22F, 0.28F);
                m.rightArm.xRot = Mth.lerp(throwT, -2.55F, -0.35F);
                m.leftArm.xRot = -0.35F;
            }
            case STAGE_4_DECISION_QTE -> {
                m.rightLeg.xRot = -1.38F;
                m.rightLeg.yRot = 0.18F;
                m.leftLeg.xRot = -1.38F;
                m.leftLeg.yRot = -0.18F;
                m.rightArm.xRot = 0.52F;
                m.leftArm.xRot = 0.52F;
            }
            case STAGE_5_FINISH_LEAP, STAGE_5_DEEPEN_1, STAGE_6_DEEPEN_2, STAGE_7_DEEPEN_3 -> {
                float merge = stage.axeMergeProgress(GodCutsceneClientState.qteProgress());
                m.body.xRot = 0.25F + merge * 0.22F;
                m.rightLeg.xRot = -0.28F;
                m.rightLeg.yRot = 0.0F;
                m.leftLeg.xRot = -1.28F;
                m.leftLeg.zRot = -0.26F;
                m.rightArm.xRot = -0.75F - merge * 0.35F;
                m.rightArm.zRot = 0.35F;
                m.leftArm.xRot = -0.75F - merge * 0.35F;
                m.leftArm.zRot = -0.35F;
                m.head.xRot = 0.55F;
            }
            case STAGE_8_CLIMAX_KILL -> {
                if (timer < 0.55F) {
                    // Act I-II: Driving full body weight down on the axe through the God's core
                    m.body.xRot = 0.48F;
                    m.rightLeg.xRot = -0.28F;
                    m.leftLeg.xRot = -1.28F;
                    m.leftLeg.zRot = -0.26F;
                    m.rightArm.xRot = -1.15F;
                    m.leftArm.xRot = -1.15F;
                    m.head.xRot = 0.55F;
                } else if (timer < 0.82F) {
                    // Act III: Grips the glowing Cleaver handle with both hands and wrenches it free with a heavy backward heave
                    float wrench = GodCutsceneStage.anticipationStrike(GodCutsceneStage.subPhase(timer, 0.55F, 0.80F));
                    m.body.xRot = Mth.lerp(wrench, 0.58F, -0.18F);
                    m.rightArm.xRot = Mth.lerp(wrench, -1.55F, -0.65F);
                    m.leftArm.xRot = Mth.lerp(wrench, -1.55F, -0.35F);
                    m.rightLeg.xRot = Mth.lerp(wrench, -0.35F, 0.15F);
                    m.leftLeg.xRot = Mth.lerp(wrench, -0.85F, -0.15F);
                } else {
                    // Act IV: Standing tall in silhouette against the sunset, holding the God Killer's Cleaver at side
                    float hero = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(timer, 0.82F, 1.0F));
                    m.body.xRot = Mth.lerp(hero, -0.18F, 0.04F);
                    m.body.yRot = -0.18F * hero;
                    m.rightArm.xRot = Mth.lerp(hero, -0.65F, -0.28F);
                    m.rightArm.zRot = 0.18F;
                    m.leftArm.xRot = 0.08F;
                    m.head.xRot = 0.12F;
                }
            }
            default -> { }
        }
    }

    private static void syncPlayerOverlays(HumanoidModel<?> model) {
        if (model instanceof PlayerModel<?> pm) {
            pm.hat.copyFrom(pm.head);
            pm.jacket.copyFrom(pm.body);
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
            pm.rightPants.copyFrom(pm.rightLeg);
            pm.leftPants.copyFrom(pm.leftLeg);
            pm.hat.visible = pm.head.visible;
            pm.jacket.visible = pm.body.visible;
            pm.rightSleeve.visible = pm.rightArm.visible;
            pm.leftSleeve.visible = pm.leftArm.visible;
            pm.rightPants.visible = pm.rightLeg.visible;
            pm.leftPants.visible = pm.leftLeg.visible;
        }
    }

    /**
     * Renders the 2D camera-lens blood splatter droplets, depth-of-field vignette,
     * Stage 8 Climax Impact Frame, widescreen letterbox bars, and interactive QTE prompts.
     */
    public static void renderHud(GuiGraphics graphics, DeltaTracker deltaTracker) {
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        GodDomainEnvironmentRenderer.renderLensBloodSplatter(graphics, width, height);

        if (!GodCutsceneClientState.isCutsceneActive() || !GodCutsceneClientState.isLocalPlayerParticipant()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
        GodCutsceneStage stage = GodCutsceneClientState.stage();
        float timer = GodCutsceneClientState.getTimerFraction(partialTick);

        // 2. Stage 8 Climax Impact Frame + Tinnitus Flash
        if (stage == GodCutsceneStage.STAGE_8_CLIMAX_KILL) {
            renderClimaxImpactFrame(graphics, width, height, GodCutsceneClientState.stageTicks(), partialTick);
        }

        // 3. Atmospheric Depth-of-Field & Escalating Vignette
        if (stage == GodCutsceneStage.STAGE_3_EXPLODE_QTE || stage == GodCutsceneStage.STAGE_3_EXPLODE_INTRO) {
            float intensity = (stage == GodCutsceneStage.STAGE_3_EXPLODE_QTE) ? (0.25F + timer * 0.75F) : (timer * 0.25F);
            renderEscalatingVignette(graphics, width, height, intensity, 0x990000);
        } else if (stage.isDeepenShiftStage()) {
            float merge = stage.axeMergeProgress(GodCutsceneClientState.qteProgress());
            int grad = GodColorUtil.movingGradientRgb(
                GodCutsceneClientState.primaryColor(),
                GodCutsceneClientState.secondaryColor(),
                0,
                System.currentTimeMillis()
            ) & 0xFFFFFF;
            renderEscalatingVignette(graphics, width, height, 0.22F + merge * 0.55F, grad);
        } else if (stage.isInVoidDomain()) {
            // Subtle cinematic depth-of-field sunset vignette around frame edges
            int sunsetEdge = GodColorUtil.lerpRgb(GodCutsceneClientState.primaryColor(), 0xFF0A0508, 0.75F) & 0xFFFFFF;
            renderEscalatingVignette(graphics, width, height, 0.22F, sunsetEdge);
        }

        // 4. Cinematic widescreen letterbox bars
        int barHeight = Math.max(20, height / 10);
        graphics.fill(0, 0, width, barHeight, 0xE6050408);
        graphics.fill(0, height - barHeight, width, height, 0xE6050408);

        int gradColor = GodColorUtil.movingGradientRgb(
            GodCutsceneClientState.primaryColor(),
            GodCutsceneClientState.secondaryColor(),
            0,
            System.currentTimeMillis()
        );
        graphics.fill(0, barHeight - 1, width, barHeight, gradColor);
        graphics.fill(0, height - barHeight, width, height - barHeight + 1, gradColor);

        // 5. Husk / Debug hotkey banner at the top letterbox bar
        Font font = mc.font;
        if (GodCutsceneClientState.isTargetMobDebug()) {
            String debugText = "[HUSK DEBUG] Press [1] Instant-Pass QTE  |  Press [2] Instant-Fail QTE";
            graphics.drawCenteredString(font, debugText, width / 2, (barHeight - 8) / 2, 0xFFFFD84D);
        }

        // 6. Interactive QTE Prompts & Progress Bars
        if (stage.isQteActive()) {
            renderQteOverlay(graphics, font, width, height, barHeight, stage, timer, gradColor);
        } else {
            String subtitle = stageSubtitle(stage);
            if (!subtitle.isEmpty()) {
                graphics.drawCenteredString(font, subtitle, width / 2, height - barHeight - 18, gradColor);
            }
        }
    }

    private static void renderClimaxImpactFrame(
        GuiGraphics graphics,
        int width,
        int height,
        int ticks,
        float partialTick
    ) {
        float t = ticks + partialTick;
        if (t < 3.0F) {
            graphics.fill(0, 0, width, height, 0xFF000000);
            int cx = width / 2;
            int cy = height / 2;
            graphics.fill(0, cy - 18, width, cy + 18, 0xFFFFFFFF);
            graphics.fill(cx - 24, 0, cx + 24, height, 0xFFFFFFFF);
        } else if (t < 7.0F) {
            graphics.fill(0, 0, width, height, 0xFFFFFFFF);
            int cx = width / 2;
            int cy = height / 2;
            graphics.fill(0, cy - 8, width, cy + 8, 0xFF000000);
            graphics.fill(cx - 10, 0, cx + 10, height, 0xFF000000);
        } else if (t < 34.0F) {
            float fade = 1.0F - ((t - 7.0F) / 27.0F);
            int alpha = Mth.clamp(Math.round(fade * fade * 230.0F), 0, 230);
            int rgb = GodColorUtil.lerpRgb(
                GodCutsceneClientState.primaryColor(),
                GodCutsceneClientState.secondaryColor(),
                0.5F
            ) & 0xFFFFFF;
            graphics.fill(0, 0, width, height, (alpha << 24) | rgb);
        }
    }

    private static void renderEscalatingVignette(
        GuiGraphics graphics,
        int width,
        int height,
        float intensity,
        int rgbColor
    ) {
        int border = Math.max(16, Math.round(Math.min(width, height) * (0.08F + intensity * 0.22F)));
        int outerAlpha = Mth.clamp(Math.round(intensity * 215.0F), 0, 225);
        int innerAlpha = outerAlpha / 2;
        int outerArgb = (outerAlpha << 24) | (rgbColor & 0xFFFFFF);
        int innerArgb = (innerAlpha << 24) | (rgbColor & 0xFFFFFF);

        graphics.fillGradient(0, 0, width, border, outerArgb, 0x00000000);
        graphics.fillGradient(0, height - border, width, height, 0x00000000, outerArgb);
        graphics.fill(0, 0, border / 2, height, innerArgb);
        graphics.fill(width - border / 2, 0, width, height, innerArgb);
    }

    private static void renderQteOverlay(
        GuiGraphics graphics,
        Font font,
        int width,
        int height,
        int barHeight,
        GodCutsceneStage stage,
        float timerFraction,
        int gradColor
    ) {
        int centerX = width / 2;
        int baseY = height - barHeight - 54;

        String title;
        String keyHint;
        switch (stage) {
            case STAGE_0_GRAB_QTE -> {
                title = "DIVINE GRAB — EVADE!";
                keyHint = "RAPIDLY TAP [W] TO BREAK FREE";
            }
            case STAGE_1_AXE_QTE -> {
                title = "VOID EXECUTION — AXE DECAPITATION!";
                keyHint = "RAPIDLY TAP [W] / [SPACE] TO DISARM THE AXE";
            }
            case STAGE_2_SMASH_QTE -> {
                title = "OMNI-CRUSH — SKULL SMASH!";
                keyHint = "RAPIDLY TAP [W] / [SPACE] TO KICK GOD AWAY";
            }
            case STAGE_3_EXPLODE_QTE -> {
                title = "INTERNAL DETONATION — BODY SHAKING!";
                keyHint = "RAPIDLY TAP [W] / [SPACE] TO HURL THE AXE!";
            }
            case STAGE_4_DECISION_QTE -> {
                title = "THE GOD IS IMPALED — MAKE YOUR CHOICE";
                keyHint = "[FLEE: HOLD S]    OR    [FINISH HIM: TAP SPACE + W FAST!]";
            }
            case STAGE_5_DEEPEN_1 -> {
                title = "DRIVE THE AXE INTO DIVINE FLESH (1/3)";
                keyHint = "HOLD [SHIFT] FOR 2.0 SECONDS — COLOR MERGING (33%)";
            }
            case STAGE_6_DEEPEN_2 -> {
                title = "ABSORB THE GOD'S COLORSET (2/3)";
                keyHint = "HOLD [SHIFT] FOR 2.0 SECONDS — COLOR MERGING (66%)";
            }
            case STAGE_7_DEEPEN_3 -> {
                title = "SHATTER DIVINITY — FINAL STRIKE (3/3)";
                keyHint = "HOLD [SHIFT] FOR 2.0 SECONDS — COMPLETE MERGE (100%)";
            }
            default -> {
                title = "QUICK-TIME EVENT";
                keyHint = "TAP [W]";
            }
        }

        graphics.drawCenteredString(font, title, centerX, baseY, 0xFFFFFFFF);
        graphics.drawCenteredString(font, keyHint, centerX, baseY + 12, gradColor);

        int barWidth = 210;
        int barX = centerX - barWidth / 2;
        int barY = baseY + 26;
        int goal = Math.max(1, GodCutsceneClientState.qteGoal());
        float progressRatio = Mth.clamp(GodCutsceneClientState.qteProgress() / (float) goal, 0.0F, 1.0F);

        graphics.fill(barX - 1, barY - 1, barX + barWidth + 1, barY + 9, 0xFF101016);
        int filledWidth = Math.round(barWidth * progressRatio);
        if (filledWidth > 0) {
            graphics.fill(barX, barY, barX + filledWidth, barY + 8, gradColor);
        }

        float remaining = Mth.clamp(1.0F - timerFraction, 0.0F, 1.0F);
        int timerY = barY + 12;
        int timerFill = Math.round(barWidth * remaining);
        int timerColor = remaining > 0.35F ? 0xFFE6C84F : 0xFFFF3B3B;
        graphics.fill(barX - 1, timerY - 1, barX + barWidth + 1, timerY + 4, 0xFF101016);
        if (timerFill > 0) {
            graphics.fill(barX, timerY, barX + timerFill, timerY + 3, timerColor);
        }
    }

    private static String stageSubtitle(GodCutsceneStage stage) {
        return switch (stage) {
            case STAGE_0_EVADED -> "Evaded Divine Grab! (God on 30s Cooldown)";
            case DOMAIN_EXPANSION -> "DOMAIN EXPANSION: DESOLATE SUNSET VOID PLAINS";
            case STAGE_1_DEATH_DECAPITATION -> "DECAPITATED BENEATH THE DYING SUN";
            case STAGE_1_DISARM -> "Disarmed the Void Axe!";
            case STAGE_2_DEATH_HEAD_CRUSH -> "CRUSHED IN THE DESOLATE PLAINS";
            case STAGE_2_STOMACH_KICK -> "Counter-Kick Connected!";
            case STAGE_3_DEATH_BODY_EXPLODE -> "OBLITERATED";
            case STAGE_3_AXE_THROW -> "DIRECT HIT — AXE EMBEDDED IN GOD'S CHEST!";
            case STAGE_4_FLEE_CLEAN, STAGE_4_FLEE_LATE_THROW -> "Escaped the Domain! (God on 30s Cooldown)";
            case STAGE_8_CLIMAX_KILL -> "[GOD KILLER] — DIVINE POWER CLAIMED!";
            default -> "";
        };
    }
}
