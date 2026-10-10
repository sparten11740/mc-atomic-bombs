package dev.ultrasplosive.explosion;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

public final class MushroomCloud {
    private static final int LIFETIME_TICKS = 320;
    private static final int EMIT_INTERVAL_TICKS = 4;
    private static final int MAX_CLOUDS_PER_LEVEL = 4;
    private static final double VIEW_DISTANCE = 192.0;
    private static final double STEM_HEIGHT = 64.0;
    private static final double CAP_RADIUS = 30.0;
        private static final double SHOCKWAVE_RADIUS = 80.0;
    private static final Map<ServerLevel, List<Cloud>> ACTIVE = new IdentityHashMap<>();

    private MushroomCloud() {
    }

    public static void start(ServerLevel level, Vec3 center) {
        List<Cloud> clouds = ACTIVE.computeIfAbsent(level, ignored -> new ArrayList<>());
        if (clouds.size() < MAX_CLOUDS_PER_LEVEL) {
            clouds.add(new Cloud(center));
        }
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        List<Cloud> clouds = ACTIVE.get(level);
        if (clouds == null) {
            return;
        }

        for (Iterator<Cloud> iterator = clouds.iterator(); iterator.hasNext();) {
            if (iterator.next().tick(level)) {
                iterator.remove();
            }
        }
        if (clouds.isEmpty()) {
            ACTIVE.remove(level);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ACTIVE.remove(level);
        }
    }

    private static final class Cloud {
        private final Vec3 center;
        private final Set<UUID> pushedPlayers = new HashSet<>();
        private int age;

        private Cloud(Vec3 center) {
            this.center = center;
        }

        private boolean tick(ServerLevel level) {
            age++;
            if (age <= 20 || age % EMIT_INTERVAL_TICKS == 0) {
                List<ServerPlayer> viewers = level.players().stream()
                    .filter(player -> player.position().distanceToSqr(center) <= VIEW_DISTANCE * VIEW_DISTANCE)
                    .toList();
                if (!viewers.isEmpty()) {
                    if (age <= 20) {
                        emitShockwave(level, viewers);
                        pushPlayers(viewers);
                    }
                    if (age % EMIT_INTERVAL_TICKS == 0) {
                        emit(level, viewers);
                    }
                }
            }
            return age >= LIFETIME_TICKS;
        }

        private void emitShockwave(ServerLevel level, List<ServerPlayer> viewers) {
            double radius = age * SHOCKWAVE_RADIUS / 20.0;
            for (int segment = 0; segment < 24; segment++) {
                double angle = segment * Math.PI / 12;
                double x = center.x + Math.cos(angle) * radius;
                double z = center.z + Math.sin(angle) * radius;
                send(level, viewers, ParticleTypes.CLOUD, x, center.y + 0.7, z,
                    6, 2.5, 1.0, 0.035);
                if (segment % 3 == 0) {
                    send(level, viewers, ParticleTypes.LARGE_SMOKE, x, center.y + 1.1, z,
                        3, 1.5, 0.6, 0.01);
                }
            }
        }

        private void pushPlayers(List<ServerPlayer> viewers) {
            double waveRadius = age * SHOCKWAVE_RADIUS / 20.0;
            for (ServerPlayer player : viewers) {
                double distance = player.position().distanceTo(center);
                if (player.isSpectator() || distance <= 12.0 || distance >= SHOCKWAVE_RADIUS
                    || distance > waveRadius || pushedPlayers.contains(player.getUUID())) {
                    continue;
                }
                double dx = player.getX() - center.x;
                double dz = player.getZ() - center.z;
                double horizontalDistance = Math.hypot(dx, dz);
                if (horizontalDistance < 0.001) {
                    continue;
                }
                pushedPlayers.add(player.getUUID());
                double falloff = 1.0 - distance / SHOCKWAVE_RADIUS;
                double push = 2.3 * falloff;
                player.push(dx / horizontalDistance * push, 0.55 * falloff, dz / horizontalDistance * push);
                player.connection.send(new ClientboundSetEntityMotionPacket(player));
            }
        }

        private void emit(ServerLevel level, List<ServerPlayer> viewers) {
            double top = Math.min(STEM_HEIGHT, age * 0.55);
            for (int layer = 0; layer < 6; layer++) {
                double height = 2 + Math.max(0, top - 2) * (layer + 1) / 6;
                double radius = 2.0 + layer * 0.8;
                double angle = age * 0.08 + layer * 2.2;
                send(level, viewers, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,
                    center.x + Math.cos(angle) * radius,
                    center.y + height,
                    center.z + Math.sin(angle) * radius,
                    12, radius * 0.85, 1.0, 0.007);
            }

            double capRadius = Math.min(CAP_RADIUS, Math.max(0, (age - 20) * 0.24));
            if (capRadius < 1.0) {
                return;
            }
            double capY = center.y + top + 2;
            int rimSegments = Math.max(8, (int) Math.ceil(capRadius * 0.6));
            for (int segment = 0; segment < rimSegments; segment++) {
                double distance = capRadius * (segment % 2 == 0 ? 0.88 : 1.0);
                double angle = segment * 2 * Math.PI / rimSegments + age * 0.025;
                double domeY = capY - 3 + 7 * (1 - distance * distance / (capRadius * capRadius));
                send(level, viewers, ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    center.x + Math.cos(angle) * distance,
                    domeY,
                    center.z + Math.sin(angle) * distance,
                    10, 3.2, 1.5, 0.008);
            }
            int middleSegments = Math.max(6, rimSegments / 2);
            for (int segment = 0; segment < middleSegments; segment++) {
                double angle = segment * 2 * Math.PI / middleSegments + age * 0.02;
                send(level, viewers, ParticleTypes.LARGE_SMOKE,
                    center.x + Math.cos(angle) * capRadius * 0.63,
                    capY + 1,
                    center.z + Math.sin(angle) * capRadius * 0.63,
                    9, 2.6, 1.1, 0.004);
                send(level, viewers, ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    center.x + Math.cos(angle) * capRadius * 0.54,
                    capY - 5,
                    center.z + Math.sin(angle) * capRadius * 0.54,
                    7, 2.6, 0.8, 0.004);
            }
            send(level, viewers, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,
                center.x, capY + 2, center.z,
                14, capRadius * 0.25, 1.5, 0.003);
            send(level, viewers, ParticleTypes.CLOUD,
                center.x, capY + 4, center.z,
                14, capRadius * 0.5, 1.8, 0.004);
        }

        private static void send(
            ServerLevel level, List<ServerPlayer> viewers, SimpleParticleType type,
            double x, double y, double z, int count, double horizontalSpread, double verticalSpread, double speed
        ) {
            for (ServerPlayer player : viewers) {
                level.sendParticles(player, type, true, x, y, z, count,
                    horizontalSpread, verticalSpread, horizontalSpread, speed);
            }
        }
    }
}
