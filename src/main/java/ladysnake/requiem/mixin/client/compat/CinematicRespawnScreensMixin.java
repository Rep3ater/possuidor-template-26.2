package ladysnake.requiem.mixin.client.compat;

import ladysnake.requiem.client.god.AmonPastClient;
import ladysnake.requiem.client.locki.PhenexDeathClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.gamev.cinematic_respawn.client.RespawnScreens", remap = false)
abstract class CinematicRespawnScreensMixin {
    @Inject(method = "interceptScreenChange(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/screens/Screen;)Z",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void requiem$showRewindDeathScreen(Minecraft minecraft, Screen screen, CallbackInfoReturnable<Boolean> cir) {
        if (minecraft != null && screen instanceof DeathScreen
                && (AmonPastClient.shouldKeepDeathScreen(minecraft.player) || PhenexDeathClient.shouldKeepDeathScreen(minecraft.player))) {
            cir.setReturnValue(false);
        }
    }
}
