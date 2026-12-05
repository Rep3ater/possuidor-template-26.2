package ladysnake.requiem.common.god;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Reflection-safe optional compatibility bridges for Create: Simulated ("simulated" / "create"),
 * Sable ("sable"), MaxHenkel's Corpse ("corpse"), Customizable Player Models ("cpm"),
 * and Iris/Oculus Shader Packs ("iris" / "oculus").
 * None of these mods are required dependencies.
 */
public final class GodModCompatHandler {
    public static final String MOD_SABLE = "sable";
    public static final String MOD_SIMULATED = "simulated";
    public static final String MOD_CREATE = "create";
    public static final String MOD_CORPSE = "corpse";
    public static final String MOD_CPM = "cpm";
    public static final String MOD_IRIS = "iris";
    public static final String MOD_OCULUS = "oculus";

    private static Boolean cachedSableLoaded;
    private static Boolean cachedSimulatedLoaded;
    private static Boolean cachedCreateLoaded;
    private static Boolean cachedCorpseLoaded;
    private static Boolean cachedCpmLoaded;

    private static boolean irisReflectionInitialized = false;
    private static Object irisApiInstance = null;
    private static Method irisIsShaderPackInUseMethod = null;

    private GodModCompatHandler() { }

    public static boolean isModLoadedSafe(String modId) {
        try {
            ModList list = ModList.get();
            return list != null && list.isLoaded(modId);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isSableLoaded() {
        if (cachedSableLoaded == null) {
            cachedSableLoaded = isModLoadedSafe(MOD_SABLE);
        }
        return cachedSableLoaded;
    }

    public static boolean isCreateSimulatedLoaded() {
        if (cachedSimulatedLoaded == null) {
            cachedSimulatedLoaded = isModLoadedSafe(MOD_SIMULATED) || isModLoadedSafe("aeronautics");
        }
        return cachedSimulatedLoaded;
    }

    public static boolean isCreateLoaded() {
        if (cachedCreateLoaded == null) {
            cachedCreateLoaded = isModLoadedSafe(MOD_CREATE);
        }
        return cachedCreateLoaded;
    }

    public static boolean isCorpseLoaded() {
        if (cachedCorpseLoaded == null) {
            cachedCorpseLoaded = isModLoadedSafe(MOD_CORPSE);
        }
        return cachedCorpseLoaded;
    }

    public static boolean isCpmLoaded() {
        if (cachedCpmLoaded == null) {
            cachedCpmLoaded = isModLoadedSafe(MOD_CPM);
        }
        return cachedCpmLoaded;
    }

    /**
     * Checks via reflection whether an Iris / Oculus shader pack is currently active in the render pipeline.
     */
    public static boolean isShaderPackInUse() {
        if (!irisReflectionInitialized) {
            irisReflectionInitialized = true;
            try {
                Class<?> irisApiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Method getInstance = irisApiClass.getMethod("getInstance");
                irisApiInstance = getInstance.invoke(null);
                irisIsShaderPackInUseMethod = irisApiClass.getMethod("isShaderPackInUse");
            } catch (Throwable ignored) {
                irisApiInstance = null;
                irisIsShaderPackInUseMethod = null;
            }
        }
        if (irisApiInstance != null && irisIsShaderPackInUseMethod != null) {
            try {
                Object res = irisIsShaderPackInUseMethod.invoke(irisApiInstance);
                return Boolean.TRUE.equals(res);
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    /**
     * Checks if MaxHenkel's Corpse mod ("corpse:corpse") has already spawned a corpse entity at the given death position,
     * allowing our 30-second ragdoll system to attach its arterial blood fountain & severed head to the Corpse entity
     * without rendering a duplicate body mesh.
     */
    public static boolean hasCorpseModEntityAt(Level level, double x, double y, double z) {
        if (level == null || !isCorpseLoaded()) {
            return false;
        }
        ResourceLocation corpseId = ResourceLocation.fromNamespaceAndPath(MOD_CORPSE, "corpse");
        AABB box = new AABB(x - 2.2D, y - 1.5D, z - 2.2D, x + 2.2D, y + 2.0D, z + 2.2D);
        List<Entity> entities = level.getEntities((Entity) null, box, e -> {
            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
            return corpseId.equals(key) || e.getClass().getName().startsWith("de.maxhenkel.corpse.");
        });
        return !entities.isEmpty();
    }
}
