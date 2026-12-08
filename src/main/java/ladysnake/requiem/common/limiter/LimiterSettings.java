package ladysnake.requiem.common.limiter;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;

public final class LimiterSettings extends SavedData {
    private static final String DATA_ID = "requiem_limiters";
    private static final Factory<LimiterSettings> FACTORY = new Factory<>(LimiterSettings::new, LimiterSettings::load);

    public enum IntParam {
        REBIRTH_DISTANCE("rebirth_distance_blocks", "Phenex: Distância de Renascer", "blocos", 2000, 250, 10000, 250),
        SOUL_FLEE_CHUNKS("soul_flee_chunks", "Phenex: Raio de Fuga das Almas", "chunks", 2, 1, 8, 1),
        CAT_DURATION_SEC("cat_disguise_seconds", "Haures: Duração da Skin de Gato", "s", 60, 15, 600, 15),
        DICE_COOLDOWN_SEC("prince_dice_cooldown_seconds", "Haures: Recarga do Dado do Príncipe", "s", 3, 0, 120, 3),
        STONE_MAX_BOUNCES("flaming_stone_max_bounces", "Phenex: Quiques Máx. da Pedra", "quiques", 6, 1, 15, 1),
        REQUIRE_GOETIC_RANK("require_goetic_rank", "Haures: Exigir Cargo (Duque/Príncipe)", "bool", 1, 0, 1, 1);

        public static final IntParam[] VALUES = values();

        private final String key;
        private final String label;
        private final String unit;
        private final int defaultValue;
        private final int min;
        private final int max;
        private final int step;

        IntParam(String key, String label, String unit, int defaultValue, int min, int max, int step) {
            this.key = key;
            this.label = label;
            this.unit = unit;
            this.defaultValue = defaultValue;
            this.min = min;
            this.max = max;
            this.step = step;
        }

        public String key() { return key; }
        public String label() { return label; }
        public String unit() { return unit; }
        public int defaultValue() { return defaultValue; }
        public int min() { return min; }
        public int max() { return max; }
        public int step() { return step; }

        public int clamp(int value) {
            return Mth.clamp(value, min, max);
        }

        public String formatValue(int value) {
            if ("bool".equals(unit)) {
                return value != 0 ? "Ativo" : "Livre";
            }
            if (this == SOUL_FLEE_CHUNKS) {
                return value + " ch (" + (value * 16) + "m)";
            }
            return value + " " + unit;
        }
    }

    private final CompoundTag enabled = new CompoundTag();
    private final CompoundTag params = new CompoundTag();

    public static LimiterSettings get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    private static LimiterSettings load(CompoundTag tag, HolderLookup.Provider registries) {
        LimiterSettings settings = new LimiterSettings();
        settings.enabled.merge(tag.getCompound("enabled"));
        if (tag.contains("params", Tag.TAG_COMPOUND)) {
            settings.params.merge(tag.getCompound("params"));
        }
        return settings;
    }

    public boolean isEnabled(LimitedAbility ability) {
        if (ability == null) return false;
        if (!enabled.contains(ability.id())) {
            return ability.defaultEnabled();
        }
        return enabled.getBoolean(ability.id());
    }

    public void setEnabled(LimitedAbility ability, boolean allow) {
        if (ability == null || isEnabled(ability) == allow && enabled.contains(ability.id())) return;
        enabled.putBoolean(ability.id(), allow);
        setDirty();
    }

    public int getParam(IntParam param) {
        if (param == null) return 0;
        if (!params.contains(param.key(), Tag.TAG_INT)) {
            return param.defaultValue();
        }
        return param.clamp(params.getInt(param.key()));
    }

    public void setParam(IntParam param, int value) {
        if (param == null) return;
        int clamped = param.clamp(value);
        if (params.contains(param.key(), Tag.TAG_INT) && params.getInt(param.key()) == clamped) return;
        params.putInt(param.key(), clamped);
        setDirty();
    }

    public void stepParam(IntParam param, boolean increment) {
        if (param == null) return;
        int current = getParam(param);
        if ("bool".equals(param.unit())) {
            setParam(param, current == 0 ? 1 : 0);
        } else {
            setParam(param, current + (increment ? param.step() : -param.step()));
        }
    }

    public void setRoleAll(String role, boolean allow) {
        if (role == null) return;
        for (LimitedAbility ability : LimitedAbility.ALL) {
            if (role.equals(ability.role()) && ability.isAvailable()) {
                enabled.putBoolean(ability.id(), allow);
            }
        }
        setDirty();
    }

    public void setAllAvailable(boolean allow) {
        for (LimitedAbility ability : LimitedAbility.ALL) {
            if (ability.isAvailable()) {
                enabled.putBoolean(ability.id(), allow);
            }
        }
        setDirty();
    }

    public void resetDefaults() {
        for (String key : java.util.Set.copyOf(enabled.getAllKeys())) {
            enabled.remove(key);
        }
        for (String key : java.util.Set.copyOf(params.getAllKeys())) {
            params.remove(key);
        }
        setDirty();
    }

    public int getRebirthDistanceBlocks() {
        return getParam(IntParam.REBIRTH_DISTANCE);
    }

    public int getSoulFleeChunks() {
        return getParam(IntParam.SOUL_FLEE_CHUNKS);
    }

    public double getSoulFleeRadiusBlocks() {
        return getSoulFleeChunks() * 16.0D;
    }

    public int getCatDisguiseDurationTicks() {
        return getParam(IntParam.CAT_DURATION_SEC) * 20;
    }

    public int getPrinceDiceCooldownTicks() {
        return getParam(IntParam.DICE_COOLDOWN_SEC) * 20;
    }

    public int getFlamingStoneMaxBounces() {
        return getParam(IntParam.STONE_MAX_BOUNCES);
    }

    public boolean isRequireGoeticRankForHaures() {
        return getParam(IntParam.REQUIRE_GOETIC_RANK) != 0;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("enabled", enabled.copy());
        tag.put("params", params.copy());
        return tag;
    }
}
