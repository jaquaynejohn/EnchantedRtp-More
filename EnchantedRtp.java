package me.enchanted.rtp;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/** EnchantedRtp&more: server-side RTP menu, RTP queue duels and TPA. */
public final class EnchantedRtp implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("EnchantedRtp&more");
    public static MinecraftServer SERVER;
    public static RandomTeleport RTP;
    public static QueueManager QUEUE;
    public static TpaManager TPA;
    public static RtpGui GUI;

    private static final List<Runnable> LATER = new ArrayList<>();

    /** Runs a task at the end of the current server tick (safe place to open menus / teleport). */
    public static void later(Runnable r) { LATER.add(r); }

    @Override
    public void onInitialize() {
        Cfg.load();
        RTP = new RandomTeleport();
        QUEUE = new QueueManager();
        TPA = new TpaManager();
        GUI = new RtpGui();

        ServerLifecycleEvents.SERVER_STARTING.register(s -> SERVER = s);
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (!LATER.isEmpty()) {
                List<Runnable> run = new ArrayList<>(LATER);
                LATER.clear();
                run.forEach(Runnable::run);
            }
            RTP.tick(s);
            QUEUE.tick(s);
            TPA.tick(s);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register(QUEUE::onDeath);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> { TPA.onDamage(entity); return true; });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> QUEUE.onRespawn(newPlayer));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer p = handler.getPlayer();
            QUEUE.onQuit(p);
            TPA.onQuit(p);
            RTP.cancelFor(p.getUUID());
        });

        CommandRegistrationCallback.EVENT.register((d, registryAccess, env) -> {
            d.register(Commands.literal("rtp").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                if (QUEUE.inDuel(p.getUUID())) Msg.send(p, "§cYou can't use that during a duel.");
                else if (QUEUE.inQueue(p.getUUID())) Msg.send(p, "§cLeave the queue first with §f/rtpq§c.");
                else GUI.open(p);
                return 1;
            }));
            d.register(Commands.literal("rtpq").executes(c -> {
                QUEUE.toggle(c.getSource().getPlayerOrException());
                return 1;
            }));
            for (String name : new String[]{"tpa", "tpahere"}) {
                boolean here = name.equals("tpahere");
                d.register(Commands.literal(name).then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    TPA.request(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player"), here);
                    return 1;
                })));
            }
            for (String name : new String[]{"tpaccept", "tpdeny"}) {
                boolean accept = name.equals("tpaccept");
                d.register(Commands.literal(name)
                        .executes(c -> respond(c.getSource(), null, accept))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> respond(c.getSource(), EntityArgument.getPlayer(c, "player"), accept))));
            }
            d.register(Commands.literal("tpcancel").executes(c -> {
                TPA.cancel(c.getSource().getPlayerOrException());
                return 1;
            }));
        });
        LOG.info("EnchantedRtp&more loaded: /rtp, /rtpq, /tpa, /tpahere, /tpaccept, /tpdeny, /tpcancel");
    }

    private static int respond(CommandSourceStack src, ServerPlayer from, boolean accept) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        if (accept) TPA.accept(p, from); else TPA.deny(p, from);
        return 1;
    }
}
