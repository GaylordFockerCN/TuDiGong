package com.p1nero.tudigong.entity;

import com.p1nero.tudigong.dialog.LookAtConversingPlayerGoal;
import com.p1nero.tudigong.TDGConfig;
import com.p1nero.tudigong.TuDiGongMod;
import com.p1nero.tudigong.block.custom.TuDiTempleBlockEntity;
import com.p1nero.tudigong.compat.JourneyMapCompat;
import com.p1nero.tudigong.compat.XaeroMapCompat;
import com.p1nero.tudigong.network.TDGPacketHandler;
import com.p1nero.tudigong.network.packet.client.SyncHistoryEntryPacket;
import com.p1nero.tudigong.network.packet.client.OpenTudiGongDialoguePacket;
import com.p1nero.tudigong.network.packet.server.HandleNpcInteractionPacket;
import com.p1nero.tudigong.item.custom.GeomancyTalismanItem;
import com.p1nero.tudigong.util.BiomeUtil;
import com.p1nero.tudigong.util.StructureUtils;
import com.p1nero.tudigong.util.TextUtil;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public class TudiGongEntity extends PathfinderMob {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final EntityDataAccessor<Boolean> IS_REMOVED = SynchedEntityData.defineId(TudiGongEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> REMOVE_AT = SynchedEntityData.defineId(TudiGongEntity.class, EntityDataSerializers.LONG);
    public final int maxRemoveTime = 60;
    public final int maxLifeTime = 1200;
    private BlockPos resultPosition;
    private int idleTicks;
    private UUID pendingSummoner;
    public BlockPos homePos;
    private Player conversingPlayer;
    public TudiGongEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        this.goalSelector.addGoal(0, new LookAtConversingPlayerGoal(this));
        this.goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 10.0F));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(REMOVE_AT, 0L);
        builder.define(IS_REMOVED, false);
    }

    public void setMarkRemoved() {
        if (this.isMarkRemoved()) {
            return;
        }
        this.entityData.set(REMOVE_AT, level().getGameTime() + maxRemoveTime);
        this.getEntityData().set(IS_REMOVED, true);
        if (!level().isClientSide) {
            playArrivalSound(true);
        }
    }

    public boolean isMarkRemoved() {
        return getEntityData().get(IS_REMOVED);
    }

    public void countRemove() {
        if(!isMarkRemoved()) {
            return;
        }
        if (this.getRemoveTimer() <= 0) {
            this.noticeHomeAndDiscard();
        }
    }

    public void setHomePos(BlockPos homePos) {
        this.homePos = homePos;
    }

    public int getRemoveTimer() {
        return (int) Math.max(0L, this.entityData.get(REMOVE_AT) - level().getGameTime());
    }

    public boolean canInteract() {
        return !this.isMarkRemoved() && this.tickCount > maxRemoveTime;
    }

    @Nullable
    public Player getConversingPlayer() {
        return this.conversingPlayer;
    }

    public void setConversingPlayer(@Nullable Player player) {
        this.conversingPlayer = player;
        if (player == null) {
            this.resultPosition = null;
        }
    }

    public void sendDialogTo(ServerPlayer player) {
        this.sendDialogTo(player, new CompoundTag());
    }

    public void greetSummoner(ServerPlayer summoner) {
        this.pendingSummoner = summoner.getUUID();
    }

    private void openSummonerDialogue() {
        if (this.pendingSummoner == null || !canInteract()) {
            return;
        }
        Player summoner = level().getPlayerByUUID(this.pendingSummoner);
        this.pendingSummoner = null;
        if (summoner instanceof ServerPlayer player && player.isAlive() && !player.isRemoved()
                && distanceToSqr(player) < 1024) {
            sendDialogTo(player);
        }
    }

    public void sendDialogTo(ServerPlayer player, CompoundTag data) {
        if (this.conversingPlayer == null) {
            boolean fromHurt = data.getBoolean("from_hurt");
            TDGPacketHandler.sendToPlayer(new OpenTudiGongDialoguePacket(this.getId(), fromHurt, null, false, false), player);
            this.conversingPlayer = player;
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Animal.createLivingAttributes()
                .add(Attributes.MAX_HEALTH, 20D)
                .add(Attributes.FOLLOW_RANGE, 24D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.ARMOR_TOUGHNESS, 0.1f)
                .add(Attributes.ATTACK_KNOCKBACK, 0.5f)
                .add(Attributes.ATTACK_DAMAGE, 2f);
    }

    @Override
    public void tick() {
        super.tick();
        if(this.conversingPlayer != null) {
            this.getLookControl().setLookAt(this.conversingPlayer);
        }
        if (!level().isClientSide) {
            if (conversingPlayer != null && (!conversingPlayer.isAlive() || conversingPlayer.isRemoved()
                    || conversingPlayer.level() != level() || distanceToSqr(conversingPlayer) > 1024)) {
                handleNpcInteraction((ServerPlayer) conversingPlayer, 0);
            }
            if (tickCount == 1 && !isMarkRemoved()) {
                playArrivalSound(false);
            }
            if (tickCount == 6 && !isMarkRemoved()) {
                playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.25F, 1.34F);
            }
            countRemove();
            openSummonerDialogue();

            if (this.conversingPlayer != null) {
                this.idleTicks = 0;
            } else if (canInteract() && ++this.idleTicks > TDGConfig.TUDIGONG_LIFETIME_TICKS.get()) {
                this.setMarkRemoved();
            }

        }
    }

    private void playArrivalSound(boolean leaving) {
        playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.48F, leaving ? 0.66F : 0.84F);
        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.34F, leaving ? 0.86F : 1.06F);
    }

    public void noticeHomeAndDiscard() {
        if(this.homePos != null) {
            if(level().getBlockEntity(this.homePos) instanceof TuDiTempleBlockEntity tuDiTempleBlockEntity) {
                tuDiTempleBlockEntity.reset();
            }
        }
        this.discard();
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float value) {
        if(!canInteract()) {
            return false;
        }
        if (source.getEntity() instanceof ServerPlayer serverPlayer) {
            //彩蛋对话
            if (this.getConversingPlayer() == null) {
                CompoundTag compoundTag = new CompoundTag();
                compoundTag.putBoolean("from_hurt", true);
                this.sendDialogTo(serverPlayer, compoundTag);
            } else {
                return false;
            }
            source.getEntity().hurt(this.damageSources().indirectMagic(this, this), value * 0.5F);
            EntityType.LIGHTNING_BOLT.spawn(serverPlayer.serverLevel(), serverPlayer.getOnPos(), MobSpawnType.MOB_SUMMONED);
        }
        return source.isCreativePlayer();
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }

    @Override
    protected @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        if (canInteract() && this.pendingSummoner == null && player instanceof ServerPlayer serverPlayer) {
            sendDialogTo(serverPlayer);
        }
        return InteractionResult.CONSUME;
    }

    public void handleNpcInteraction(ServerPlayer serverPlayer, int i) {
        if (serverPlayer != conversingPlayer) return;
        if (i == HandleNpcInteractionPacket.TELEPORT) {
            if (this.resultPosition == null || distanceToSqr(serverPlayer) >= 1024) {
                return;
            }
            BlockPos destination = this.resultPosition;
            setMarkRemoved();
            setConversingPlayer(null);
            if (serverPlayer.hasPermissions(2)) {
                var targetLevel = serverPlayer.serverLevel();
                int height = destination.getY();
                if (height == -1145 && !targetLevel.dimensionType().hasCeiling()) {
                    var chunk = targetLevel.getChunkAt(destination);
                    height = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            destination.getX() & 15, destination.getZ() & 15) + 1;
                } else if (height == -1145) {
                    height = serverPlayer.getBlockY();
                }
                serverPlayer.teleportTo(targetLevel, destination.getX() + 0.5, height, destination.getZ() + 0.5,
                        serverPlayer.getYRot(), serverPlayer.getXRot());
            }
            return;
        }
        if (i == 3 || this.resultPosition != null) {
            this.setMarkRemoved();
        }
        if (i != 2 || this.resultPosition != null) {
            setConversingPlayer(null);
        }
    }

    public boolean acceptsSearch(ServerPlayer player) {
        return conversingPlayer == player && this.resultPosition == null && !isMarkRemoved() && distanceToSqr(player) < 1024;
    }

    public void replyNotFound(ServerPlayer player) {
        TDGPacketHandler.sendToPlayer(new OpenTudiGongDialoguePacket(getId(), false,
                Component.translatable("entity.tudigong.tudigong.tudigong.answer5"), false, false), player);
    }

    public void handleSearch(ServerPlayer serverPlayer, String originalSearchTerm, ResourceLocation resourceLocation, boolean isStructure) {
        LOGGER.info("Player {} located {} (isStructure: {}) using term '{}'", serverPlayer.getName().getString(), resourceLocation.toString(), isStructure, originalSearchTerm);
        if (isStructure && TDGConfig.STRUCTURE_BLACKLIST.get().contains(resourceLocation.toString())) {
            replyNotFound(serverPlayer);
            return;
        }
        BlockPos blockpos = isStructure ? StructureUtils.getNearbyStructurePos(serverPlayer, resourceLocation.toString(), -1145) : BiomeUtil.getNearbyBiomePos(serverPlayer, resourceLocation.toString());
        if(blockpos == null) {
            LOGGER.warn("Could not find location for {}, possibly blocked by other mods.", resourceLocation.toString());
            replyNotFound(serverPlayer);
            return;
        }

        // Send successful search result back to client for history
        Component typeComponent = Component.translatable(isStructure ? "history.tudigong.type.structure" : "history.tudigong.type.biome");
        SyncHistoryEntryPacket historyPacket = new SyncHistoryEntryPacket(originalSearchTerm, typeComponent, blockpos, serverPlayer.level().dimension());
        TDGPacketHandler.sendToPlayer(historyPacket, serverPlayer);

        // Display Title
        BlockPos distanceTarget = blockpos.getY() == -1145 ? blockpos.atY(serverPlayer.getBlockY()) : blockpos;
        int distance = (int) Math.sqrt(serverPlayer.blockPosition().distSqr(distanceTarget));
        Component direction = TextUtil.getCardinalDirection(serverPlayer, blockpos);
        Component targetName = Component.translatable(Util.makeDescriptionId(isStructure ? "structure" : "biome", resourceLocation));
        Component message = Component.translatable("message.tudigong.location_found", direction, distance, targetName)
                .append("\n").append(Component.translatable("entity.tudigong.tudigong.tudigong.answer3"));
        this.resultPosition = blockpos;
        TDGPacketHandler.sendToPlayer(new OpenTudiGongDialoguePacket(getId(), false, message,
                true, serverPlayer.hasPermissions(2)), serverPlayer);

        if(blockpos.getY() == -1145) {
            blockpos = blockpos.atY((int) serverPlayer.getEyeY());
        }
        if(TDGConfig.MARK_LOCATION.get()) {
            XaeroMapCompat.sendWaypoint(serverPlayer, resourceLocation.toString(), blockpos);
            JourneyMapCompat.sendWaypoint(serverPlayer, resourceLocation.toString(), blockpos);
        }

        ItemStack talisman = GeomancyTalismanItem.create(resourceLocation.toString(), blockpos,
                serverPlayer.level().dimension(), TextUtil.getCardinalDirectionKey(serverPlayer, blockpos), isStructure);
        if (!serverPlayer.getInventory().add(talisman)) {
            serverPlayer.drop(talisman, false);
        }

        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.42F, 1.26F);
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(@NotNull DamageSource damageSource) {
        return SoundEvents.VILLAGER_HURT;
    }
}
