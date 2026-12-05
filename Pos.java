package me.enchanted.rtp;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** A location with rotation, used to remember where players came from. */
public record Pos(ServerLevel level, double x, double y, double z, float yaw, float pitch) {
    public static Pos of(ServerPlayer p) {
        return new Pos((ServerLevel) p.level(), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
    }

    public void apply(ServerPlayer p) { Msg.tp(p, level, x, y, z, yaw, pitch); }
}
