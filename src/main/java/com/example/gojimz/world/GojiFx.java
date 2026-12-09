package com.example.gojimz.world;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server-side visual effects. For now these use vanilla particles; the Bedrock particle files
 * (atomic breath, breath split debris and dust, nuke cloud, shockwave ...) replace them in stage 3b.
 */
public final class GojiFx {
    private GojiFx() {}

    public static void breathSplit(ServerLevel level, double x, double y, double z) {
        level.sendParticles(ParticleTypes.POOF, x, y, z, 3, 0.8D, 0.8D, 0.8D, 0.05D);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, 1, 0.5D, 0.5D, 0.5D, 0.02D);
    }

    public static void nuke(ServerLevel level, int cx, int cy, int cz) {
        double x = cx + 0.5D;
        double z = cz + 0.5D;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(x, cy, z) > 400.0D * 400.0D) {
                continue;
            }
            level.sendParticles(player, ParticleTypes.EXPLOSION_EMITTER, true, x, cy + 4, z, 12, 22.0D, 6.0D, 22.0D, 0.0D);
            level.sendParticles(player, ParticleTypes.FLAME, true, x, cy + 6, z, 400, 24.0D, 10.0D, 24.0D, 0.4D);
            level.sendParticles(player, ParticleTypes.LARGE_SMOKE, true, x, cy + 30, z, 500, 14.0D, 40.0D, 14.0D, 0.15D);
            level.sendParticles(player, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, x, cy + 20, z, 150, 8.0D, 50.0D, 8.0D, 0.05D);
        }
    }
}
