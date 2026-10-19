package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.detonation.NukeSettings;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * A nuke has just gone off here: every client in the level draws its fireball and mushroom cloud into the sky, where
 * they stand over the horizon from further away than the particle cloud reaches. A Sundial-class blast gets the
 * cloud that towers over the whole dimension.
 */
public record SkyPlumePayload(double x, double y, double z, float yield, boolean sundial) implements CustomPacketPayload {
    public static final Type<SkyPlumePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "sky_plume"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SkyPlumePayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.DOUBLE, SkyPlumePayload::x,
        ByteBufCodecs.DOUBLE, SkyPlumePayload::y,
        ByteBufCodecs.DOUBLE, SkyPlumePayload::z,
        ByteBufCodecs.FLOAT, SkyPlumePayload::yield,
        ByteBufCodecs.BOOL, SkyPlumePayload::sundial,
        SkyPlumePayload::new
    );

    public static SkyPlumePayload of(Vec3 center, NukeSettings settings) {
        return new SkyPlumePayload(center.x, center.y, center.z, (float) settings.yield(), settings.yield() >= NukeSettings.SUNDIAL_YIELD);
    }

    @Override
    public Type<SkyPlumePayload> type() {
        return TYPE;
    }
}
