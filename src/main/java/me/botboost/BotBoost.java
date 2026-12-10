package me.botboost;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

public class BotBoost implements ModInitializer {

    public static class Config {
        /** Regex do NOME dos bots (ex.: "^Bot_.*"). Vazio = detectar pela classe. */
        public String botNameRegex = "";
        /** Palavras na classe do jogador que indicam bot (usado se o regex estiver vazio). */
        public List<String> botClassKeywords = List.of("bot", "fake", "vex");
        /** Bots a menos que isso de um jogador real tickam normalmente (blocos). */
        public double nearRadius = 48;
        /** Alem do nearRadius: bot tica 1 vez a cada N ticks. */
        public int farInterval = 3;
        /** Alem desse raio, o intervalo e maior. */
        public double veryFarRadius = 128;
        public int veryFarInterval = 10;
        /** Se o MSPT medio passar disso, os intervalos dobram automaticamente. */
        public double adaptiveMspt = 40;
        /** Bots em combate (levaram dano recentemente) sempre ticam normal. */
        public boolean alwaysTickWhenHurt = true;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config cfg = new Config();
    private static Pattern namePattern = null;

    private static final Set<UUID> SKIP = new HashSet<>();
    private static long tickCounter = 0;
    private static int lastBots = 0, lastSkipped = 0;
    private static double lastMspt = 0;

    /** Chamado pelo mixin a cada tick de jogador. */
    public static boolean shouldSkip(UUID id) { return !SKIP.isEmpty() && SKIP.contains(id); }

    @Override
    public void onInitialize() {
        loadConfig();
        ServerTickEvents.START_SERVER_TICK.register(BotBoost::planTick);

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) ->
                dispatcher.register(CommandManager.literal("botboost")
                        .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                        .executes(ctx -> {
                            String msg = String.format("BotBoost: %d bots | %d pulados neste tick | MSPT medio %.1f",
                                    lastBots, lastSkipped, lastMspt);
                            ctx.getSource().sendFeedback(() -> Text.literal(msg), false);
                            return 1;
                        })
                        .then(CommandManager.literal("reload").executes(ctx -> {
                            loadConfig();
                            ctx.getSource().sendFeedback(() -> Text.literal("Config recarregada."), false);
                            return 1;
                        }))));
    }

    private static boolean isBot(ServerPlayerEntity p) {
        if (namePattern != null) return namePattern.matcher(p.getNameForScoreboard()).matches();
        String cn = p.getClass().getName().toLowerCase(Locale.ROOT);
        if (cn.equals("net.minecraft.server.network.serverplayerentity")) {
            // classe vanilla: so da pra achar por regex de nome
            return false;
        }
        for (String k : cfg.botClassKeywords) if (cn.contains(k.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** Roda 1x por tick: decide quais bots pulam o tick atual. */
    private static void planTick(MinecraftServer server) {
        SKIP.clear();
        tickCounter++;
        lastMspt = server.getAverageTickTime();
        int factor = lastMspt > cfg.adaptiveMspt ? 2 : 1;

        List<ServerPlayerEntity> humans = new ArrayList<>();
        List<ServerPlayerEntity> bots = new ArrayList<>();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (isBot(p)) bots.add(p); else humans.add(p);
        }
        lastBots = bots.size();

        double near2 = cfg.nearRadius * cfg.nearRadius;
        double far2 = cfg.veryFarRadius * cfg.veryFarRadius;

        for (ServerPlayerEntity b : bots) {
            // so congela bot que esta parado no chao (evita bot "flutuando" no ar)
            if (!b.isOnGround() || !b.isAlive()) continue;
            if (cfg.alwaysTickWhenHurt && b.hurtTime > 0) continue;

            double best = Double.MAX_VALUE;
            for (ServerPlayerEntity h : humans) {
                double dx = h.getX() - b.getX(), dy = h.getY() - b.getY(), dz = h.getZ() - b.getZ();
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 < best) best = d2;
            }
            if (best < near2) continue;

            int interval = (best < far2 ? cfg.farInterval : cfg.veryFarInterval) * factor;
            if (interval > 1 && ((tickCounter + b.getId()) % interval) != 0) SKIP.add(b.getUuid());
        }
        lastSkipped = SKIP.size();
    }

    private static void loadConfig() {
        try {
            Path f = FabricLoader.getInstance().getConfigDir().resolve("botboost.json");
            if (Files.exists(f)) {
                Config c = GSON.fromJson(Files.readString(f), Config.class);
                if (c != null) cfg = c;
            }
            Files.writeString(f, GSON.toJson(cfg));
        } catch (Exception ignored) {}
        namePattern = (cfg.botNameRegex == null || cfg.botNameRegex.isBlank())
                ? null : Pattern.compile(cfg.botNameRegex);
    }
}
