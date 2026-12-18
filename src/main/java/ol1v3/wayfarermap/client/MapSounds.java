package ol1v3.wayfarermap.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import ol1v3.wayfarermap.WayfarerMap;

/** Paper, quill and wind: the game's own recordings, put together in {@code sounds.json}. Nothing is bundled. */
public final class MapSounds {
    private static Wind wind;

    private MapSounds() {
    }

    private static SoundEvent event(String name) {
        return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, name));
    }

    private static void play(String name, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Holder.direct(event(name)), pitch + (float) (Math.random() - 0.5) * 0.12f, volume));
    }

    /** A sheet unfolded: two rustles, the second lower. */
    public static void open() {
        play("open", 0.82f, 0.75f);
        play("open", 0.62f, 0.4f);
    }

    public static void close() {
        play("close", 0.95f, 0.55f);
        play("open", 1.05f, 0.4f);
    }

    public static void quill() {
        play("quill", 1.15f, 0.6f);
    }

    public static void strike() {
        play("quill", 1.5f, 0.55f);
    }

    public static void ping() {
        play("ping", 1.1f, 0.6f);
    }

    /** The air rushing past during the dive; its strength follows {@link Dive#wind}. */
    public static void wind() {
        if (wind != null && !wind.isStopped()) return;
        wind = new Wind();
        Minecraft.getInstance().getSoundManager().play(wind);
    }

    private static final class Wind extends AbstractTickableSoundInstance {
        Wind() {
            super(event("wind"), SoundSource.UI, SoundInstance.createUnseededRandom());
            looping = true;
            delay = 0;
            volume = 0.01f;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override
        public void tick() {
            float target = Dive.wind() * 0.3f;
            volume += (target - volume) * 0.6f;
            pitch = 1.1f + volume;
            if (target <= 0 && volume < 0.01f) stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
