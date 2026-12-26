package com.example.softsnow;

import net.fabricmc.fabric.api.client.particle.v1.FabricSpriteProvider;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/** Плоский отпечаток, лежит ровно там, где наступили. */
public class FootprintParticle extends SingleQuadParticle {
    private final float yaw;

    private FootprintParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites,
                              boolean right, float yaw) {
        super(level, x, y, z, sprites.get(right ? 1 : 0, 1));
        this.yaw = yaw;
        this.quadSize = 0.13F;
        this.gravity = 0;
        this.hasPhysics = false;
        this.lifetime = Config.get().printSeconds * 20;
    }

    @Override
    public void tick() {
        if (age++ >= lifetime) {
            remove();
        } else if (lifetime - age < 40) {
            setAlpha((lifetime - age) / 40F);
        }
    }

    @Override
    public SingleQuadParticle.FacingCameraMode getFacingCameraMode() {
        // кладём квадрат на землю и поворачиваем по направлению шага
        return (rotation, camera, partialTick) ->
                rotation.rotationY((float) Math.PI - yaw).rotateX((float) -Math.PI / 2);
    }

    @Override
    protected SingleQuadParticle.Layer getLayer() {
        return SingleQuadParticle.Layer.TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(FabricSpriteProvider sprites) {
            this.sprites = sprites;
        }

        // xSpeed: 1 = правая нога, ySpeed: направление шага в радианах
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed, RandomSource random) {
            return new FootprintParticle(level, x, y, z, sprites, xSpeed > 0, (float) ySpeed);
        }
    }
}
