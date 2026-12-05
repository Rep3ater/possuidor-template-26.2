package ladysnake.requiem.client.god;

import ladysnake.requiem.common.god.GodColorUtil;
import ladysnake.requiem.common.god.GodCutsceneManager;
import ladysnake.requiem.common.god.GodCutsceneStage;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Client-side controller for the God parabola lunge trigger (double-tap middle mouse button),
 * cutscene QTE inputs, local adrenaline slow-motion, camera choreography, FOV zoom, and void domain fog.
 */
public final class GodCutsceneClientState {
    private static final long DOUBLE_TAP_WINDOW_MS = 350L;

    private static long lastMiddleClickTimeMs = 0L;

    private static int godEntityId = -1;
    private static int targetEntityId = -1;
    private static GodCutsceneStage stage = GodCutsceneStage.NONE;
    private static int stageTicks = 0;
    private static int stageDuration = 0;
    private static int qteProgress = 0;
    private static int qteGoal = 0;
    private static int primaryColor = GodColorUtil.DEFAULT_PRIMARY_COLOR;
    private static int secondaryColor = GodColorUtil.DEFAULT_SECONDARY_COLOR;
    private static boolean targetIsMobDebug = false;

    private static float smoothedFovMultiplier = 1.0F;
    private static float localSlowMoTicks = 0.0F;
    private static CameraType savedCameraType = null;
    private static float lockedArenaYaw = 0.0F;
    private static boolean arenaYawLocked = false;

    // Computed each render frame for CameraMixin & ViewportEvent.ComputeCameraAngles
    private static Vec3 desiredCameraPos = null;
    private static Vec3 smoothedCameraPos = null;
    private static Vec3 smoothedLookAt = null;
    private static GodCutsceneStage lastCameraStage = GodCutsceneStage.NONE;
    private static float desiredCameraYaw = 0.0F;
    private static float desiredCameraPitch = 0.0F;
    private static float desiredCameraRoll = 0.0F;
    private static boolean overrideCameraActive = false;

    private GodCutsceneClientState() { }

    public static void acceptState(RequiemNetworking.GodCutsceneStatePayload payload) {
        GodCutsceneStage prevStage = stage;
        GodCutsceneStage nextStage = GodCutsceneStage.byId(payload.stageId());
        boolean stageChanged = (nextStage != prevStage);

        Minecraft mc = Minecraft.getInstance();

        // If leaving a fatal kill stage into NONE, ensure the 30-second real-game ragdoll corpse is registered
        if (stageChanged && nextStage == GodCutsceneStage.NONE) {
            restoreClientEntityPose(mc, godEntityId);
            restoreClientEntityPose(mc, targetEntityId);
            if (mc.player != null) {
                mc.player.setSwimming(false);
                mc.player.setShiftKeyDown(false);
                mc.player.setPose(net.minecraft.world.entity.Pose.STANDING);
            }
        } else if (stageChanged && prevStage == GodCutsceneStage.LUNGE) {
            restoreClientEntityPose(mc, payload.godEntityId());
        }

        godEntityId = payload.godEntityId();
        targetEntityId = payload.targetEntityId();
        stage = nextStage;
        stageTicks = payload.stageTicks();
        stageDuration = payload.stageDuration();
        qteProgress = payload.qteProgress();
        qteGoal = payload.qteGoal();
        primaryColor = payload.primaryColor();
        secondaryColor = payload.secondaryColor();
        targetIsMobDebug = payload.targetIsMobDebug();

        if (stageChanged) {
            localSlowMoTicks = payload.stageTicks();
            if (nextStage == GodCutsceneStage.STAGE_1_DEATH_DECAPITATION
                    || nextStage == GodCutsceneStage.STAGE_2_DEATH_HEAD_CRUSH
                    || nextStage == GodCutsceneStage.STAGE_8_CLIMAX_KILL) {
                GodDomainEnvironmentRenderer.captureRagdollCorpseForKillStage(nextStage, godEntityId, targetEntityId);
            }
        }

        if (stage == GodCutsceneStage.NONE) {
            overrideCameraActive = false;
            desiredCameraPos = null;
            smoothedCameraPos = null;
            smoothedLookAt = null;
            lastCameraStage = GodCutsceneStage.NONE;
            arenaYawLocked = false;
            if (savedCameraType != null && mc.options != null) {
                mc.options.setCameraType(savedCameraType);
                savedCameraType = null;
            }
        } else if (stage != GodCutsceneStage.LUNGE && isLocalPlayerParticipant()) {
            if (!arenaYawLocked && mc.level != null) {
                Entity g = mc.level.getEntity(godEntityId);
                Entity t = mc.level.getEntity(targetEntityId);
                if (g != null && t != null) {
                    double dx = t.getX() - g.getX();
                    double dz = t.getZ() - g.getZ();
                    if (dx * dx + dz * dz > 1.0E-3D) {
                        lockedArenaYaw = (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
                    } else {
                        lockedArenaYaw = g.getYRot();
                    }
                    arenaYawLocked = true;
                }
            }
            if (savedCameraType == null && mc.options != null) {
                savedCameraType = mc.options.getCameraType();
            }
            if (mc.options != null) {
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
        }
    }

    private static void restoreClientEntityPose(Minecraft mc, int entityId) {
        if (mc.level == null || entityId < 0) {
            return;
        }
        Entity entity = mc.level.getEntity(entityId);
        if (entity instanceof LivingEntity living) {
            living.setSwimming(false);
            living.setShiftKeyDown(false);
            living.setPose(net.minecraft.world.entity.Pose.STANDING);
            living.setXRot(0.0F);
            living.xRotO = 0.0F;
        }
    }

    public static void clear() {
        godEntityId = -1;
        targetEntityId = -1;
        stage = GodCutsceneStage.NONE;
        stageTicks = 0;
        stageDuration = 0;
        qteProgress = 0;
        qteGoal = 0;
        smoothedFovMultiplier = 1.0F;
        localSlowMoTicks = 0.0F;
        overrideCameraActive = false;
        desiredCameraPos = null;
        smoothedCameraPos = null;
        smoothedLookAt = null;
        lastCameraStage = GodCutsceneStage.NONE;
        arenaYawLocked = false;
        savedCameraType = null;
        GodDomainEnvironmentRenderer.clear();
    }

    public static float lockedArenaYaw() {
        return lockedArenaYaw;
    }

    public static void enforceCombatantRotations() {
        if (!isCutsceneActive() || !arenaYawLocked) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity rawGod = mc.level.getEntity(godEntityId);
        if (rawGod instanceof LivingEntity god) {
            lockEntityYawAndZeroPitch(god, lockedArenaYaw);
        }
        Entity rawTarget = mc.level.getEntity(targetEntityId);
        if (rawTarget instanceof LivingEntity target) {
            lockEntityYawAndZeroPitch(target, Mth.wrapDegrees(lockedArenaYaw + 180.0F));
        }
    }

    private static void lockEntityYawAndZeroPitch(LivingEntity entity, float yaw) {
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.setYBodyRot(yaw);
        entity.yBodyRotO = yaw;
        entity.setYHeadRot(yaw);
        entity.yHeadRotO = yaw;
        entity.setXRot(0.0F);
        entity.xRotO = 0.0F;
    }

    public static GodCutsceneStage stage() {
        return stage;
    }

    public static int godEntityId() {
        return godEntityId;
    }

    public static int targetEntityId() {
        return targetEntityId;
    }

    public static int stageTicks() {
        return stageTicks;
    }

    public static int stageDuration() {
        return stageDuration;
    }

    public static int qteProgress() {
        return qteProgress;
    }

    public static int qteGoal() {
        return qteGoal;
    }

    public static int primaryColor() {
        return primaryColor;
    }

    public static int secondaryColor() {
        return secondaryColor;
    }

    public static boolean isTargetMobDebug() {
        return targetIsMobDebug;
    }

    public static boolean isCutsceneActive() {
        return stage != GodCutsceneStage.NONE && stage != GodCutsceneStage.LUNGE;
    }

    public static boolean isLocalPlayerParticipant() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || stage == GodCutsceneStage.NONE) {
            return false;
        }
        int localId = mc.player.getId();
        return localId == godEntityId || localId == targetEntityId;
    }

    public static boolean isLocalPlayerVictimOrDebugController() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !isCutsceneActive()) {
            return false;
        }
        int localId = mc.player.getId();
        return localId == targetEntityId || (targetIsMobDebug && localId == godEntityId);
    }

    public static boolean shouldHideFirstPersonHand() {
        return isCutsceneActive() && isLocalPlayerParticipant();
    }

    public static boolean isCameraOverrideActive() {
        return overrideCameraActive && isCutsceneActive() && isLocalPlayerParticipant();
    }

    @Nullable
    public static Vec3 desiredCameraPos() {
        return desiredCameraPos;
    }

    /**
     * Returns normalized stage progress in [0.0, 1.0], applying 20% local adrenaline slow-motion
     * during active QTE windows and 4-tick impact hit-stop freeze-frames on heavy contact blows.
     */
    public static float getStageProgress(float partialTick) {
        if (stageDuration <= 0) {
            return 0.0F;
        }
        int hitStopTick = getImpactHitStopStartTick(stage);
        if (hitStopTick > 0 && stageTicks >= hitStopTick && stageTicks < hitStopTick + 4) {
            return Mth.clamp(hitStopTick / (float) stageDuration, 0.0F, 1.0F);
        }
        float effectiveTicks = stage.isQteActive()
            ? (localSlowMoTicks + partialTick * GodCutsceneStage.QTE_TIME_DILATION)
            : (stageTicks + partialTick);
        return Mth.clamp(effectiveTicks / (float) stageDuration, 0.0F, 1.0F);
    }

    private static int getImpactHitStopStartTick(GodCutsceneStage s) {
        return switch (s) {
            case STAGE_1_DEATH_DECAPITATION -> 26;
            case STAGE_2_DEATH_HEAD_CRUSH -> 45;
            case STAGE_2_STOMACH_KICK -> 10;
            case STAGE_3_AXE_THROW -> 20;
            case STAGE_5_FINISH_LEAP -> 34;
            default -> -1;
        };
    }

    /**
     * Returns raw wall-clock timer progress in [0.0, 1.0] for the QTE countdown bar and shaking intensity.
     */
    public static float getTimerFraction(float partialTick) {
        if (stageDuration <= 0) {
            return 0.0F;
        }
        return Mth.clamp((stageTicks + partialTick) / (float) stageDuration, 0.0F, 1.0F);
    }

    /**
     * Detects double-tap middle mouse button within 350ms to trigger the God parabola lunge.
     */
    public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
        if (event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) {
            return;
        }

        // Right-clicking near a decapitated severed head on the ground picks it up!
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && !isCutsceneActive()) {
            if (GodDomainEnvironmentRenderer.tryPickupNearbySeveredHead(mc.player, 3.6D)) {
                event.setCanceled(true);
                return;
            }
        }

        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            return;
        }
        if (!GodClientState.isLocalPlayerGod() || isCutsceneActive()) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastMiddleClickTimeMs <= DOUBLE_TAP_WINDOW_MS) {
            lastMiddleClickTimeMs = 0L;
            LivingEntity target = findLookTarget(mc);
            if (target != null) {
                event.setCanceled(true);
                PacketDistributor.sendToServer(new RequiemNetworking.GodLungeRequestPayload(target.getId()));
            }
        } else {
            lastMiddleClickTimeMs = now;
        }
    }

    @Nullable
    private static LivingEntity findLookTarget(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return null;
        }
        Vec3 eye = mc.player.getEyePosition(1.0F);
        Vec3 look = mc.player.getViewVector(1.0F).normalize();
        double range = GodCutsceneManager.MAX_LUNGE_RANGE;
        AABB searchBox = mc.player.getBoundingBox().expandTowards(look.scale(range)).inflate(3.0D);
        List<LivingEntity> candidates = mc.level.getEntitiesOfClass(
            LivingEntity.class,
            searchBox,
            e -> e != mc.player && e.isAlive() && !e.isSpectator()
        );
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            Vec3 toTarget = candidate.getBoundingBox().getCenter().subtract(eye);
            double dist = toTarget.length();
            if (dist < 0.5D || dist > range) {
                continue;
            }
            double dot = look.dot(toTarget.scale(1.0D / dist));
            if (dot < 0.88D) {
                continue;
            }
            double perpSq = dist * dist * (1.0D - dot * dot);
            double score = perpSq * 4.0D + dist;
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Handles discrete key-press QTE inputs (tapping W, tapping Space+W, and Husk debug [1] Pass / [2] Fail).
     */
    public static void onKeyInput(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || !isCutsceneActive() || !isLocalPlayerParticipant()) {
            return;
        }

        int key = event.getKey();

        // Husk / Debug hotkeys: [1] instant pass, [2] instant fail
        if (key == GLFW.GLFW_KEY_1) {
            PacketDistributor.sendToServer(new RequiemNetworking.GodCutsceneInputPayload(
                RequiemNetworking.GodCutsceneInputPayload.ACTION_DEBUG_PASS_1
            ));
            return;
        }
        if (key == GLFW.GLFW_KEY_2) {
            PacketDistributor.sendToServer(new RequiemNetworking.GodCutsceneInputPayload(
                RequiemNetworking.GodCutsceneInputPayload.ACTION_DEBUG_FAIL_2
            ));
            return;
        }

        if (!stage.isQteActive() || !isLocalPlayerVictimOrDebugController()) {
            return;
        }

        boolean isW = (key == GLFW.GLFW_KEY_W) || (mc.options != null && key == mc.options.keyUp.getKey().getValue());
        boolean isSpace = (key == GLFW.GLFW_KEY_SPACE) || (mc.options != null && key == mc.options.keyJump.getKey().getValue());

        switch (stage) {
            case STAGE_0_GRAB_QTE -> {
                if (isW) {
                    PacketDistributor.sendToServer(new RequiemNetworking.GodCutsceneInputPayload(
                        RequiemNetworking.GodCutsceneInputPayload.ACTION_TAP_DEFENSE
                    ));
                }
            }
            case STAGE_1_AXE_QTE, STAGE_2_SMASH_QTE, STAGE_3_EXPLODE_QTE, STAGE_4_DECISION_QTE -> {
                if (isW || isSpace) {
                    PacketDistributor.sendToServer(new RequiemNetworking.GodCutsceneInputPayload(
                        RequiemNetworking.GodCutsceneInputPayload.ACTION_TAP_DEFENSE
                    ));
                }
            }
            default -> { }
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            clear();
            return;
        }

        if (stage == GodCutsceneStage.NONE) {
            smoothedFovMultiplier = Mth.lerp(0.25F, smoothedFovMultiplier, 1.0F);
            GodDomainEnvironmentRenderer.tickPersistentEffects();
            return;
        }

        stageTicks++;
        GodDomainEnvironmentRenderer.tick();
        if (stage.isQteActive()) {
            localSlowMoTicks += GodCutsceneStage.QTE_TIME_DILATION;
        } else {
            localSlowMoTicks += 1.0F;
        }

        float targetFov = stage.computeDynamicFovMultiplier(stageTicks, qteProgress);
        smoothedFovMultiplier = Mth.lerp(0.22F, smoothedFovMultiplier, targetFov);

        // Enforce swimming pose locally during the parabola lunge
        if (stage == GodCutsceneStage.LUNGE) {
            Entity godEntity = mc.level.getEntity(godEntityId);
            if (godEntity instanceof LivingEntity godLiving) {
                godLiving.setPose( net.minecraft.world.entity.Pose.SWIMMING);
                godLiving.setSwimming(true);
            }
            return;
        }

        if (!isLocalPlayerParticipant()) {
            return;
        }

        enforceCombatantRotations();

        // Prevent local movement jitter while mashing W / Space / S / Shift during cutscene QTEs
        mc.player.setDeltaMovement(Vec3.ZERO);

        // Send continuous hold inputs during Stage 4 (Hold S to Flee) and Stages 5-7 (Hold Shift for 2s)
        if (isLocalPlayerVictimOrDebugController() && mc.screen == null) {
            long window = mc.getWindow().getWindow();
            if (stage == GodCutsceneStage.STAGE_4_DECISION_QTE) {
                boolean holdingS = (mc.options != null && mc.options.keyDown.isDown())
                    || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_S) == GLFW.GLFW_PRESS;
                if (holdingS) {
                    PacketDistributor.sendToServer(new RequiemNetworking.GodCutsceneInputPayload(
                        RequiemNetworking.GodCutsceneInputPayload.ACTION_HOLD_FLEE_S
                    ));
                }
            } else if (stage.isDeepenShiftStage()) {
                boolean holdingShift = (mc.options != null && mc.options.keyShift.isDown())
                    || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                    || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
                if (holdingShift) {
                    qteProgress = Math.min(GodCutsceneStage.SHIFT_HOLD_TICKS_REQUIRED, qteProgress + 1);
                    PacketDistributor.sendToServer(new RequiemNetworking.GodCutsceneInputPayload(
                        RequiemNetworking.GodCutsceneInputPayload.ACTION_HOLD_FINISH_SHIFT
                    ));
                }
            }
        }
    }

    /**
     * Computes dynamic 3D camera position and orientation for each stage of the cinematic.
     */
    public static void updateCameraChoreography(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !isCutsceneActive() || !isLocalPlayerParticipant()) {
            overrideCameraActive = false;
            desiredCameraPos = null;
            return;
        }
        Entity rawGod = mc.level.getEntity(godEntityId);
        Entity rawTarget = mc.level.getEntity(targetEntityId);
        if (!(rawGod instanceof LivingEntity god) || !(rawTarget instanceof LivingEntity target)) {
            overrideCameraActive = false;
            desiredCameraPos = null;
            return;
        }

        enforceCombatantRotations();

        Vec3 godPos = god.getPosition(partialTick);
        Vec3 targetPos = target.getPosition(partialTick);
        Vec3 midpoint = godPos.lerp(targetPos, 0.5D);
        Vec3 forward = arenaYawLocked
            ? Vec3.directionFromRotation(0.0F, lockedArenaYaw).normalize()
            : Vec3.directionFromRotation(0.0F, god.getYRot()).normalize();
        Vec3 right = new Vec3(-forward.z, 0.0D, forward.x);

        float timer = getTimerFraction(partialTick);
        float easedTimer = GodCutsceneStage.easeInOutCubic(timer);
        float filmBreathT = (stageTicks + partialTick) * 0.065F;
        Vec3 filmFloat = new Vec3(
            Math.sin(filmBreathT) * 0.022D,
            Math.cos(filmBreathT * 0.83D) * 0.018D,
            Math.sin(filmBreathT * 1.17D) * 0.022D
        );

        Vec3 camPos;
        Vec3 lookAt;
        float roll = 0.0F;
        boolean hardCut = (stage != lastCameraStage) && (stage.isFirstPersonVictimPov() != lastCameraStage.isFirstPersonVictimPov());
        lastCameraStage = stage;

        switch (stage) {
            case STAGE_0_GRAB_QTE -> {
                // Low-angle dolly push-in framing God's chest grab
                double dolly = Mth.lerp(easedTimer, 2.45D, 1.85D);
                camPos = midpoint.add(right.scale(dolly)).subtract(forward.scale(0.35D)).add(0.0D, 1.18D, 0.0D);
                lookAt = midpoint.add(0.0D, 1.32D, 0.0D);
                roll = -3.8F;
            }
            case DOMAIN_EXPANSION -> {
                // Wide sweeping low-angle crane orbit revealing the Desolate Sunset Void Plains & glowing setting sun
                double orbitAngle = Mth.lerp(easedTimer, -0.35D, 0.95D);
                double radius = Mth.lerp(easedTimer, 2.3D, 4.2D);
                Vec3 offset = right.scale(Math.cos(orbitAngle) * radius).add(forward.scale(Math.sin(orbitAngle) * radius));
                camPos = midpoint.add(offset).add(0.0D, Mth.lerp(easedTimer, 0.72D, 1.15D), 0.0D);
                lookAt = midpoint.add(0.0D, 1.58D, 0.0D);
                roll = 4.2F * (float) Math.sin(easedTimer * Math.PI);
            }
            case STAGE_1_AXE_INTRO, STAGE_1_AXE_QTE -> {
                // Over-the-shoulder low-angle tracking shot framing the Void Axe and the glowing sunset horizon
                double pull = (stage == GodCutsceneStage.STAGE_1_AXE_INTRO)
                    ? Mth.lerp(easedTimer, 2.55D, 2.05D)
                    : Mth.lerp(easedTimer, 2.05D, 1.68D);
                camPos = midpoint.add(right.scale(pull)).add(forward.scale(0.85D)).add(0.0D, 1.08D, 0.0D);
                lookAt = midpoint.add(0.0D, 1.54D, 0.0D);
                roll = -4.5F;
            }
            case STAGE_1_DEATH_DECAPITATION -> {
                // 4-Act Cinematic Decapitation Sequence (140 ticks):
                if (timer < 0.19F) {
                    // Act I: Tense close-up on God drawing the Void Axe back in dead silence
                    float actP = GodCutsceneStage.easeInOutCubic(timer / 0.19F);
                    camPos = godPos.add(right.scale(1.45D)).add(forward.scale(0.95D)).add(0.0D, 1.48D, 0.0D);
                    lookAt = godPos.add(forward.scale(0.3D)).add(0.0D, 1.45D + actP * 0.08D, 0.0D);
                    roll = -5.5F;
                } else if (timer < 0.45F) {
                    // Act II: Low-angle silhouette shot against the sunset as the blade cleaves & arterial blood erupts
                    float actP = GodCutsceneStage.easeOutQuint((timer - 0.19F) / 0.26F);
                    camPos = midpoint.add(right.scale(Mth.lerp(actP, 1.75D, 2.65D))).add(forward.scale(0.75D)).add(0.0D, 0.65D, 0.0D);
                    lookAt = targetPos.add(0.0D, 1.42D, 0.0D);
                    roll = 6.5F * (1.0F - actP * 0.5F);
                } else if (timer < 0.74F) {
                    // Act III: Wide tracking shot of the headless body dropping to its knees and collapsing onto the blood-soaked sand
                    float actP = GodCutsceneStage.easeInOutCubic((timer - 0.45F) / 0.29F);
                    camPos = targetPos.add(right.scale(2.45D)).add(forward.scale(1.15D)).add(0.0D, Mth.lerp(actP, 0.85D, 0.42D), 0.0D);
                    lookAt = targetPos.add(0.0D, Mth.lerp(actP, 1.05D, 0.35D), 0.0D);
                    roll = 3.0F;
                } else {
                    // Act IV: Slow low-angle hero dolly-in on the glowing God silhouetted against the setting sun
                    float actP = GodCutsceneStage.easeInOutCubic((timer - 0.74F) / 0.26F);
                    camPos = godPos.add(forward.scale(Mth.lerp(actP, 2.35D, 1.72D))).add(right.scale(0.55D)).add(0.0D, 0.58D, 0.0D);
                    lookAt = godPos.add(0.0D, 1.42D, 0.0D);
                    roll = 0.0F;
                }
            }
            case STAGE_1_DISARM -> {
                // Dynamic whip-pan dolly around the combatants as the victim snatches the axe
                double angle = Mth.lerp(easedTimer, 0.3D, -0.75D);
                camPos = midpoint.add(right.scale(Math.cos(angle) * 2.15D)).add(forward.scale(Math.sin(angle) * 1.45D)).add(0.0D, 1.25D, 0.0D);
                lookAt = midpoint.add(0.0D, 1.35D, 0.0D);
            }
            case STAGE_2_SMASH_INTRO, STAGE_2_SMASH_QTE -> {
                // Tight visceral profile shot framing God's two hands closing around victim's temples
                double zoomDist = (stage == GodCutsceneStage.STAGE_2_SMASH_INTRO)
                    ? Mth.lerp(easedTimer, 1.95D, 1.55D)
                    : Mth.lerp(easedTimer, 1.55D, 1.25D);
                camPos = targetPos.add(forward.scale(0.85D)).add(right.scale(zoomDist)).add(0.0D, 1.48D, 0.0D);
                lookAt = targetPos.add(0.0D, 1.52D, 0.0D);
                roll = (float) Math.sin((stageTicks + partialTick) * 0.95F) * 2.8F;
            }
            case STAGE_2_DEATH_HEAD_CRUSH -> {
                // 4-Act Omni-Man Head Crush Sequence (150 ticks):
                if (timer < 0.30F) {
                    // Act I: Extreme tight creeping zoom as God leans full weight into crushing the victim's skull
                    float actP = timer / 0.30F;
                    float tremor = actP * actP * 0.045F;
                    float t = (stageTicks + partialTick) * 3.4F;
                    camPos = targetPos.add(right.scale(Mth.lerp(actP, 1.45D, 1.08D))).add(forward.scale(0.55D))
                        .add(Math.sin(t) * tremor, 1.52D + Math.cos(t * 1.3F) * tremor, Math.cos(t) * tremor);
                    lookAt = targetPos.add(0.0D, 1.52D, 0.0D);
                    roll = -4.0F - actP * 4.5F;
                } else if (timer < 0.50F) {
                    // Act II: Catastrophic skull collapse impact shock + slight camera recoil
                    float actP = GodCutsceneStage.easeOutQuint((timer - 0.30F) / 0.20F);
                    float shock = GodCutsceneStage.dampedSpring((timer - 0.30F) * 10.0F, 14.0F, 3.5F) * 0.12F;
                    camPos = targetPos.add(right.scale(Mth.lerp(actP, 1.15D, 1.95D))).add(forward.scale(0.7D))
                        .add(0.0D, 1.45D + shock, 0.0D);
                    lookAt = targetPos.add(0.0D, 1.42D, 0.0D);
                    roll = shock * 45.0F;
                } else if (timer < 0.72F) {
                    // Act III: Camera tilts down following the headless body dropping to its knees and slumping flat
                    float actP = GodCutsceneStage.easeInOutCubic((timer - 0.50F) / 0.22F);
                    camPos = targetPos.add(right.scale(2.15D)).add(forward.scale(0.75D)).add(0.0D, Mth.lerp(actP, 1.35D, 0.45D), 0.0D);
                    lookAt = targetPos.add(0.0D, Mth.lerp(actP, 1.25D, 0.25D), 0.0D);
                } else {
                    // Act IV: Low ground-level angle beside the corpse looking up as God steps onto the body in mockery
                    float actP = GodCutsceneStage.easeInOutCubic((timer - 0.72F) / 0.28F);
                    camPos = targetPos.add(right.scale(Mth.lerp(actP, 1.85D, 1.45D))).add(forward.scale(0.95D)).add(0.0D, 0.34D, 0.0D);
                    lookAt = godPos.add(0.0D, 1.18D, 0.0D);
                    roll = -5.0F;
                }
            }
            case STAGE_2_STOMACH_KICK -> {
                // Sweeping side tracking dolly following the kick and God's heavy stagger across the sand
                camPos = midpoint.add(right.scale(Mth.lerp(easedTimer, 2.2D, 3.1D))).add(0.0D, 1.05D, 0.0D);
                lookAt = godPos.lerp(targetPos, 0.35D).add(0.0D, 1.15D, 0.0D);
            }
            case STAGE_3_EXPLODE_INTRO -> {
                if (timer < 0.48F) {
                    // First half: Low-angle 3rd-person shot of the exhausted God raising one hand against the sunset
                    float actP = GodCutsceneStage.easeInOutCubic(timer / 0.48F);
                    camPos = godPos.add(right.scale(1.85D)).add(forward.scale(1.15D)).add(0.0D, Mth.lerp(actP, 0.85D, 1.25D), 0.0D);
                    lookAt = godPos.add(0.0D, 1.38D, 0.0D);
                } else {
                    // Second half: Snaps to 1st-person Victim POV as trembling begins
                    float shake = (timer - 0.48F) * 0.065F;
                    camPos = targetPos.add(0.0D, 1.58D, 0.0D).add(forward.scale(-0.35D));
                    lookAt = godPos.add(0.0D, 1.45D, 0.0D);
                    roll = (float) Math.sin((stageTicks + partialTick) * 2.6F) * (shake * 65.0F);
                }
            }
            case STAGE_3_EXPLODE_QTE -> {
                // First-person victim POV: escalating violent camera shake
                float intensity = 0.025F + timer * timer * 0.16F;
                float t = (stageTicks + partialTick) * 2.9F;
                double jx = Math.sin(t * 1.7D) * intensity;
                double jy = Math.cos(t * 2.3D) * intensity;
                double jz = Math.sin(t * 2.1D) * intensity;
                camPos = targetPos.add(0.0D, 1.58D, 0.0D).add(forward.scale(-0.35D)).add(jx, jy, jz);
                lookAt = godPos.add(jx * 1.8D, 1.42D + jy * 1.8D, jz * 1.8D);
                roll = (float) Math.sin(t * 1.9D) * (3.0F + timer * 14.0F);
            }
            case STAGE_3_DEATH_BODY_EXPLODE -> {
                // 4-Act Telekinetic Body Detonation & Face-Wipe Sequence (155 ticks):
                if (timer < 0.27F) {
                    // Act I: Dramatic low-angle side shot as victim is lifted off the desert floor in telekinetic agony
                    float actP = GodCutsceneStage.easeInOutCubic(timer / 0.27F);
                    camPos = midpoint.add(right.scale(Mth.lerp(actP, 2.75D, 2.15D))).add(0.0D, 0.82D, 0.0D);
                    lookAt = targetPos.add(0.0D, 1.25D + actP * 0.35D, 0.0D);
                    roll = -3.5F * actP;
                } else if (timer < 0.48F) {
                    // Act II: Shockwave detonation framing both the exploding body and blood splashing onto God's face
                    float actP = GodCutsceneStage.easeOutQuint((timer - 0.27F) / 0.21F);
                    float shock = GodCutsceneStage.dampedSpring((timer - 0.27F) * 12.0F, 16.0F, 3.2F) * 0.15F;
                    camPos = godPos.add(forward.scale(Mth.lerp(actP, 2.4D, 1.55D))).add(right.scale(0.75D))
                        .add(0.0D, 1.38D + shock, 0.0D);
                    lookAt = godPos.add(0.0D, 1.48D, 0.0D);
                    roll = shock * 40.0F;
                } else if (timer < 0.76F) {
                    // Act III: Intimate close-up portrait of God wiping the blood splash off their face and flicking it away
                    float actP = GodCutsceneStage.easeInOutCubic((timer - 0.48F) / 0.28F);
                    camPos = godPos.add(forward.scale(Mth.lerp(actP, 1.48D, 1.28D))).add(right.scale(0.38D)).add(0.0D, 1.50D, 0.0D);
                    lookAt = godPos.add(0.0D, 1.50D, 0.0D);
                } else {
                    // Act IV: Slow pullback into a solitary silhouette wide shot as God lets out a weary, exhausted sigh
                    float actP = GodCutsceneStage.easeInOutCubic((timer - 0.76F) / 0.24F);
                    camPos = godPos.add(forward.scale(Mth.lerp(actP, 1.35D, 2.65D))).add(right.scale(Mth.lerp(actP, 0.42D, 1.15D)))
                        .add(0.0D, Mth.lerp(actP, 1.45D, 0.92D), 0.0D);
                    lookAt = godPos.add(0.0D, 1.32D, 0.0D);
                }
            }
            case STAGE_3_AXE_THROW -> {
                // Dynamic whip-tracking shot following the spinning axe from victim's hand straight into God's chest
                Vec3 focus = targetPos.lerp(godPos, Mth.clamp(timer * 2.2F, 0.0F, 1.0F));
                camPos = focus.add(right.scale(2.05D)).add(0.0D, 1.28D, 0.0D);
                lookAt = focus.add(0.0D, 1.22D, 0.0D);
            }
            case STAGE_4_DECISION_QTE -> {
                // 1st-person POV sitting on butt on the desert sand looking up at the impaled God against the sunset
                camPos = targetPos.add(0.0D, 0.68D, 0.0D).add(forward.scale(-0.32D));
                lookAt = godPos.add(0.0D, 1.22D, 0.0D);
            }
            case STAGE_5_FINISH_LEAP -> {
                // Low-angle heroic tracking shot looking up as the player leaps high against the sunset sky and stomps down onto the axe
                camPos = godPos.add(right.scale(2.55D)).add(forward.scale(0.95D)).add(0.0D, 0.78D, 0.0D);
                lookAt = targetPos.add(0.0D, 0.95D, 0.0D);
                roll = -4.0F * (float) Math.sin(easedTimer * Math.PI);
            }
            case STAGE_5_DEEPEN_1, STAGE_6_DEEPEN_2, STAGE_7_DEEPEN_3 -> {
                // Progressive close-up framing the victim's foot driving the axe deeper into God's chest
                float merge = stage.axeMergeProgress(qteProgress);
                double dist = Mth.lerp(merge, 2.25D, 1.28D);
                float shake = merge * 0.045F;
                float t = (stageTicks + partialTick) * 3.1F;
                camPos = godPos.add(right.scale(dist)).add(forward.scale(0.55D)).add(
                    Math.sin(t) * shake,
                    0.95D + Math.cos(t * 1.3F) * shake,
                    Math.cos(t) * shake
                );
                lookAt = godPos.add(0.0D, 1.05D, 0.0D);
                roll = (float) Math.sin(t) * (merge * 6.5F);
            }
            case STAGE_8_CLIMAX_KILL -> {
                // 4-Act Climax God Kill Sequence (160 ticks):
                if (timer < 0.18F) {
                    // Act I: Extreme close-up impact frame & camera shock
                    float shock = GodCutsceneStage.dampedSpring(timer * 15.0F, 18.0F, 3.0F) * 0.16F;
                    camPos = godPos.add(right.scale(1.32D)).add(forward.scale(0.45D)).add(0.0D, 0.95D + shock, 0.0D);
                    lookAt = godPos.add(0.0D, 1.02D, 0.0D);
                    roll = shock * 48.0F;
                } else if (timer < 0.56F) {
                    // Act II: Slow-motion low-angle orbit around the erupting divine chest wound against the sunset
                    float actP = GodCutsceneStage.easeInOutCubic((timer - 0.18F) / 0.38F);
                    double angle = Mth.lerp(actP, 0.15D, 1.05D);
                    Vec3 orbit = right.scale(Math.cos(angle) * 2.15D).add(forward.scale(Math.sin(angle) * 2.15D));
                    camPos = godPos.add(orbit).add(0.0D, 0.62D, 0.0D);
                    lookAt = godPos.add(0.0D, 1.15D, 0.0D);
                } else if (timer < 0.82F) {
                    // Act III: Medium profile shot as the player wrenches the newly forged God Killer's Cleaver from the chest
                    float actP = GodCutsceneStage.easeInOutCubic((timer - 0.56F) / 0.26F);
                    camPos = midpoint.add(right.scale(Mth.lerp(actP, 1.85D, 2.35D))).add(0.0D, 0.88D, 0.0D);
                    lookAt = targetPos.add(0.0D, 1.15D, 0.0D);
                } else {
                    // Act IV: Iconic low-angle silhouette hero shot against the dying sunset as the player holds the glowing Cleaver
                    float actP = GodCutsceneStage.easeInOutCubic((timer - 0.82F) / 0.18F);
                    camPos = targetPos.add(forward.scale(Mth.lerp(actP, 1.85D, 2.55D))).add(right.scale(0.85D)).add(0.0D, 0.52D, 0.0D);
                    lookAt = targetPos.add(0.0D, 1.28D, 0.0D);
                }
            }
            default -> {
                camPos = midpoint.add(right.scale(2.5D)).add(0.0D, 1.35D, 0.0D);
                lookAt = midpoint.add(0.0D, 1.2D, 0.0D);
            }
        }

        camPos = camPos.add(filmFloat);

        if (smoothedCameraPos == null || smoothedLookAt == null || hardCut || stage.isFirstPersonVictimPov()) {
            smoothedCameraPos = camPos;
            smoothedLookAt = lookAt;
        } else {
            smoothedCameraPos = smoothedCameraPos.lerp(camPos, 0.22D);
            smoothedLookAt = smoothedLookAt.lerp(lookAt, 0.26D);
        }

        Vec3 dir = smoothedLookAt.subtract(smoothedCameraPos);
        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        desiredCameraPos = smoothedCameraPos;
        desiredCameraYaw = (float) (Mth.atan2(dir.z, dir.x) * (180.0D / Math.PI)) - 90.0F;
        desiredCameraPitch = (float) -(Mth.atan2(dir.y, horiz) * (180.0D / Math.PI));
        desiredCameraRoll = Mth.lerp(0.28F, desiredCameraRoll, roll);
        overrideCameraActive = true;
    }

    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!isCutsceneActive() || !isLocalPlayerParticipant()) {
            return;
        }
        float partialTick = (float) event.getPartialTick();
        updateCameraChoreography(partialTick);
        if (overrideCameraActive) {
            event.setYaw(desiredCameraYaw);
            event.setPitch(desiredCameraPitch);
            event.setRoll(desiredCameraRoll);
        }
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!isCutsceneActive() || !isLocalPlayerParticipant()) {
            return;
        }
        float hitPunch = 0.0F;
        int hitStopTick = getImpactHitStopStartTick(stage);
        if (hitStopTick > 0 && stageTicks >= hitStopTick && stageTicks < hitStopTick + 14) {
            float dt = (stageTicks - hitStopTick + (float) event.getPartialTick()) * 0.25F;
            hitPunch = -0.075F * GodCutsceneStage.dampedSpring(dt, 6.0F, 1.8F);
        }
        event.setFOV(event.getFOV() * Math.max(0.28F, smoothedFovMultiplier + hitPunch));
    }

    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        if (!isCutsceneActive() || !isLocalPlayerParticipant() || !stage.isInVoidDomain()) {
            return;
        }
        // Colored-out sunset atmospheric fog blending the God's colorset with solar amber horizon light
        int sunsetHorizon = GodColorUtil.lerpRgb(primaryColor, 0xFFFF6E28, 0.28F);
        int sunsetGlow = GodColorUtil.lerpRgb(secondaryColor, 0xFFFFD460, 0.32F);
        int grad = GodColorUtil.movingGradientRgb(sunsetHorizon, sunsetGlow, 0, System.currentTimeMillis());
        float r = ((grad >> 16) & 0xFF) / 255.0F;
        float g = ((grad >> 8) & 0xFF) / 255.0F;
        float b = (grad & 0xFF) / 255.0F;
        float dim = (stage == GodCutsceneStage.STAGE_1_DEATH_DECAPITATION) ? 0.18F : 0.42F;
        event.setRed(r * dim);
        event.setGreen(g * dim);
        event.setBlue(b * dim);
    }

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (!isCutsceneActive() || !isLocalPlayerParticipant() || !stage.isInVoidDomain()) {
            return;
        }
        // Atmospheric depth fog across the vast Desolate Sunset Void Plains
        event.setNearPlaneDistance(14.0F);
        event.setFarPlaneDistance(72.0F);
        event.setCanceled(true);
    }
}
