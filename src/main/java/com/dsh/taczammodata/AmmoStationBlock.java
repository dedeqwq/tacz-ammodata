package com.dsh.taczammodata;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 弹药台（方块版）—— 右键一键补满。
 * 和物品版共用同一套逻辑。
 *
 * 六面贴图：正面是「取弹口」，所以方块带朝向 —— 放下去时正面朝着玩家。
 */
public class AmmoStationBlock extends Block implements EntityBlock {

    /** 水平朝向（只有 N/E/S/W，不用管上下） */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public AmmoStationBlock(Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // 正面对着放箱子的人
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AmmoStationBlockEntity(pos, state);
    }

    /**
     * 让方块实体每 tick 跑一次「查火」。
     * 客户端不用跑，只有服务端需要（爆炸、发提示都在服务端）。
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        if (level.isClientSide()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof AmmoStationBlockEntity station) {
                AmmoStationBlockEntity.tick(lvl, pos, st, station);
            }
        };
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                            @javax.annotation.Nullable net.minecraft.world.entity.LivingEntity placer,
                            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        // 创造模式玩家放下的台子记一笔：补弹不扣点，殉爆按 creativeExplosionPower。
        // 2026-12-14 主人定：只有创造模式放的才算创造台，生存放的按台内点数走。
        //   12-10 曾改成「谁放的都算」，12-14 撤回。
        //   ⚠️ 12-10 那版 jar 存过的老箱子，CreativePlaced 已经被写成 true，
        //   读档照旧认它是创造台；想让它回到点数制，挖了重放。
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof AmmoStationBlockEntity be) {
            be.setCreativePlaced(placer instanceof Player player && player.isCreative());
        }
    }

    /**
     * 被爆炸波及 —— 2026-12-26 从 wasExploded 换到 onBlockExploded（弹药箱同一个修法）。
     *
     * Forge 的 IForgeBlock#onBlockExploded 是先 setBlock(AIR) 再调 wasExploded，
     * 在 wasExploded 里 getBlockEntity(pos) 永远是 null，11-16 加的判空等于把殉爆关掉了。
     * 这个入口方块实体还在，威力在这里读。
     */
    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos,
                                net.minecraft.world.level.Explosion explosion) {
        if (!level.isClientSide()
                && level.getBlockEntity(pos) instanceof AmmoStationBlockEntity be) {
            StationHazardHandler.onStationCaughtInExplosion(level, pos, explosion, be);
        }
        super.onBlockExploded(state, level, pos, explosion);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResult.SUCCESS;
        }

        // 拿到台子的方块实体 —— 点数制：补表从这里扣，子弹存进这里
        if (!(level.getBlockEntity(pos) instanceof AmmoStationBlockEntity station)) {
            return InteractionResult.SUCCESS;
        }

        // 2026-12-26 修：原来写死 getMainHandItem()，副手拿子弹右键会掉进「补满」分支，
        //   台里的点被花掉、子弹没存进去。和 AmmoCrateBlock.useFront 12-09 修的是同一个错。
        ItemStack held = player.getItemInHand(hand);

        // ===== 手持 TaCZ 子弹右键 → 存进台子（1 发 = 该口径的弹药点）=====
        var ammo = com.tacz.guns.api.item.IAmmo.getIAmmoOrNull(held);
        if (ammo != null) {
            int rounds = held.getCount();
            int weight = AmmoWeights.of(ammo.getAmmoId(held));
            if (rounds <= 0 || weight <= 0) {
                return InteractionResult.SUCCESS;
            }
            int gain = rounds * weight;
            int added = station.addPoints(gain);
            if (added <= 0) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.station_full", station.getPoints(), station.capacity())
                        .withStyle(net.minecraft.ChatFormatting.RED), true);
                return InteractionResult.SUCCESS;
            }
            // 只扣真正存进去的那部分发数，剩下留在手上（别整组蒸发）
            int consumed = added / weight;
            if (consumed <= 0) {
                // 2026-11-17 修（零头白得刷点）：addPoints 已经把 added 写进台子了，
                // 但一发都扣不出来 → 必须把这部分点数退回去，否则反复右键能一点一点刷满。
                station.setPoints(station.getPoints() - added);
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.station_tight", station.getPoints(), station.capacity())
                        .withStyle(net.minecraft.ChatFormatting.RED), true);
                return InteractionResult.SUCCESS;
            }
            // ⚠️ 2026-11-16 修（C8 零头白得）：addPoints 收的是「点」，扣枪上的是「发」。
            //   除不尽的那部分点数台子白拿了 —— 比如 RPG 火箭 weight=5、台子只剩 7 点：
            //     added=7 → consumed = 7/5 = 1 发（玩家只掉 1 发 = 5 点）
            //     台子却真收了 7 点 → 凭空多 2 点，反复操作就能刷。
            //   现在把「收下的点」对齐到「实际扣掉发数 × 权重」，零头退回。
            int credited = consumed * weight;
            if (credited != added) {
                station.setPoints(station.getPoints() - (added - credited));
            }
            held.shrink(consumed);
            // 2026-12-19 修：lang 里的 § 颜色码管不到占位符后面的字，整条的颜色在这儿给（搬进 lang 之前就是这样）
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.deposited", consumed, credited, station.getPoints(), station.capacity())
                    .withStyle(net.minecraft.ChatFormatting.GREEN), true);
            return InteractionResult.SUCCESS;
        }

        // ===== 手持补给包右键 → 整摞灌满 =====
        //
        // 2026-11-09 主人定：弹药箱先做成创造专属（无限供应），生存配方不给。
        // 补给包用空之后就是空壳，靠这里重新灌满。
        // 能叠在一起说明整摞余量一样，所以整摞一起灌是安全的。

        if (held.getItem() instanceof EmergencyPackItem pack) {
            int added = pack.fillFull(held);
            if (added > 0) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.packs_filled", held.getCount(), added)
                        .withStyle(net.minecraft.ChatFormatting.GREEN), true);
            } else if (pack.isFull(held)) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.full")
                        .withStyle(net.minecraft.ChatFormatting.GRAY), true);
            } else {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.tin_must_empty")
                        .withStyle(net.minecraft.ChatFormatting.GRAY), true);
            }
            return InteractionResult.SUCCESS;
        }

        // ===== 默认：一键补满全部（点数制：从台内扣）=====
        // 2026-11-09 主人要求：创造台对谁都无限 —— 创造模式放的台子一律不扣点，
        // 创造模式玩家操作普通台也不扣。
        // 2026-12-14 主人定：生存模式放下的不算创造台，按台内点数扣（撤回 12-10 的「恒无限」）。
        boolean infinite = player.isCreative() || station.isCreativePlaced();
        int budget = infinite ? Integer.MAX_VALUE : station.getPoints();
        if (budget <= 0) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.no_points")
                    .withStyle(net.minecraft.ChatFormatting.RED), true);
            return InteractionResult.SUCCESS;
        }

        int spent = AmmoDataStore.refillAllWithBudget(player, budget);
        if (!infinite) {
            station.setPoints(station.getPoints() - spent);
        }

        // ===== 特殊池（能量枪那 11 条口径）=====
        // 2026-12-08 修（主人：「创造弹药箱依旧没法右键」）。
        //   上面只补 8 类**实体弹药表**，特殊池一点不碰。
        //   于是：8 类表早就满了 → spent 恒为 0 → 台子看起来「右键没反应」，
        //   手里的能量枪照样打不动（特殊池还在一点点往下掉）。
        //   创造台对谁都无限，顺手把隐藏池也拉满，这才是主人要的「一键补满」。
        // 2026-12-14：只有创造台（或创造模式玩家）才免费拉满特殊池。
        //   生存放的台子按点数走，特殊池不白给（弹药箱补特殊池也是 1:1 扣点的）。
        int spCap = SpecialPool.capacity();
        int spBefore = SpecialPool.getOrInit(sp);
        int spAdded = 0;
        if (infinite && Config.specialCrateFill && spBefore < spCap) {
            SpecialPool.set(sp, spCap);
            spAdded = spCap - spBefore;
        }

        AmmoNetwork.syncAll(sp);

        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药台] 玩家 {} 补满弹药表（{}），补了 {} 点，特殊池 +{} → {}/{}",
                    player.getName().getString(),
                    infinite ? "创造台·不扣点" : "扣台内点数，剩 " + station.getPoints(),
                    spent, spAdded, SpecialPool.get(sp), spCap);
        }
        // 2026-12-08 主人定：文案不主动提特殊池，玩家视角只有「弹药够了没有」。
        // 2026-12-14：生存台按点数扣，文案把消耗和剩余写回去；创造台仍然不扣点。
        if (spent > 0 || spAdded > 0) {
            // 2026-12-19 修：扣点那条带占位符，§a 管不到后面的字，整条的颜色在这儿给
            player.displayClientMessage(infinite ? net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.refilled_free")
                    : net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.refilled_paid", spent, station.getPoints())
                            .withStyle(net.minecraft.ChatFormatting.GREEN), true);
        } else {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station.ammo_full")
                    .withStyle(net.minecraft.ChatFormatting.GRAY), true);
        }

        return InteractionResult.SUCCESS;
    }
}