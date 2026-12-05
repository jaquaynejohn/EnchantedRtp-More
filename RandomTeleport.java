package me.enchanted.rtp;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/** Random safe locations. One candidate is tried per server tick so chunk generation never freezes the server. */
public final class RandomTeleport {
    public enum Mode {
        OVERWORLD("Overworld", Level.OVERWORLD),
        NETHER("Nether", Level.NETHER),
        END("End Outer Islands", Level.END);

        public final String label;
        final ResourceKey<Level> dim;
        Mode(String label, ResourceKey<Level> dim) { this.label = label; this.dim = dim; }
    }

    public record Spot(ServerLevel level, double x, double y, double z) {}

    private static final Set<Block> BAD = Set.of(Blocks.LAVA, Blocks.WATER, Blocks.MAGMA_BLOCK, Blocks.CACTUS,
            Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE, Blocks.POWDER_SNOW,
            Blocks.SWEET_BERRY_BUSH, Blocks.BEDROCK);
    private static final String[] BAR = {"▰▱▱▱▱", "▰▰▱▱▱", "▰▰▰▱▱", "▰▰▰▰▱", "▰▰▰▰▰", "▱▰▰▰▰", "▱▱▰▰▰", "▱▱▱▰▰", "▱▱▱▱▰"};

    private static final class Search {
        UUID player; // null for duel searches
        Mode mode; int radius, tries, ticks; ServerLevel level; Consumer<Spot> done;
    }

    private final List<Search> searches = new ArrayList<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();

    public static String fmt(int r) { return r >= 1000 ? (r / 1000) + "k" : String.valueOf(r); }

    /** Finds a random safe spot; done is called on the main thread (null if none was found). */
    public void find(MinecraftServer server, Mode m, int radius, Consumer<Spot> done) { begin(server, m, radius, done); }

    private Search begin(MinecraftServer server, Mode m, int radius, Consumer<Spot> done) {
        ServerLevel level = server.getLevel(m.dim);
        if (level == null) { done.accept(null); return null; }
        Search s = new Search();
        s.mode = m; s.radius = radius; s.level = level; s.done = done;
        searches.add(s);
        return s;
    }

    public void cancelFor(UUID id) { searches.removeIf(s -> id.equals(s.player)); }
    public boolean busy(UUID id) { return searches.stream().anyMatch(s -> id.equals(s.player)); }

    /** Menu entry point: animated search, cooldown, then teleport. */
    public void start(ServerPlayer p, Mode mode, int radius) {
        UUID id = p.getUUID();
        if (busy(id)) return;
        long now = System.currentTimeMillis(), cd = Cfg.I.rtpCooldown * 1000L;
        Long last = cooldown.get(id);
        if (last != null && now - last < cd) {
            Msg.send(p, "§cPlease wait " + ((cd - (now - last)) / 1000 + 1) + "s before using RTP again.");
            return;
        }
        Msg.sound(p, SoundEvents.PORTAL_TRIGGER, 0.3f, 1.6f);
        Search search = begin(p.level().getServer(), mode, radius, spot -> {
            ServerPlayer pl = p.level().getServer().getPlayerList().getPlayer(id);
            if (pl == null) return;
            if (spot == null) { Msg.send(pl, "§cCouldn't find a safe location. Try again!"); return; }
            cooldown.put(id, System.currentTimeMillis());
            Msg.tp(pl, spot.level(), spot.x(), spot.y(), spot.z(), pl.getYRot(), 0f);
            Msg.sound(pl, SoundEvents.ENDERMAN_TELEPORT, 1f, 1f);
            Msg.title(pl, "§a§lTeleported!", "§7" + mode.label + " §8• §f" + (int) spot.x() + ", " + (int) spot.y() + ", " + (int) spot.z(), 5, 40, 10);
        });
        if (search != null) {
            search.player = id; // ties the loading-bar animation to this player
            labels.put(id, mode.label + " §7(" + fmt(radius) + ")");
        }
    }

    private final Map<UUID, String> labels = new HashMap<>();

    public void tick(MinecraftServer server) {
        for (Search s : new ArrayList<>(searches)) {
            if (s.player != null && s.ticks++ % 3 == 0) {
                ServerPlayer p = server.getPlayerList().getPlayer(s.player);
                if (p != null) Msg.bar(p, "§aSearching " + labels.getOrDefault(s.player, s.mode.label)
                        + " §8[§a" + BAR[(s.ticks / 3) % BAR.length] + "§8]");
            }
            if (s.tries++ >= Cfg.I.maxAttempts) { searches.remove(s); s.done.accept(null); continue; }
            ThreadLocalRandom r = ThreadLocalRandom.current();
            double ang = r.nextDouble() * Math.PI * 2, d;
            if (s.mode == Mode.END) {
                int min = Cfg.I.endMin, max = Math.max(s.radius, min + 1000); // outer islands only
                d = min + r.nextDouble() * (max - min);
            } else {
                d = s.radius * Math.sqrt(r.nextDouble()); // random point inside a true circle around (0,0)
            }
            int x = (int) (Math.cos(ang) * d), z = (int) (Math.sin(ang) * d);
            if (!s.level.getWorldBorder().isWithinBounds(new BlockPos(x, 64, z))) continue;
            Spot spot = s.mode == Mode.NETHER ? nether(s.level, x, z) : surfaceAt(s.level, x, z);
            if (spot != null) { searches.remove(s); s.done.accept(spot); }
        }
    }

    public Spot surfaceAt(ServerLevel l, int x, int z) {
        l.getChunk(x >> 4, z >> 4); // loads / generates the chunk
        int y = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z); // first free block above the ground
        if (y <= l.getMinY() + 1) return null; // void
        return safe(l, new BlockPos(x, y - 1, z)) ? new Spot(l, x + 0.5, y, z + 0.5) : null;
    }

    private Spot nether(ServerLevel l, int x, int z) {
        l.getChunk(x >> 4, z >> 4);
        for (int y = 100; y >= 32; y--) {
            if (safe(l, new BlockPos(x, y, z))) return new Spot(l, x + 0.5, y + 1, z + 0.5);
        }
        return null;
    }

    /** Solid, harmless ground with two free blocks above it. */
    private boolean safe(ServerLevel l, BlockPos g) {
        BlockState gs = l.getBlockState(g);
        if (BAD.contains(gs.getBlock()) || !gs.getFluidState().isEmpty()) return false;
        if (gs.getCollisionShape(l, g).isEmpty()) return false;
        for (int i = 1; i <= 2; i++) {
            BlockPos a = g.above(i);
            BlockState s = l.getBlockState(a);
            if (!s.getCollisionShape(l, a).isEmpty() || !s.getFluidState().isEmpty()) return false;
        }
        return true;
    }
}
