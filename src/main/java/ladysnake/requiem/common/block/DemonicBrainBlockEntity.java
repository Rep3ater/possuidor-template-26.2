package ladysnake.requiem.common.block;

import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Stores the source player and surgery flags of a placed Demonic Brain so breaking it
 * as Phenex can bind extracted souls back to the original live/surgery player.
 */
public class DemonicBrainBlockEntity extends BlockEntity {
    private @Nullable UUID sourceUuid;
    private String sourceName = "";
    private boolean fromLivePlayer;
    private boolean fromMarbasSurgery;
    private boolean activeMinigame;

    public DemonicBrainBlockEntity(BlockPos pos, BlockState state) {
        super(RequiemBlockEntities.DEMONIC_BRAIN, pos, state);
    }

    public void copyFromStack(ItemStack stack) {
        PixelgoreCompat.BrainOrigin origin = PixelgoreCompat.readBrainOrigin(stack);
        this.sourceUuid = origin.sourceUuid();
        this.sourceName = origin.sourceName() == null ? "" : origin.sourceName();
        this.fromLivePlayer = origin.fromLivePlayer();
        this.fromMarbasSurgery = origin.fromMarbasSurgery();
        this.setChanged();
    }

    public PixelgoreCompat.BrainOrigin getOrigin() {
        return new PixelgoreCompat.BrainOrigin(this.sourceUuid, this.sourceName, this.fromLivePlayer, this.fromMarbasSurgery);
    }

    public ItemStack toBrainDropStack() {
        ItemStack stack = PixelgoreCompat.createDemonicBrainFallbackStack();
        if (this.sourceUuid != null || this.fromLivePlayer || this.fromMarbasSurgery) {
            PixelgoreCompat.stampBrainMetadata(stack, this.sourceUuid, this.sourceName, this.fromLivePlayer, this.fromMarbasSurgery);
        }
        return stack;
    }

    public boolean isActiveMinigame() {
        return this.activeMinigame;
    }

    public void setActiveMinigame(boolean activeMinigame) {
        this.activeMinigame = activeMinigame;
        this.setChanged();
    }

    @Override
    protected void loadAdditional(CompoundTag input, HolderLookup.Provider registries) {
        super.loadAdditional(input, registries);
        if (input.hasUUID("source_uuid")) {
            this.sourceUuid = input.getUUID("source_uuid");
        } else {
            this.sourceUuid = null;
        }
        this.sourceName = input.getString("source_name");
        this.fromLivePlayer = input.getBoolean("from_live");
        this.fromMarbasSurgery = input.getBoolean("from_surgery");
    }

    @Override
    protected void saveAdditional(CompoundTag output, HolderLookup.Provider registries) {
        super.saveAdditional(output, registries);
        if (this.sourceUuid != null) {
            output.putUUID("source_uuid", this.sourceUuid);
        }
        if (this.sourceName != null && !this.sourceName.isBlank()) {
            output.putString("source_name", this.sourceName);
        }
        output.putBoolean("from_live", this.fromLivePlayer);
        output.putBoolean("from_surgery", this.fromMarbasSurgery);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
