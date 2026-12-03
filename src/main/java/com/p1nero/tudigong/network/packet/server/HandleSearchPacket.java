package com.p1nero.tudigong.network.packet.server;

import com.p1nero.tudigong.network.BasePacket;
import com.p1nero.tudigong.network.TDGPacketHandler;
import com.p1nero.tudigong.network.packet.client.OpenTudiGongDialoguePacket;
import com.p1nero.tudigong.entity.TudiGongEntity;
import com.p1nero.tudigong.util.StructureTagManager;
import com.p1nero.tudigong.util.StructureUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public record HandleSearchPacket(int entityID, String searchString, boolean isStructure) implements BasePacket {
    public static final CustomPacketPayload.Type<HandleSearchPacket> TYPE = new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("tudigong", "handle_search"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HandleSearchPacket> STREAM_CODEC = BasePacket.codec(HandleSearchPacket::decode);

    private static final String TAG_PREFIX = "#";
    private static final String SET_PREFIX = "$";

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeInt(this.entityID());
        buf.writeUtf(this.searchString());
        buf.writeBoolean(isStructure);
    }

    public static HandleSearchPacket decode(RegistryFriendlyByteBuf buf) {
        return new HandleSearchPacket(buf.readInt(), buf.readUtf(), buf.readBoolean());
    }

    @Override
    public void execute(@Nullable Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        Entity entity = serverPlayer.level().getEntity(this.entityID());
        if (!(entity instanceof TudiGongEntity tudiGongEntity) || !tudiGongEntity.acceptsSearch(serverPlayer)) {
            TDGPacketHandler.sendToPlayer(new OpenTudiGongDialoguePacket(this.entityID(), false,
                    Component.translatable("entity.tudigong.tudigong.tudigong.answer5"), false, false), serverPlayer);
            return;
        }

        resolveResourceLocation(serverPlayer).ifPresentOrElse(resourceLocation ->
                tudiGongEntity.handleSearch(serverPlayer, this.searchString, resourceLocation, isStructure),
                () -> tudiGongEntity.replyNotFound(serverPlayer)
        );
    }

    private Optional<ResourceLocation> resolveResourceLocation(ServerPlayer player) {
        if (isStructure) {
            if (searchString.startsWith(TAG_PREFIX)) {
                return StructureTagManager.getRandomStructureForTag(searchString.substring(TAG_PREFIX.length()));
            } else if (searchString.startsWith(SET_PREFIX)) {
                return StructureUtils.getRandomStructureForSet(player.serverLevel(), searchString.substring(SET_PREFIX.length()));
            }
        }
        ResourceLocation id = ResourceLocation.tryParse(searchString);
        if (id != null || !isStructure) {
            return Optional.ofNullable(id);
        }
        return StructureUtils.findStructureByTypeName(player.registryAccess(), searchString).map(key -> key.location());
    }
}
