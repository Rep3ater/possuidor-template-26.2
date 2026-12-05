package ladysnake.requiem.common.locki;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * World-level storage for Haures' dimension comportment configurations.
 */
public final class HauresDimensionSavedData extends SavedData {
    private static final String DATA_KEY = "requiem_haures_dimension_comportment";
    private final Map<String, HauresDimensionConfig> configs = new HashMap<>();

    public HauresDimensionSavedData() {}

    public static HauresDimensionSavedData get(ServerLevel level) {
        ServerLevel overworld = level.getServer().overworld();
        return overworld.getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(
                HauresDimensionSavedData::new,
                HauresDimensionSavedData::load
            ),
            DATA_KEY
        );
    }

    public static HauresDimensionSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        HauresDimensionSavedData data = new HauresDimensionSavedData();
        if (tag.contains("dimensions", Tag.TAG_LIST)) {
            ListTag list = tag.getList("dimensions", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                HauresDimensionConfig cfg = HauresDimensionConfig.fromNbt(entry);
                data.configs.put(cfg.dimensionId(), cfg);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (HauresDimensionConfig cfg : this.configs.values()) {
            list.add(cfg.toNbt());
        }
        tag.put("dimensions", list);
        return tag;
    }

    public HauresDimensionConfig getConfig(String dimensionId) {
        return this.configs.computeIfAbsent(dimensionId, HauresDimensionConfig::createDefault);
    }

    public void setConfig(HauresDimensionConfig config) {
        this.configs.put(config.dimensionId(), config);
        this.setDirty();
    }

    public Map<String, HauresDimensionConfig> getAllConfigs() {
        return this.configs;
    }
}
