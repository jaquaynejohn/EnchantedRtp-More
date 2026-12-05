package me.enchanted.rtp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Settings, saved to config/enchantedrtp.json (created on first start). */
public final class Cfg {
    public static Cfg I = new Cfg();

    public int[] radii = {1000, 10000, 100000}; // the three RTP radius choices (blocks from 0,0)
    public int endMin = 1000;                   // End: outer islands start roughly this far out
    public int maxAttempts = 60;                // location tries per teleport (one per tick)
    public int rtpCooldown = 5;                 // seconds
    public int duelCountdown = 5;               // seconds
    public int duelDistance = 25;               // blocks between the two duellers
    public int duelReturn = 15;                 // seconds the winner has to loot
    public int duelRadius = 5000;               // RTP radius used for /rtpq duels
    public int tpaTimeout = 60;                 // seconds
    public int tpaWarmup = 3;                   // seconds

    public static void load() {
        Path p = FabricLoader.getInstance().getConfigDir().resolve("enchantedrtp.json");
        Gson g = new GsonBuilder().setPrettyPrinting().create();
        try {
            if (Files.exists(p)) {
                Cfg c = g.fromJson(Files.readString(p), Cfg.class);
                if (c != null && c.radii != null && c.radii.length >= 3) I = c;
            }
            Files.writeString(p, g.toJson(I));
        } catch (Exception e) {
            EnchantedRtp.LOG.warn("Could not read/write config, using defaults", e);
        }
    }
}
