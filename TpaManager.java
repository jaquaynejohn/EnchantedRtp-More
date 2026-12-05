package me.enchanted.rtp;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;

import java.util.*;

/** /tpa, /tpahere, /tpaccept, /tpdeny, /tpcancel with click buttons and a teleport warmup. */
public final class TpaManager {
    private record Req(UUID from, UUID to, boolean here, int expires) {}

    private static final class Warm { UUID id, dest; Pos start; int ticks, total; }

    private final Map<UUID, LinkedHashMap<UUID, Req>> incoming = new HashMap<>(); // target -> (sender -> request)
    private final Map<UUID, UUID> outgoing = new HashMap<>();                    // sender -> target
    private final Map<UUID, Warm> warmups = new HashMap<>();
    private int tick;

    private ServerPlayer pl(UUID id) { return EnchantedRtp.SERVER.getPlayerList().getPlayer(id); }

    public void request(ServerPlayer from, ServerPlayer to, boolean here) {
        if (to.getUUID().equals(from.getUUID())) { Msg.send(from, "§cYou can't teleport to yourself."); return; }
        if (EnchantedRtp.QUEUE.inDuel(from.getUUID()) || EnchantedRtp.QUEUE.inDuel(to.getUUID())) {
            Msg.send(from, "§cYou can't send requests while someone is in a duel."); return;
        }
        removeOutgoing(from.getUUID());
        Req req = new Req(from.getUUID(), to.getUUID(), here, tick + Cfg.I.tpaTimeout * 20);
        incoming.computeIfAbsent(to.getUUID(), k -> new LinkedHashMap<>()).put(from.getUUID(), req);
        outgoing.put(from.getUUID(), to.getUUID());

        Msg.send(from, Component.literal("§aTeleport request sent to §f" + Msg.name(to) + "§a. Expires in §f" + Cfg.I.tpaTimeout + "s§a. ")
                .append(Msg.button("§c§l[CANCEL]", "/tpcancel", "§cCancel request")));
        Msg.send(to, Component.literal("§f" + Msg.name(from) + "§a " + (here ? "wants you to teleport to them" : "wants to teleport to you") + ". ")
                .append(Msg.button("§a§l[ACCEPT]", "/tpaccept " + Msg.name(from), "§aAccept"))
                .append(Component.literal(" "))
                .append(Msg.button("§c§l[DENY]", "/tpdeny " + Msg.name(from), "§cDeny")));
        Msg.sound(to, SoundEvents.NOTE_BLOCK_PLING, 1f, 1.6f);
        Msg.bar(to, "§aTeleport request from §f" + Msg.name(from));
    }

    private Req pick(ServerPlayer target, ServerPlayer from) {
        LinkedHashMap<UUID, Req> m = incoming.get(target.getUUID());
        if (m == null) return null;
        m.values().removeIf(r -> r.expires() < tick);
        if (m.isEmpty()) return null;
        if (from != null) return m.get(from.getUUID());
        Req last = null;
        for (Req r : m.values()) last = r;
        return last;
    }

    private void consume(Req r) {
        LinkedHashMap<UUID, Req> m = incoming.get(r.to());
        if (m != null) m.remove(r.from());
        outgoing.remove(r.from(), r.to());
    }

    public void accept(ServerPlayer target, ServerPlayer from) {
        Req r = pick(target, from);
        if (r == null) { Msg.send(target, "§cYou have no pending teleport request" + (from != null ? " from that player" : "") + "."); return; }
        consume(r);
        ServerPlayer sender = pl(r.from());
        if (sender == null) { Msg.send(target, "§cThat player is no longer online."); return; }
        Msg.send(target, "§aAccepted §f" + Msg.name(sender) + "§a's request.");
        Msg.send(sender, "§f" + Msg.name(target) + "§a accepted your request!");
        if (r.here()) warmup(target, sender); else warmup(sender, target);
    }

    public void deny(ServerPlayer target, ServerPlayer from) {
        Req r = pick(target, from);
        if (r == null) { Msg.send(target, "§cYou have no pending teleport request" + (from != null ? " from that player" : "") + "."); return; }
        consume(r);
        Msg.send(target, "§cRequest denied.");
        ServerPlayer sender = pl(r.from());
        if (sender != null) Msg.send(sender, "§f" + Msg.name(target) + "§c denied your teleport request.");
    }

    public void cancel(ServerPlayer sender) {
        if (removeOutgoing(sender.getUUID())) Msg.send(sender, "§cTeleport request cancelled.");
        else Msg.send(sender, "§cYou have no outgoing request.");
    }

    private boolean removeOutgoing(UUID sender) {
        UUID target = outgoing.remove(sender);
        if (target == null) return false;
        LinkedHashMap<UUID, Req> m = incoming.get(target);
        if (m != null) m.remove(sender);
        return true;
    }

    private void warmup(ServerPlayer mover, ServerPlayer dest) {
        Warm w = new Warm();
        w.id = mover.getUUID(); w.dest = dest.getUUID();
        w.start = Pos.of(mover);
        w.total = Cfg.I.tpaWarmup * 20;
        warmups.put(w.id, w);
        Msg.send(mover, "§aTeleporting to §f" + Msg.name(dest) + "§a in §f" + Cfg.I.tpaWarmup + "s§a. §7Don't move!");
    }

    private static final String[] SPIN = {"◐", "◓", "◑", "◒"};

    public void tick(MinecraftServer server) {
        tick++;
        for (Warm w : new ArrayList<>(warmups.values())) {
            ServerPlayer m = pl(w.id), d = pl(w.dest);
            if (m == null || d == null) { warmups.remove(w.id); continue; }
            if (m.level() != w.start.level() || m.distanceToSqr(w.start.x(), w.start.y(), w.start.z()) > 0.3) {
                warmups.remove(w.id);
                Msg.send(m, "§cTeleport cancelled — you moved.");
                Msg.bar(m, "§cTeleport cancelled");
                continue;
            }
            if (w.ticks >= w.total) {
                warmups.remove(w.id);
                Msg.tp(m, (ServerLevel) d.level(), d.getX(), d.getY(), d.getZ(), m.getYRot(), m.getXRot());
                Msg.sound(m, SoundEvents.ENDERMAN_TELEPORT, 1f, 1f);
                Msg.title(m, "§a§lTeleported!", "§7to §f" + Msg.name(d), 5, 30, 10);
                continue;
            }
            if (w.ticks % 5 == 0) {
                int left = (int) Math.ceil((w.total - w.ticks) / 20.0);
                Msg.bar(m, "§a" + SPIN[(w.ticks / 5) % 4] + " Teleporting in §f§l" + left + "s");
            }
            w.ticks++;
        }
        if (tick % 20 == 0) { // expire old requests and tell the sender
            for (var entry : incoming.entrySet()) {
                entry.getValue().values().removeIf(r -> {
                    if (r.expires() >= tick) return false;
                    outgoing.remove(r.from(), r.to());
                    ServerPlayer f = pl(r.from()), t = pl(r.to());
                    if (f != null) Msg.send(f, "§cYour teleport request to §f" + (t != null ? Msg.name(t) : "that player") + "§c expired.");
                    return true;
                });
            }
        }
    }

    public void onDamage(LivingEntity e) {
        if (e instanceof ServerPlayer p && warmups.remove(p.getUUID()) != null) {
            Msg.send(p, "§cTeleport cancelled — you took damage.");
        }
    }

    public void onQuit(ServerPlayer p) {
        UUID id = p.getUUID();
        removeOutgoing(id);
        incoming.remove(id);
        warmups.remove(id);
    }
}
