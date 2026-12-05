package me.enchanted.rtp;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** /rtpq: queue up, get matched, both are RTP'd into the Overworld and fight. The loser drops their loot. */
public final class QueueManager {
    private static final class Duel {
        UUID a, b;
        Pos oa, ob, la, lb;
        boolean started, ended, moved;
        int cd;
        Pos origin(UUID i) { return i.equals(a) ? oa : ob; }
        Pos lock(UUID i) { return i.equals(a) ? la : lb; }
        UUID other(UUID i) { return i.equals(a) ? b : a; }
    }

    private record Ret(UUID id, int due, Pos pos) {}

    private final LinkedHashSet<UUID> queue = new LinkedHashSet<>();
    private final Map<UUID, Duel> duels = new HashMap<>();
    private final Map<UUID, Pos> respawn = new HashMap<>();
    private final List<Ret> returns = new ArrayList<>();
    private int tick;

    public boolean inQueue(UUID id) { return queue.contains(id); }
    public boolean inDuel(UUID id) { return duels.containsKey(id); }

    private ServerPlayer pl(UUID id) { return EnchantedRtp.SERVER.getPlayerList().getPlayer(id); }

    public void toggle(ServerPlayer p) {
        UUID id = p.getUUID();
        if (duels.containsKey(id)) { Msg.send(p, "§cYou are already in a duel!"); return; }
        if (queue.remove(id)) { Msg.send(p, "§cYou left the queue."); Msg.bar(p, "§cLeft queue"); return; }
        queue.add(id);
        Msg.send(p, "§a§lFinding another player... §7(run /rtpq again to leave)");
        Msg.send(p, "§c§lWarning: §7if you die in a duel, §cyou lose your items§7 and the winner can take them.");
        Msg.sound(p, SoundEvents.NOTE_BLOCK_PLING, 1f, 1.5f);
        tryMatch();
    }

    private void tryMatch() {
        while (queue.size() >= 2) {
            Iterator<UUID> it = queue.iterator();
            UUID x = it.next(); it.remove();
            UUID y = it.next(); it.remove();
            ServerPlayer a = pl(x), b = pl(y);
            if (a == null || b == null) {
                if (a != null) queue.add(x);
                if (b != null) queue.add(y);
                continue;
            }
            startDuel(a, b);
        }
    }

    private void startDuel(ServerPlayer a, ServerPlayer b) {
        Duel d = new Duel();
        d.a = a.getUUID(); d.b = b.getUUID();
        d.oa = Pos.of(a); d.ob = Pos.of(b);
        duels.put(d.a, d); duels.put(d.b, d);
        for (ServerPlayer[] pair : new ServerPlayer[][]{{a, b}, {b, a}}) {
            Msg.title(pair[0], "§a§lMATCH FOUND", "§7Opponent: §f" + Msg.name(pair[1]), 5, 40, 10);
            Msg.send(pair[0], "§a§lMatch found! §7You're fighting §f" + Msg.name(pair[1]) + "§7. Finding a battle arena... §cLoser drops everything!");
            Msg.sound(pair[0], SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
        EnchantedRtp.RTP.find(EnchantedRtp.SERVER, RandomTeleport.Mode.OVERWORLD, Cfg.I.duelRadius, spot -> {
            if (d.ended) return;
            ServerPlayer pa = pl(d.a), pb = pl(d.b);
            if (spot == null || pa == null || pb == null) { cancelDuel(d, "§cCouldn't set up the match. Re-queue with §f/rtpq§c."); return; }
            RandomTeleport.Spot s2 = near(spot);
            float yawA = yaw(s2.x() - spot.x(), s2.z() - spot.z());
            float yawB = yaw(spot.x() - s2.x(), spot.z() - s2.z());
            d.la = new Pos(spot.level(), spot.x(), spot.y(), spot.z(), yawA, 0f);
            d.lb = new Pos(s2.level(), s2.x(), s2.y(), s2.z(), yawB, 0f);
            pa.setInvulnerable(true); pb.setInvulnerable(true);
            d.la.apply(pa); d.lb.apply(pb);
            d.moved = true;
        });
    }

    private static float yaw(double dx, double dz) { return (float) Math.toDegrees(Math.atan2(-dx, dz)); }

    private RandomTeleport.Spot near(RandomTeleport.Spot c) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 15; i++) {
            double ang = r.nextDouble() * Math.PI * 2;
            RandomTeleport.Spot s = EnchantedRtp.RTP.surfaceAt(c.level(),
                    (int) (c.x() + Math.cos(ang) * Cfg.I.duelDistance), (int) (c.z() + Math.sin(ang) * Cfg.I.duelDistance));
            if (s != null) return s;
        }
        return new RandomTeleport.Spot(c.level(), c.x() + 3, c.y(), c.z());
    }

    public void tick(MinecraftServer server) {
        tick++;
        if (tick % 4 == 0) {
            for (UUID id : queue) {
                ServerPlayer p = pl(id);
                if (p != null) Msg.bar(p, Msg.shimmer("Finding another player" + ".".repeat((tick / 12) % 4), tick / 4)
                        + " §8| §7" + queue.size() + " in queue");
            }
        }
        for (Duel d : new HashSet<>(duels.values())) {
            if (d.ended || !d.moved || d.started) continue;
            ServerPlayer a = pl(d.a), b = pl(d.b);
            if (a == null || b == null) continue;
            lock(a, d.la); lock(b, d.lb); // frozen during the countdown
            int total = Cfg.I.duelCountdown * 20;
            if (d.cd % 20 == 0 && d.cd < total) {
                int n = (total - d.cd) / 20;
                String col = n > 3 ? "§a" : n > 1 ? "§e" : "§c";
                for (ServerPlayer p : new ServerPlayer[]{a, b}) {
                    Msg.title(p, col + "§l" + n, "§7The fight begins in...", 0, 25, 5);
                    Msg.sound(p, SoundEvents.NOTE_BLOCK_HAT, 1f, 0.6f + (Cfg.I.duelCountdown - n) * 0.15f);
                }
            }
            if (++d.cd >= total) {
                d.started = true;
                for (ServerPlayer p : new ServerPlayer[]{a, b}) {
                    p.setInvulnerable(false);
                    Msg.title(p, "§c§lFIGHT!", "§7Last one standing wins", 0, 30, 10);
                    Msg.sound(p, SoundEvents.ENDER_DRAGON_GROWL, 0.6f, 1.2f);
                }
            }
        }
        returns.removeIf(r -> {
            if (tick < r.due()) return false;
            ServerPlayer p = pl(r.id());
            if (p != null) { p.setInvulnerable(false); if (!duels.containsKey(r.id())) r.pos().apply(p); }
            return true;
        });
    }

    private void lock(ServerPlayer p, Pos pos) {
        if (p.distanceToSqr(pos.x(), pos.y(), pos.z()) > 0.04) Msg.tp(p, pos.level(), pos.x(), pos.y(), pos.z(), p.getYRot(), p.getXRot());
    }

    private void cancelDuel(Duel d, String message) {
        if (d.ended) return;
        d.ended = true;
        duels.remove(d.a); duels.remove(d.b);
        for (UUID id : new UUID[]{d.a, d.b}) {
            ServerPlayer p = pl(id);
            if (p == null) continue;
            p.setInvulnerable(false);
            if (d.moved) d.origin(id).apply(p);
            Msg.send(p, message);
        }
    }

    private void finish(Duel d, UUID winner, UUID loser) {
        if (d.ended) return;
        d.ended = true;
        duels.remove(d.a); duels.remove(d.b);
        respawn.put(loser, d.origin(loser));
        ServerPlayer w = pl(winner), l = pl(loser);
        if (l != null) l.setInvulnerable(false);
        if (w != null) {
            w.setInvulnerable(true);
            w.setHealth(w.getMaxHealth());
            Msg.sound(w, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            Msg.title(w, "§6§lVICTORY!", "§7You defeated §f" + (l != null ? Msg.name(l) : "your opponent"), 5, 60, 10);
            Msg.send(w, "§6§lGrab your loot! §aReturning you to where you were in §f" + Cfg.I.duelReturn + "s§a.");
            returns.add(new Ret(winner, tick + Cfg.I.duelReturn * 20, d.origin(winner)));
        }
    }

    public void onDeath(LivingEntity e, DamageSource src) {
        if (!(e instanceof ServerPlayer p)) return;
        Duel d = duels.get(p.getUUID());
        // Vanilla drops (keepInventory off) leave the loser's gear where they died
        if (d != null && d.started) finish(d, d.other(p.getUUID()), p.getUUID());
    }

    public void onRespawn(ServerPlayer n) {
        Pos o = respawn.remove(n.getUUID());
        if (o == null) return;
        EnchantedRtp.later(() -> {
            o.apply(n);
            Msg.title(n, "§c§lDEFEAT", "§7Better luck next time", 5, 50, 10);
        });
    }

    public void onQuit(ServerPlayer p) {
        UUID id = p.getUUID();
        queue.remove(id);
        Duel d = duels.get(id);
        if (d == null) return;
        p.setInvulnerable(false);
        if (d.started) finish(d, d.other(id), id);
        else cancelDuel(d, "§cYour opponent left. The match was cancelled.");
    }
}
