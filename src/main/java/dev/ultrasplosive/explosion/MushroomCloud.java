package dev.ultrasplosive.explosion;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

public final class MushroomCloud {
    private static final int LIFETIME_TICKS = 260;
    private static final int EMIT_INTERVAL_TICKS = 4;
    private static final int MAX_CLOUDS_PER_LEVEL = 4;
    private static final double VIEW_DISTANCE = 192.0;
    private static final double STEM_HEIGHT = 32.0;
    private static final double CAP_RADIUS = 17.0;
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
                    }
                    if (age % EMIT_INTERVAL_TICKS == 0) {
                        emit(level, viewers);
                    }
                }
            }
            return age >= LIFETIME_TICKS;
        }

        private void emitShockwave(ServerLevel level, List<ServerPlayer> viewers) {
            double radius = age * 68.0 / 20.0;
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

        private void emit(ServerLevel level, List<ServerPlayer> viewers) {
            double top = Math.min(STEM_HEIGHT, age * 0.40);
            for (int layer = 0; layer < 4; layer++) {
                double height = 2 + Math.max(0, top - 2) * (layer + 0.5) / 4;
                double radius = 1.4 + layer * 0.6;
                double angle = age * 0.08 + layer * 2.2;
                send(level, viewers, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,
                    center.x + Math.cos(angle) * radius,
                    center.y + height,
                    center.z + Math.sin(angle) * radius,
                    5, radius * 0.7, 0.65, 0.007);
            }

            double capRadius = Math.min(CAP_RADIUS, Math.max(0, (age - 24) * 0.14));
            if (capRadius < 1.0) {
                return;
            }
            double capY = center.y + top + 2;
            int rimSegments = Math.max(6, (int) Math.ceil(capRadius * 0.9));
            for (int segment = 0; segment < rimSegments; segment++) {
                double distance = capRadius * (segment % 2 == 0 ? 0.88 : 1.0);
                double angle = segment * 2 * Math.PI / rimSegments + age * 0.025;
                double domeY = capY - 2 + 4 * (1 - distance * distance / (capRadius * capRadius));
                send(level, viewers, ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    center.x + Math.cos(angle) * distance,
                    domeY,
                    center.z + Math.sin(angle) * distance,
                    5, 2.1, 0.9, 0.008);
            }
            int undersideSegments = Math.max(4, rimSegments / 2);
            for (int segment = 0; segment < undersideSegments; segment++) {
                double angle = segment * 2 * Math.PI / undersideSegments + age * 0.03;
                send(level, viewers, ParticleTypes.LARGE_SMOKE,
                    center.x + Math.cos(angle) * capRadius * 0.56,
                    capY - 3,
                    center.z + Math.sin(angle) * capRadius * 0.56,
                    4, 1.6, 0.55, 0.004);
            }
            send(level, viewers, ParticleTypes.CLOUD,
                center.x, capY + 2.5, center.z,
                8, capRadius * 0.4, 1.0, 0.004);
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
