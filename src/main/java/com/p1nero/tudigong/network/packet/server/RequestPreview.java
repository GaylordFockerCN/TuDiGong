package com.p1nero.tudigong.network.packet.server;

import com.p1nero.tudigong.network.BasePacket;
import com.p1nero.tudigong.preview.PreviewSampler;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public record RequestPreview(int npc, int request, ResourceLocation resource, boolean structure, boolean cancel) implements BasePacket {
    public static final Type<RequestPreview> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("tudigong", "preview_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestPreview> STREAM_CODEC = BasePacket.codec(b ->
            new RequestPreview(b.readVarInt(), b.readInt(), b.readResourceLocation(), b.readBoolean(), b.readBoolean()));

    public void encode(RegistryFriendlyByteBuf b) {
        b.writeVarInt(npc);
        b.writeInt(request);
        b.writeResourceLocation(resource);
        b.writeBoolean(structure);
        b.writeBoolean(cancel);
    }
    public void execute(Player player) {
        if (player instanceof ServerPlayer serverPlayer) PreviewSampler.handle(serverPlayer, this);
    }
    public Type<RequestPreview> type() { return TYPE; }
}
