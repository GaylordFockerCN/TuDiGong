package com.p1nero.tudigong.preview;

import com.mojang.logging.LogUtils;
import com.p1nero.tudigong.TDGConfig;
import com.p1nero.tudigong.entity.TudiGongEntity;
import com.p1nero.tudigong.network.TDGPacketHandler;
import com.p1nero.tudigong.network.packet.client.PreviewData;
import com.p1nero.tudigong.network.packet.server.RequestPreview;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class PreviewSampler {
    private static final long MAX_CAPTURE_SECONDS = 12;

    private record Key(ResourceLocation dimension, ResourceLocation id, boolean structure) {
    }

    private static final class ServerPreviews {
        final Map<UUID, PreviewSampler> active = new HashMap<>();
        final LinkedHashMap<Key, PreviewData> cache = new LinkedHashMap<>(16, 0.75F, true);
        ResourceManager resources;
    }

    // Each value is accessed only on its server thread. The weak server keys support world changes.
    private static final Map<MinecraftServer, ServerPreviews> SERVERS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), Thread.ofPlatform().daemon().name("TuDi preview").factory());

    private final int request;
    private final CompletableFuture<PreviewData> result = new CompletableFuture<>();

    private PreviewSampler(int request) {
        this.request = request;
    }

    public static void handle(ServerPlayer player, RequestPreview packet) {
        MinecraftServer server = player.server;
        ServerPreviews previews = SERVERS.computeIfAbsent(server, ignored -> new ServerPreviews());
        var uuid = player.getUUID();
        PreviewSampler current = previews.active.get(uuid);
        if (packet.cancel()) {
            if (current != null && current.request == packet.request()) {
                previews.active.remove(uuid);
                current.cancel();
            }
            return;
        }
        if (!(player.level().getEntity(packet.npc()) instanceof TudiGongEntity npc) || !npc.acceptsSearch(player)
                || (packet.structure() && TDGConfig.STRUCTURE_BLACKLIST.get().contains(packet.resource().toString()))) {
            reply(player, packet.request(), null);
            return;
        }
        if (current != null) {
            previews.active.remove(uuid);
            current.cancel();
        }

        ResourceManager resources = server.getResourceManager();
        if (previews.resources != resources) {
            previews.cache.clear();
            previews.resources = resources;
        }
        ServerLevel level = chooseLevel(player, packet);
        if (level == null) {
            reply(player, packet.request(), null);
            return;
        }
        Key key = new Key(level.dimension().location(), packet.resource(), packet.structure());
        PreviewData cached = previews.cache.get(key);
        if (cached != null) {
            reply(player, packet.request(), cached);
            return;
        }

        PreviewSampler job = new PreviewSampler(packet.request());
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(MAX_CAPTURE_SECONDS);
        Runnable check = () -> {
            if (job.result.isDone() || !server.isRunning() || System.nanoTime() - deadline >= 0) {
                throw new CancellationException();
            }
            if (server.isSameThread() && (player.isRemoved() || player.hasDisconnected() || server.getResourceManager() != resources)) {
                throw new CancellationException();
            }
        };
        Runnable task = () -> {
            try {
                check.run();
                job.result.complete(PreviewCapture.capture(level, packet.resource(), packet.structure(), check));
            } catch (RuntimeException failure) {
                job.result.completeExceptionally(failure);
            } catch (Error failure) {
                job.result.completeExceptionally(failure);
                throw failure;
            }
        };
        previews.active.put(uuid, job);
        job.result.orTimeout(MAX_CAPTURE_SECONDS, TimeUnit.SECONDS)
                .whenComplete((data, error) -> WORKER.remove(task))
                .whenCompleteAsync((data, error) -> {
            if (!previews.active.remove(uuid, job) || player.isRemoved() || player.hasDisconnected()) {
                return;
            }
            Throwable cause = error;
            while (cause instanceof CompletionException && cause.getCause() != null) cause = cause.getCause();
            if (cause != null && !(cause instanceof CancellationException || cause instanceof TimeoutException)) {
                LogUtils.getLogger().warn("Could not build preview for {}", packet.resource(), cause);
            }
            if (server.getResourceManager() != resources) {
                reply(player, job.request, null);
                return;
            }
            if (data != null && !data.isEmpty()) {
                previews.cache.put(key, data);
                if (previews.cache.size() > 24) {
                    previews.cache.pollFirstEntry();
                }
            }
            reply(player, job.request, data);
        }, server);
        try {
            WORKER.execute(task);
        } catch (RejectedExecutionException busy) {
            job.result.complete(null);
        }
    }

    private void cancel() {
        this.result.cancel(false);
    }

    private static ServerLevel chooseLevel(ServerPlayer player, RequestPreview packet) {
        var registry = player.registryAccess();
        var target = packet.structure() ? registry.registryOrThrow(Registries.STRUCTURE).get(packet.resource()) : null;
        var biome = packet.structure() ? null : registry.registryOrThrow(Registries.BIOME).get(packet.resource());
        if (target == null && biome == null) {
            return null;
        }
        java.util.function.Predicate<ServerLevel> matches = level -> level.getChunkSource().getGenerator().getBiomeSource()
                .possibleBiomes().stream().anyMatch(b -> target != null ? target.biomes().contains(b) : b.value() == biome);
        if (matches.test(player.serverLevel())) {
            return player.serverLevel();
        }
        for (ServerLevel level : player.server.getAllLevels()) {
            if (matches.test(level)) return level;
        }
        return player.serverLevel();
    }

    private static void reply(ServerPlayer player, int request, PreviewData data) {
        TDGPacketHandler.sendToPlayer(data == null || data.isEmpty() ? PreviewData.empty(request) : data.withRequest(request), player);
    }
}
