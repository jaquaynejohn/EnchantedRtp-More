package me.enchanted.rtp;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.Set;

/** Chat, title, action bar and sound helpers. Text uses legacy § colour codes. */
public final class Msg {
    private Msg() {}

    private static final char[] SHIMMER = {'2', 'a', 'a', 'f', 'a', 'a'};

    public static Component c(String s) { return Component.literal(s); }
    public static void send(ServerPlayer p, String s) { p.sendSystemMessage(c(s)); }
    public static void send(ServerPlayer p, Component c) { p.sendSystemMessage(c); }
    public static void bar(ServerPlayer p, String s) { p.connection.send(new ClientboundSetActionBarTextPacket(c(s))); }

    /** Times are in ticks. */
    public static void title(ServerPlayer p, String title, String sub, int in, int stay, int out) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(in, stay, out));
        p.connection.send(new ClientboundSetSubtitleTextPacket(c(sub)));
        p.connection.send(new ClientboundSetTitleTextPacket(c(title)));
    }

    /** Accepts either a SoundEvent or a Holder<SoundEvent> (SoundEvents constants are a mix). */
    public static void sound(ServerPlayer p, Object ev, float vol, float pitch) {
        SoundEvent e = ev instanceof Holder<?> h ? (SoundEvent) h.value() : (SoundEvent) ev;
        p.playNotifySound(e, SoundSource.PLAYERS, vol, pitch);
    }

    /** Animated green shimmer: call every few ticks with an increasing t. */
    public static String shimmer(String text, int t) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            b.append('§').append(SHIMMER[Math.floorMod(i - t, SHIMMER.length)]).append("§l").append(text.charAt(i));
        }
        return b.toString();
    }

    public static Component button(String text, String command, String hover) {
        return c(text).withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(c(hover))));
    }

    public static void tp(ServerPlayer p, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        p.teleportTo(level, x, y, z, Set.of(), yaw, pitch, true);
    }

    public static String name(ServerPlayer p) { return p.getName().getString(); }
}
