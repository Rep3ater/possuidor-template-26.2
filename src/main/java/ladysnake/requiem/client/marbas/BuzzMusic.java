package ladysnake.requiem.client.marbas;

import ladysnake.requiem.common.entity.effect.UnsteadyAimStatusEffect;
import ladysnake.requiem.common.sound.RequiemSoundEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.SelectMusicEvent;

public final class BuzzMusic {
    private static LocalPlayer listener;
    private static Track track;
    private static int retryDelay;

    private BuzzMusic() {}

    public static void tick(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (listener != player) {
            stop(minecraft);
            listener = player;
        }
        if (player == null || player.isSpectator() || !player.isAlive()
            || minecraft.options.getSoundSourceVolume(SoundSource.MUSIC) <= 0
            || minecraft.options.getSoundSourceVolume(SoundSource.MASTER) <= 0) {
            stop(minecraft);
            return;
        }

        var sounds = minecraft.getSoundManager();
        if (track != null && (track.isStopped() || !sounds.isActive(track))) {
            track = null;
        }
        if (retryDelay > 0) {
            retryDelay--;
        }
        int level = UnsteadyAimStatusEffect.intensity(player);
        if (track == null) {
            if (level == 0 || retryDelay > 0) return;

            track = new Track();
            sounds.play(track);
            if (!sounds.isActive(track)) {
                track = null;
                retryDelay = 20;
                return;
            }
        }
        track.targetVolume = level > 0 ? (float) (0.17 + 0.14 * Math.log(level)) : 0;
    }

    public static void selectMusic(SelectMusicEvent event) {
        if (track != null && !track.isStopped() && Minecraft.getInstance().getSoundManager().isActive(track)) {
            event.setMusic(null);
        }
    }

    public static void stop(Minecraft minecraft) {
        if (track != null) {
            minecraft.getSoundManager().stop(track);
            track = null;
        }
        retryDelay = 0;
        listener = null;
    }

    private static final class Track extends AbstractTickableSoundInstance {
        private float targetVolume;

        private Track() {
            super(RequiemSoundEvents.BUZZ_REGGAE, SoundSource.MUSIC, SoundInstance.createUnseededRandom());
            attenuation = Attenuation.NONE;
            relative = true;
            looping = true;
            volume = 0.005F;
        }

        @Override
        public void tick() {
            volume = Mth.approach(volume, targetVolume, targetVolume > 0 ? 0.04F : 0.022F);
            if (volume <= 0) stop();
        }
    }
}
