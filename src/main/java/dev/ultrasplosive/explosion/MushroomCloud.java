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
    private static final int EMIT_INTERVAL_TICKS = 1;
    private static final int MAX_CLOUDS_PER_LEVEL = 4;
    private static final int PARTICLES_PER_TICK = 320;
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

        int count = clouds.size();
        int perCloud = PARTICLES_PER_TICK / count;
        int extra = PARTICLES_PER_TICK % count;
        int index = 0;
        for (Iterator<Cloud> iterator = clouds.iterator(); iterator.hasNext();) {
            int budget = perCloud + (index++ < extra ? 1 : 0);
            if (iterator.next().tick(level, budget)) {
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
        private int remainingBudget;

        private Cloud(Vec3 center) {
            this.center = center;
        }

        private boolean tick(ServerLevel level, int budget) {
            age++;
            if (age % EMIT_INTERVAL_TICKS == 0) {
                List<ServerPlayer> viewers = level.players().stream()
                    .filter(player -> player.position().distanceToSqr(center) <= VIEW_DISTANCE * VIEW_DISTANCE)
                    .toList();
                if (!viewers.isEmpty()) {
                    int fadeBudget = Math.max(1, (int) (budget * Math.min(1.0, (LIFETIME_TICKS - age) / 60.0)));
                    remainingBudget = fadeBudget;
                    int waveBudget = age <= 20 ? fadeBudget / 3 : 0;
                    int smokeBudget = fadeBudget - waveBudget;
                    if (age <= 20) {
                        emitShockwave(level, viewers, waveBudget);
                        pushPlayers(viewers);
                    }
                    emitSmoke(level, viewers, smokeBudget);
                }
            }
            return age >= LIFETIME_TICKS;
        }

        private void emitShockwave(ServerLevel level, List<ServerPlayer> viewers, int budget) {
            if (budget == 0) {
                return;
            }
            int remaining = budget;
            if (age == 1 && remaining >= 2) {
                send(level, viewers, ParticleTypes.FLASH, center.x, center.y + 1, center.z,
                    1, 0, 0, 0, 0);
                send(level, viewers, ParticleTypes.EXPLOSION_EMITTER, center.x, center.y + 1, center.z,
                    1, 0, 0, 0, 0);
                remaining -= 2;
            }
            double radius = age * SHOCKWAVE_RADIUS / 20.0;
            int segments = Math.max(6, Math.min(16, remaining / 5));
            for (int segment = 0; segment < segments && remaining > 0; segment++) {
                double angle = segment * 2 * Math.PI / segments;
                double x = center.x + Math.cos(angle) * radius;
                double z = center.z + Math.sin(angle) * radius;
                int count = Math.min(remaining, Math.min(8, Math.max(2, remaining / (segments - segment))));
                send(level, viewers, ParticleTypes.CLOUD, x, center.y + 0.7, z,
                    count, 3.0, 1.0, 0.035);
                remaining -= count;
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

        private void emitSmoke(ServerLevel level, List<ServerPlayer> viewers, int budget) {
            if (budget <= 0) {
                return;
            }
            double top = Math.min(STEM_HEIGHT, age * 0.55);
            double capRadius = Math.min(CAP_RADIUS, Math.max(0, (age - 20) * 0.24));
            boolean fireball = age < 20;
            int stemBudget = (int) (budget * (fireball ? 0.55 : 0.50));
            int remaining = budget - stemBudget;
            emitStem(level, viewers, top, stemBudget);
            if (fireball) {
                emitFireball(level, viewers, remaining);
            } else if (capRadius >= 1.0) {
                emitCap(level, viewers, top, capRadius, remaining);
            } else {
                emitStem(level, viewers, top, remaining);
            }
        }

        private void emitStem(ServerLevel level, List<ServerPlayer> viewers, double top, int budget) {
            int anchorsPerBand = budget >= 100 ? 2 : 1;
            int groupsLeft = 9 * anchorsPerBand;
            int remaining = budget;
            for (int band = 0; band < 9 && remaining > 0; band++) {
                double fraction = (band + 0.5) / 9.0;
                double height = 1.5 + top * fraction;
                double bandRadius = 3.0 + 2.8 * Math.sin(Math.PI * fraction) + fraction * 1.5;
                for (int anchor = 0; anchor < anchorsPerBand && remaining > 0; anchor++) {
                    double radius = bandRadius * Math.sqrt(level.random.nextDouble());
                    double angle = level.random.nextDouble() * 2 * Math.PI;
                    int count = batchCount(remaining, groupsLeft--);
                    SimpleParticleType type = band % 3 == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.LARGE_SMOKE;
                    send(level, viewers, type,
                        center.x + Math.cos(angle) * radius,
                        center.y + height,
                        center.z + Math.sin(angle) * radius,
                        count, bandRadius * 0.48, Math.max(0.65, top / 36), 0.009);
                    remaining -= count;
                }
            }
        }

        private void emitFireball(ServerLevel level, List<ServerPlayer> viewers, int budget) {
            int remaining = budget;
            for (int group = 0; group < 8 && remaining > 0; group++) {
                double radius = 9.0 * Math.sqrt(level.random.nextDouble());
                double angle = level.random.nextDouble() * 2 * Math.PI;
                int count = batchCount(remaining, 8 - group);
                send(level, viewers, group % 3 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME,
                    center.x + Math.cos(angle) * radius,
                    center.y + 1.2 + level.random.nextDouble() * 3,
                    center.z + Math.sin(angle) * radius,
                    count, 2.0, 1.5, 0.08);
                remaining -= count;
            }
        }

        private void emitCap(ServerLevel level, List<ServerPlayer> viewers, double top, double radius, int budget) {
            int remaining = budget;
            double capY = center.y + top + 2;
            int shellGroups = budget >= 100 ? 8 : 4;
            int interiorGroups = budget >= 100 ? 4 : 2;
            int curls = budget >= 100 ? 4 : 2;
            int groupsLeft = shellGroups + interiorGroups + 1;
            // Volume scatter: sqrt(random) gives uniform coverage over each disk.
            for (int group = 0; group < shellGroups && remaining > curls; group++) {
                double distance = radius * Math.sqrt(0.4 + 0.6 * level.random.nextDouble());
                double angle = level.random.nextDouble() * 2 * Math.PI;
                double domeY = capY - 3 + 7 * (1 - distance * distance / (radius * radius));
                int count = batchCount(remaining - curls, groupsLeft--);
                send(level, viewers, group % 4 == 0 ? ParticleTypes.CLOUD : ParticleTypes.LARGE_SMOKE,
                    center.x + Math.cos(angle) * distance, domeY, center.z + Math.sin(angle) * distance,
                    count, 2.8, 1.2, 0.006);
                remaining -= count;
            }
            for (int group = 0; group < interiorGroups && remaining > curls; group++) {
                double distance = radius * 0.75 * Math.sqrt(level.random.nextDouble());
                double angle = level.random.nextDouble() * 2 * Math.PI;
                int count = batchCount(remaining - curls, groupsLeft--);
                send(level, viewers, group % 2 == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.LARGE_SMOKE,
                    center.x + Math.cos(angle) * distance, capY + 2, center.z + Math.sin(angle) * distance,
                    count, 2.6, 1.5, 0.006);
                remaining -= count;
            }
            if (remaining > curls) {
                int count = Math.min(remaining - curls, 18);
                send(level, viewers, ParticleTypes.CLOUD, center.x, capY + 4, center.z,
                    count, radius * 0.4, 1.3, 0.004);
                remaining -= count;
            }
            // Count=0 is vanilla's single-particle directional-velocity mode.
            for (int group = 0; group < curls && remaining > 0; group++) {
                double angle = age * 0.055 + group * 2 * Math.PI / curls;
                double distance = radius * 0.9;
                send(level, viewers, ParticleTypes.LARGE_SMOKE,
                    center.x + Math.cos(angle) * distance, capY - 2, center.z + Math.sin(angle) * distance,
                    0, Math.cos(angle) * 0.14, -0.06, Math.sin(angle) * 0.14, 1.0);
                remaining--;
            }
        }

        private static int batchCount(int remaining, int groupsLeft) {
            return Math.min(18, Math.max(1, (remaining + groupsLeft - 1) / groupsLeft));
        }

        private void send(
            ServerLevel level, List<ServerPlayer> viewers, SimpleParticleType type,
            double x, double y, double z, int count, double horizontalSpread, double verticalSpread, double speed
        ) {
            send(level, viewers, type, x, y, z, count,
                horizontalSpread, verticalSpread, horizontalSpread, speed);
        }

        private void send(
            ServerLevel level, List<ServerPlayer> viewers, SimpleParticleType type,
            double x, double y, double z, int count, double xOffset, double yOffset, double zOffset, double speed
        ) {
            if (remainingBudget == 0) {
                return;
            }
            // Vanilla's count=0 sends one directional particle; budget it as one.
            if (count > 0) {
                count = Math.min(count, remainingBudget);
            }
            remainingBudget -= Math.max(count, 1);
            for (ServerPlayer player : viewers) {
                level.sendParticles(player, type, true, x, y, z, count, xOffset, yOffset, zOffset, speed);
            }
        }
    }
}
