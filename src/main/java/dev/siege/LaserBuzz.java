package dev.siege;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import javax.sound.sampled.AudioFormat;
import java.nio.*;
import java.util.concurrent.CompletableFuture;

final class LaserBuzz extends AbstractTickableSoundInstance {
    private final AbstractClientPlayer player;
    private final Client.Beam beam;

    LaserBuzz(AbstractClientPlayer player, Client.Beam beam) {
        super(Siege.LASER.get(),SoundSource.PLAYERS,RandomSource.create());
        this.player=player;
        this.beam=beam;
        looping=true;
        volume=.55f;
        follow();
    }

    private void follow() {
        x=player.getX();
        y=player.getEyeY();
        z=player.getZ();
    }

    @Override public void tick() {
        if (beam.remaining<=0 || player.isRemoved() || player.level()!=Minecraft.getInstance().level) {
            stop();
            return;
        }
        follow();
        volume=beam.remaining==1?.2f:.55f;
    }

    // The streamed sound entry supplies attenuation and subtitles. Generate the PCM locally.
    @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean loop) {
        return CompletableFuture.completedFuture(new BuzzStream());
    }

    static final class BuzzStream implements AudioStream {
        static final int RATE=24000;
        static final AudioFormat FORMAT=new AudioFormat(RATE,16,1,true,false);
        private final java.util.Random noise=new java.util.Random();
        private int index;
        private double previous;

        public AudioFormat getFormat() { return FORMAT; }
        public ByteBuffer read(int bytes) {
            ByteBuffer pcm=ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
            while (pcm.remaining()>=2) {
                double t=2*Math.PI*index/RATE;
                double pulse=.65+.35*Math.sin(118*t+.45*Math.sin(9*t));
                double carrier=Math.sin(810*t+1.6*Math.sin(236*t)+.5*Math.sin(12*t));
                double r=noise.nextDouble()*2-1;
                double sample=pulse*(.29*carrier+.17*Math.sin(1620*t)+.15*(r-previous))+.13*Math.sin(236*t);
                previous=r;
                pcm.putShort((short)(sample*30000));
                index=(index+1)%RATE;
            }
            return pcm.flip();
        }
        public void close() {}
    }
}
