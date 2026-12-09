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
        // 2026-12-10 主人定：这方块就叫「创造弹药箱」，不管谁在哪个模式放下，一律算创造台。
        //   以前只有创造模式放的才算，生存放的 points=0 →
        //     ① 右键补弹被「台子里没有弹药点了」挡住（隐性 bug）
        //     ② 被苦力怕/火焰烤时威力 = 4 + 0/500 = 4，跟 TNT 一样（主人说的「威力好少」）
        //   现在统一成创造台：补弹无限、殉爆按 creativeExplosionPower。
        //   不想要核弹请关 tuning.station.detonate。
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof AmmoStationBlockEntity be) {
            be.setCreativePlaced(true);
        }
    }

    /**
     * 被爆炸波及 —— 这里是**唯一**能在方块消失前拿到它的钩子（2026-11-16 三次整改后定稿）。
     *
     * MC 在 Explosion#finalizeExplosion 里逐个方块调用这个方法，
     * 此时 BlockEntity 还在，参数直接给 BlockPos 和 Explosion。
     *
     * 详细比较（为什么不用 ExplosionEvent.Detonate / Start）见
     * {@link StationHazardHandler} 的类注释。
     */
    @Override
    public void wasExploded(Level level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
        super.wasExploded(level, pos, explosion);
        if (level.isClientSide()) {
            return;
        }
        if (level.getBlockEntity(pos) instanceof AmmoStationBlockEntity be) {
            StationHazardHandler.onStationCaughtInExplosion(level, pos, explosion, be);
        }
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

        ItemStack held = player.getMainHandItem();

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
                player.displayClientMessage(Component.literal(String.format(
                        "§c台子满了（%d / %d 点），子弹没动",
                        station.getPoints(), station.capacity()))
                        .withStyle(net.minecraft.ChatFormatting.RED), true);
                return InteractionResult.SUCCESS;
            }
            // 只扣真正存进去的那部分发数，剩下留在手上（别整组蒸发）
            int consumed = added / weight;
            if (consumed <= 0) {
                // 2026-11-17 修（零头白得刷点）：addPoints 已经把 added 写进台子了，
                // 但一发都扣不出来 → 必须把这部分点数退回去，否则反复右键能一点一点刷满。
                station.setPoints(station.getPoints() - added);
                player.displayClientMessage(Component.literal(String.format(
                        "§c台子快满了（%d / %d 点），这一发都塞不下",
                        station.getPoints(), station.capacity()))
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
            player.displayClientMessage(Component.literal(String.format(
                    "§a存入 %d 发（+%d 弹药点，台内共 %d / %d）",
                    consumed, credited, station.getPoints(), station.capacity())), true);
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
                player.displayClientMessage(Component.literal(String.format(
                        "§a灌满 %d 个补给包（每个 +%d 弹药点）", held.getCount(), added)), true);
            } else if (pack.isFull(held)) {
                player.displayClientMessage(Component.literal("§7已经满了")
                        .withStyle(net.minecraft.ChatFormatting.GRAY), true);
            } else {
                player.displayClientMessage(Component.literal("§7铁罐必须把里面的弹药完全用完，才能重新封装")
                        .withStyle(net.minecraft.ChatFormatting.GRAY), true);
            }
            return InteractionResult.SUCCESS;
        }

        // ===== 默认：一键补满全部 =====
        // 2026-12-10 主人定：这方块就叫「创造弹药箱」，那它**永远是创造台** ——
        //   生存模式放下来的也是。不管谁放的、谁用的，一律不扣点、不看台内点数。
        //   （以前是「创造模式放的才无限，生存放的初始 0 点」，主人说这叫隐性 bug）
        //   既然恒无限，点数机制在这条路径上彻底不参与：不读、不扣、不校验。
        int spent = AmmoDataStore.refillAllWithBudget(player, Integer.MAX_VALUE);

        // ===== 特殊池（能量枪那 11 条口径）=====
        // 2026-12-08 修（主人：「创造弹药箱依旧没法右键」）。
        //   上面这行只补 7 类**实体弹药表**，特殊池一点不碰。
        //   于是：7 类表早就满了 → spent 恒为 0 → 台子看起来「右键没反应」，
        //   手里的能量枪照样打不动（特殊池还在一点点往下掉）。
        //   创造台对谁都无限，顺手把隐藏池也拉满，这才是主人要的「一键补满」。
        int spCap = SpecialPool.capacity();
        int spBefore = SpecialPool.getOrInit(sp);
        int spAdded = 0;
        if (Config.specialCrateFill && spBefore < spCap) {
            SpecialPool.set(sp, spCap);
            spAdded = spCap - spBefore;
        }

        AmmoNetwork.syncAll(sp);

        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药台] 玩家 {} 补满弹药表（创造台·不扣点），补了 {} 点，特殊池 +{} → {}/{}",
                    player.getName().getString(), spent,
                    spAdded, SpecialPool.get(sp), spCap);
        }
        // 2026-12-08 主人定：文案不主动提特殊池，玩家视角只有「弹药够了没有」。
        // 2026-12-10：创造台不扣点，所以文案不再写「消耗 N 弹药点」。
        if (spent > 0 || spAdded > 0) {
            player.displayClientMessage(Component.literal(
                    "§a已补满（创造台 · 不扣点）"), true);
        } else {
            player.displayClientMessage(Component.literal("§7弹药都是满的")
                    .withStyle(net.minecraft.ChatFormatting.GRAY), true);
        }

        return InteractionResult.SUCCESS;
    }
}