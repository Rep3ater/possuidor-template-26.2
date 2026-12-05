package baritone.api.fakeplayer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public final class ClientPlayerShellHelper {
    public static Player createClientShell(Level level) {
        if (level instanceof ClientLevel clientLevel) {
            return new ClientPlayerShellEntity(clientLevel, FakePlayers.generateGameProfile());
        }
        return null;
    }
}
