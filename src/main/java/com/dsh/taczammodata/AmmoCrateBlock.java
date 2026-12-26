package com.dsh.taczammodata;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * 生存弹药箱（2026-11-14 第三轮）。
 *
 * 交互只剩两条：
 *   空手右键           → 打开界面（存入 / 分配全在界面里）
 *   潜行 + 空手右键    → 快速把待分配点数灌满（不开界面）
 *
 * 手持任何物品右键一律 PASS —— 不再支持"右键把子弹/弹料塞进箱子"，
 * 因为那条路径绕过界面，玩家看不到容量和待分配，体验是断的。
 *
 * 三档共用这一个类，`tier` 决定收哪些类别：
 *   初级 = 手枪 / 冲锋
 *   中级 = + 步枪 / 霰弹
 *   高级 = 全部
 */
public class AmmoCrateBlock extends Block implements EntityBlock {

    /**
     * 多方块的位置标记（2026-11-14）。
     *
     * 中级（1×2）：
     *   FRONT → 玩家放的那格，带 BlockEntity
     *   BACK  → 朝 facing 方向的延伸格
     *
     * 大型（2×2）：
     *   NW / NE / SW / SE → 相对基座的四个象限，只有 NW 带 BlockEntity
     *
     * 单格箱子（初级/高级）永远只有 FRONT。
     */
    public enum Part implements StringRepresentable {
        FRONT("front"), BACK("back"),
        NW("nw"), NE("ne"), SW("sw"), SE("se");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final EnumProperty<Part> PART =
            EnumProperty.create("part", Part.class);

    /** 朝向（两格箱子才用；单格/大型固定 north） */
    public static final DirectionProperty FACING = DirectionProperty.create("facing",
            Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);

    public final AmmoCrateData.Tier tier;

    public AmmoCrateBlock(Properties properties, AmmoCrateData.Tier tier) {
        super(properties);
        this.tier = tier;
        registerDefaultState(this.stateDefinition.any()
                .setValue(PART, Part.FRONT)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, FACING);
    }

    /** 这档箱子是不是两格（1×2） */
    public boolean isDouble() {
        return tier == AmmoCrateData.Tier.INTERMEDIATE;
    }

    /** 这档箱子是不是 2×2 大方块（2026-11-14 主人定：高级就是 2×2） */
    public boolean isQuad() {
        return tier == AmmoCrateData.Tier.ADVANCED;
    }

    /** 宽轴：从正面法线顺时针转 90°，与 blockstate 的 y 旋转一致（N→E→S→W） */
    public static Direction widthAxis(Direction facing) {
        return facing.getClockWise();
    }

    /** 后半方块在世界里的位置（横排在宽轴正方向） */
    public static BlockPos backPos(BlockPos front, Direction facing) {
        return front.relative(widthAxis(facing));
    }

    /** 从任意一格反推基座（带 BlockEntity 的那格；2×2 基座在宽轴低端 + 下层） */
    public BlockPos basePos(BlockPos pos, BlockState state) {
        Direction w = widthAxis(state.getValue(FACING));
        if (isQuad()) {
            return switch (state.getValue(PART)) {
                case NW -> pos.below();
                case SE -> pos.relative(w.getOpposite());
                case NE -> pos.relative(w.getOpposite()).below();
                default -> pos;   // SW = 基座
            };
        }
        if (isDouble() && state.getValue(PART) == Part.BACK) {
            return pos.relative(w.getOpposite());
        }
        return pos;
    }

    /** 这个方块占的所有格子（基座 + 延伸），延伸方向一律取宽轴 */
    private List<BlockPos> cellPositions(BlockPos base, BlockState state) {
        Direction w = widthAxis(state.getValue(FACING));
        List<BlockPos> cells = new ArrayList<>();
        cells.add(base);
        if (isQuad()) {
            // 立起来的 2×2 面：宽 2（沿宽轴）、高 2（上）、厚 1
            cells.add(base.above());
            cells.add(base.relative(w));
            cells.add(base.relative(w).above());
        } else if (isDouble()) {
            // 1×2 横排：两格沿宽轴并排，厚度仍是 1
            cells.add(base.relative(w));
        }
        return cells;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = defaultBlockState();
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        // 正面永远朝着玩家：玩家面朝方向的相反方向
        Direction facing = ctx.getHorizontalDirection().getOpposite();

        if (isQuad()) {
            // 2×2：点击的那格当基座，检查其余三格能不能放
            BlockState placed = state.setValue(PART, Part.SW).setValue(FACING, facing);
            for (BlockPos p : cellPositions(pos, placed)) {
                if (p.equals(pos)) {
                    continue;
                }
                if (!level.isEmptyBlock(p) || !level.getFluidState(p).isEmpty()) {
                    return null;   // 有障碍，放不下
                }
            }
            return placed;
        }

        if (isDouble()) {
            // 1×2 横排：第二格在宽轴正方向
            BlockPos back = pos.relative(widthAxis(facing));
            if (!level.isEmptyBlock(back) || !level.getFluidState(back).isEmpty()) {
                return null;   // 旁边没地方，放不下
            }
        }
        // 单格（初级）也要跟着玩家转 —— 之前漏了这一步，导致正面永远朝北
        state = state.setValue(FACING, facing);
        return state;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) {
            return;
        }
        Direction facing = state.getValue(FACING);
        Direction w = widthAxis(facing);
        if (isQuad()) {
            // 立起来的 2×2：基座在宽轴低端 + 下层，往上、往宽轴正方向各长一格
            BlockState s = defaultBlockState().setValue(FACING, facing);
            level.setBlock(pos.above(), s.setValue(PART, Part.NW), Block.UPDATE_ALL);
            level.setBlock(pos.relative(w), s.setValue(PART, Part.SE), Block.UPDATE_ALL);
            level.setBlock(pos.relative(w).above(), s.setValue(PART, Part.NE), Block.UPDATE_ALL);
            return;
        }
        if (!isDouble()) {
            return;
        }
        BlockPos back = backPos(pos, facing);
        BlockState backState = defaultBlockState()
                .setValue(PART, Part.BACK)
                .setValue(FACING, facing);
        level.setBlock(back, backState, Block.UPDATE_ALL);
    }

    /** 2026-11-16（A1/C4）：同组连带清理的重入保护 */
    private static final ThreadLocal<Boolean> CLEANING = ThreadLocal.withInitial(() -> false);

    /**
     * 2026-11-16 修（A1/C4）：任意一格被移除时（爆炸、被替换、其它模组拆方块），
     * 把同组其它格一并清掉，避免留下孤儿方块：
     *   中级炸掉一格 → 剩一格打不开；高级炸掉基座 → 其余三格还飘着。
     *
     * 玩家自己拆走 playerWillDestroy（带掉落 + 抑制掉落），这里只兜底非玩家路径。
     * movedByPiston=true 跳过：活塞推动属于"搬运"不是"销毁"，顺手清会把整组抹掉。
     */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !movedByPiston && !state.is(newState.getBlock())
                && (isQuad() || isDouble()) && !CLEANING.get()) {
            CLEANING.set(true);
            try {
                BlockPos base = basePos(pos, state);
                for (BlockPos other : cellPositions(base, state)) {
                    if (!other.equals(pos) && level.getBlockState(other).is(this)) {
                        level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            } finally {
                CLEANING.set(false);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos base = basePos(pos, state);

            if (!player.isCreative()) {
                ItemStack drop = new ItemStack(this);
                if (level.getBlockEntity(base) instanceof AmmoCrateBlockEntity crate
                        && (!crate.data().isEmpty() || crate.cooking().hasContent())) {
                    CompoundTag beTag = crate.saveWithoutMetadata();
                    if (!beTag.isEmpty()) {
                        drop.getOrCreateTag().put("BlockEntityTag", beTag);
                    }
                }
                Block.popResource(level, pos, drop);
            }

            // 1×2 / 2×2：其余格子一起删（不各自掉落）
            for (BlockPos other : cellPositions(base, state)) {
                if (!other.equals(pos) && level.getBlockState(other).getBlock() == this) {
                    level.setBlock(other, Blocks.AIR.defaultBlockState(),
                            Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_CLIENTS);
                }
            }
            level.removeBlock(pos, false);
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    /**
     * 被爆炸波及 → 二次殉爆（2026-11-16 新增，和弹药台一个规矩）。
     *
     * 三个弹药箱现在都易燃易爆了，和文案里的热源警告对得上。
     * 威力按箱内存量算（见 {@link AmmoCrateBlockEntity#explosionPower()}），
     * 所以空箱只是普通爆炸，塞满的箱子才炸得狠。
     *
     * ===== 2026-12-26 重做：从 wasExploded 换到 onBlockExploded =====
     *
     * 反编译 Forge 47.4.28 的 IForgeBlock#onBlockExploded，顺序是：
     *   ① level.setBlock(pos, AIR, 3)      ← 方块和方块实体在这里就没了（onRemove 连带清理也在这一步跑）
     *   ② self().wasExploded(level, pos, explosion)
     * 所以在 wasExploded 里 getBlockEntity(pos) **永远是 null**（多格箱还因为 toBlow 是随机打乱的，
     * 谁先被扫到不确定）。11-16 那版加的「拿不到实体就 return」等于把殉爆整个关掉了。
     *
     * onBlockExploded 是 Forge 这个钩子的入口，**方块、方块实体、BlockState 都还在**，
     * 而且带着 BlockState，多格箱从任意一格都能反推基座。
     */
    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos,
                                net.minecraft.world.level.Explosion explosion) {
        if (!level.isClientSide()) {
            // 基座带方块实体（存量在那儿）。同组其它格下面会被连带清理成空气，
            // 空气状态不会再进到这个方法，所以一个箱子一次爆炸只会排一次。
            BlockPos base = basePos(pos, state);
            if (level.getBlockEntity(base) instanceof AmmoCrateBlockEntity crate) {
                HazardUtil.chainDetonate(level, base, crate.explosionPower());
            }
        }
        // 原版/Forge 的默认实现：设成空气（顺带 onRemove 清掉同组其它格）+ wasExploded
        super.onBlockExploded(state, level, pos, explosion);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        BlockPos base = basePos(pos, state);
        if (!base.equals(pos)) {
            return this.useFront(level.getBlockState(base), level, base, player, hand, hit);
        }
        return this.useFront(state, level, pos, player, hand, hit);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        Part part = state.getValue(PART);
        if (isQuad()) {
            return part == Part.SW ? new AmmoCrateBlockEntity(pos, state) : null;
        }
        if (part == Part.BACK) {
            return null;
        }
        return new AmmoCrateBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof AmmoCrateBlockEntity crate) {
                AmmoCrateBlockEntity.serverTick(lvl, pos, st, crate);
            }
        };
    }

    /**
     * 真正的交互（前半专用）。
     *
     * 2026-11-14 主人定：右键别设太死。除了**枪**、**方块**，其他东西
     * （镐子、斧头、材料、食物、补给包……）右键也直接开界面/灌包。
     */
    private InteractionResult useFront(BlockState state, Level level, BlockPos pos, Player player,
                                       InteractionHand hand, BlockHitResult hit) {
        // ⚠️ 2026-12-09 修（主人报「副手有东西就没法 Shift 右键快速补弹」）：
        //   原来这里是 player.getMainHandItem()，把 hand 参数整个丢掉了。
        //   副手有物品时 Forge 会跳过 block.use()（根因见 CrateInteractHandler 的长注释），
        //   我们靠 RightClickBlock 里 setUseBlock(ALLOW) 强行回到这里，
        //   那就必须用**真正点下去的那只手**，否则副手交互时手上物品永远取错。
        ItemStack held = player.getItemInHand(hand);
        // ⚠️⚠️ 2026-12-08 修 bug（主人报「shift 右键不能快速补单」）：
        //
        //   原来这两行是：
        //       if (!canOpenWith(held)) return InteractionResult.PASS;
        //   而潜行补弹那段在**它下面**。canOpenWith 对「枪」和「方块」返回 false，
        //   于是：
        //       · 手持枪  → PASS → 潜行右键 = 什么都没发生
        //       · 手持方块 → PASS → 同上
        //   玩家最自然的动作恰恰是**拿着枪跑到箱子前补弹**，正好被这条挡死。
        //
        //   现在：潜行优先。潜行 = 明确的「我要快速补弹」意图，
        //   不再受手持物品限制（潜行时对着箱子右键本来也不会触发枪的瞄准/方块的放置）。
        boolean sneaking = player.isShiftKeyDown();
        if (!sneaking && !canOpenWith(held)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.sidedSuccess(true);
        }
        if (!(level.getBlockEntity(pos) instanceof AmmoCrateBlockEntity crate)) {
            return InteractionResult.PASS;
        }

        // ===== 补给包：右键把箱子待分配点数灌进包里（不开界面）=====
        if (held.getItem() instanceof EmergencyPackItem pack) {
            // ⚠️ 一摞包共享同一份 NBT：必须拆一件出来单独灌，否则一次灌整摞 = 刷点
            ItemStack target = held;
            boolean split = held.getCount() > 1;
            if (split) {
                target = held.copy();
                target.setCount(1);
            }
            int pending = crate.cooking().pending();
            int added = pack.fill(target, pending);
            if (added > 0) {
                crate.cooking().setPending(pending - added);
                crate.setChanged();
                if (split) {
                    held.shrink(1);
                    if (!player.getInventory().add(target)) {
                        player.drop(target, false);
                    }
                }
                if (player instanceof ServerPlayer sp) {
                    sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.crate.poured", added, pack.remaining(target))
                            .withStyle(net.minecraft.ChatFormatting.GREEN), true);
                }
            } else if (player instanceof ServerPlayer sp) {
                sp.displayClientMessage(pack.isFull(target) ? net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.crate.pack_full") : net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.crate.pack_cannot_fill")
                        .withStyle(net.minecraft.ChatFormatting.GRAY), true);
            }
            return InteractionResult.SUCCESS;
        }

        // 老存档里箱子自己的分类存量先并进待分配，不然这些子弹永远发不出去
        crate.cooking().absorbStored();

        // ===== 潜行 + 空手 → 把待分配点数全部发到玩家弹药表（不开界面）=====
        if (sneaking) {
            int poured = 0;
            for (AmmoCategory c : AmmoCategory.values()) {
                if (!crate.data().tier().allows(c)) {
                    continue;
                }
                int pending = crate.cooking().pending();
                if (pending <= 0) {
                    break;
                }
                int room = AmmoDataStore.capacity(player, c) - AmmoDataStore.get(player, c);
                if (room <= 0) {
                    continue;
                }
                int use = Math.min(pending, room);
                int added = AmmoDataStore.add(player, c, use);
                crate.cooking().setPending(pending - added);
                poured += added;
            }

            // 2026-12-08：8 类吃饱后，剩下的零头顺手补特殊池（跟界面「全部补满」一个规矩）。
            //   ⚠️ 必须放在 8 类分配循环**之后**，否则会抢走本该给 8 类的点数。
            // 2026-12-19 主人定：特殊池只有中级、高级箱会给（见 AmmoCrateData.Tier.feedsSpecialPool）
            int poolAdded = 0;
            if (player instanceof ServerPlayer sp0 && Config.specialCrateFill
                    && crate.data().tier().feedsSpecialPool()) {
                boolean full = true;
                for (AmmoCategory c : AmmoCategory.values()) {
                    if (!crate.data().tier().allows(c)) {
                        continue;
                    }
                    if (AmmoDataStore.get(sp0, c) < AmmoDataStore.capacity(sp0, c)) {
                        full = false;
                        break;
                    }
                }
                int lack = SpecialPool.lack(sp0);
                int pending = crate.cooking().pending();
                if (full && lack > 0 && pending > 0) {
                    int ratio = Math.max(1, Config.specialCrateRatio);
                    int give = Math.min(lack, pending / ratio);
                    if (give > 0) {
                        SpecialPool.add(sp0, give);
                        crate.cooking().setPending(pending - give * ratio);
                        poolAdded = give;
                    }
                }
            }

            if (poured > 0 || poolAdded > 0) {
                crate.setChanged();
            }
            if (player instanceof ServerPlayer sp) {
                if (poured > 0 || poolAdded > 0) {
                    ReloadHandler.syncGunsToTable(sp);
                    AmmoNetwork.syncAll(sp);
                    net.minecraft.network.chat.MutableComponent msg = net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.crate.quick_resupply", poured);
                    if (poolAdded > 0 && poured == 0) {
                        // 2026-12-08 主人定：不主动提特殊池。8 类早就满了、只补了池子时，
                        //   仍要让玩家看到「有反应」，所以给一句中性的补满提示。
                        msg = net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.crate.quick_resupply_full");
                    }
                    sp.displayClientMessage(msg
                            .withStyle(net.minecraft.ChatFormatting.GREEN), true);
                } else {
                    sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.crate.no_pending")
                            .withStyle(net.minecraft.ChatFormatting.GRAY), true);
                }
            }
            return InteractionResult.SUCCESS;
        }

        // ===== 右键 → 打开界面（手持工具/材料也可以）=====
        if (player instanceof ServerPlayer sp) {
            // 开界面前先同步一次玩家弹药表，保证界面里的「当前/上限」不是旧缓存
            AmmoNetwork.syncAll(sp);
            // ⚠️ 必须走 Forge 的 openScreen 并带上 pos，原版 openMenu 不会写附加数据，
            //    客户端 IContainerFactory.create 里的 buf 会是 null，界面直接崩。
            net.minecraftforge.network.NetworkHooks.openScreen(sp,
                    new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, p) -> new AmmoCrateMenu(id, inv, crate, pos),
                            net.minecraft.network.chat.Component.translatable("gui.tacz_ammodata.crate.title", crate.data().tier().displayNameComponent())),
                    buf -> {
                        buf.writeBlockPos(pos);
                        buf.writeVarInt(crate.data().tier().ordinal());
                    });
        }
        return InteractionResult.CONSUME;
    }

    /**
     * 手持这个物品时，右键箱子还要不要按"开界面"处理。
     *
     * 2026-11-14 主人定：只有枪和方块例外，其他都放开。
     *   - 枪：右键是瞄准/射击，不能抢
     *   - 方块：右键是放置，不能抢
     *   - 其余（镐子、斧头、食物、材料……）→ 开界面
     */
    private static boolean canOpenWith(ItemStack held) {
        if (held.isEmpty()) {
            return true;
        }
        if (held.getItem() instanceof com.tacz.guns.api.item.IGun) {
            return false;
        }
        if (held.getItem() instanceof net.minecraft.world.item.BlockItem) {
            return false;
        }
        return true;
    }
}