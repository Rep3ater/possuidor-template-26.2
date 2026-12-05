package ladysnake.requiem.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/**
 * Optional reflection-based bridge to Pixelgore's HalfSwordCombat ragdoll system.
 */
public final class PixelgoreCompat {
    private static final String MOD_ID = "pixelgore";

    private static Boolean modLoaded;
    private static boolean reflectionInitialized;
    private static boolean reflectionAvailable;

    private static Method hasCombatTagMethod;
    private static Method applyContagionMethod;
    private static Method stateOfMethod;
    private static Method isKnockedDownMethod;
    private static Method knockdownEntityMethod;

    private PixelgoreCompat() {}

    public static boolean isLoaded() {
        if (modLoaded == null) {
            try {
                ModList list = ModList.get();
                modLoaded = list != null && list.isLoaded(MOD_ID);
            } catch (Throwable ignored) {
                modLoaded = false;
            }
        }
        return modLoaded;
    }

    private static boolean ensureReflection() {
        if (!isLoaded()) return false;
        if (reflectionInitialized) return reflectionAvailable;
        reflectionInitialized = true;
        try {
            Class<?> combatClass = Class.forName("com.pixelg.gore.server.HalfSwordCombat");
            Class<?> stateClass = Class.forName("com.pixelg.gore.combat.HalfSwordPhysics$FighterState");
            hasCombatTagMethod = combatClass.getMethod("hasCombatTag", Entity.class);
            applyContagionMethod = combatClass.getMethod("applyContagion", LivingEntity.class);
            stateOfMethod = combatClass.getMethod("stateOf", LivingEntity.class);
            isKnockedDownMethod = combatClass.getMethod("isKnockedDown", LivingEntity.class);
            knockdownEntityMethod = combatClass.getMethod(
                "knockdownEntity", LivingEntity.class, stateClass, LivingEntity.class, Vec3.class);
            reflectionAvailable = true;
        } catch (Throwable ignored) {
            reflectionAvailable = false;
        }
        return reflectionAvailable;
    }

    public static boolean isKnockedDown(LivingEntity entity) {
        if (entity == null || !ensureReflection()) return false;
        try {
            return Boolean.TRUE.equals(isKnockedDownMethod.invoke(null, entity));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Triggers a Pixelgore live ragdoll knockdown on the given entity if it is not already knocked down.
     */
    public static boolean triggerTripRagdoll(LivingEntity entity, Vec3 pushDir) {
        if (entity == null || !entity.isAlive() || entity.level().isClientSide() || !ensureReflection()) {
            return false;
        }
        try {
            if (Boolean.TRUE.equals(isKnockedDownMethod.invoke(null, entity))) {
                return false;
            }
            if (!Boolean.TRUE.equals(hasCombatTagMethod.invoke(null, entity))) {
                applyContagionMethod.invoke(null, entity);
            }
            Object state = stateOfMethod.invoke(null, entity);
            if (state == null) {
                return false;
            }
            knockdownEntityMethod.invoke(null, entity, state, null, pushDir);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
