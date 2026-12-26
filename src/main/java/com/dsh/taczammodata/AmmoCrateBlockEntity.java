package com.dsh.taczammodata;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 生存弹药箱的方块实体（2026-11-09 起）。
 *
 * 和创造弹药台分工：
 *   台子 = 「变」，凭空填满，点数制、创造专属
 *   箱子 = 「搬」，只能搬运箱子里的存量，生存可合成
 *
 * 三档箱子共用这一个实体，档位从方块本身取（AmmoCrateBlock.tier）。
 *
 * 2026-11-14：客户端同步走 BE 数据广播（getUpdatePacket + setChanged 里
 * sendBlockUpdated），界面上的容量 / 存量 / 待分配都读客户端镜像。
 */
public class AmmoCrateBlockEntity extends BlockEntity {

    private final AmmoCrateData data;
    private final AmmoCrateCooking cooking;

    /** 热源检测计时（2026-11-16 新增：箱子也易燃易爆了） */
    private int hazardTicks = 0;
    /** 警告冷却：到这个 tick 之前不重复提醒 */
    private int warnCooldownUntil = 0;

    public AmmoCrateBlockEntity(BlockPos pos, BlockState state) {
        super(TaczAmmoData.AMMO_CRATE_BE.get(), pos, state);
        AmmoCrateData.Tier tier = state.getBlock() instanceof AmmoCrateBlock crate
                ? crate.tier
                : AmmoCrateData.Tier.BASIC;
        this.data = new AmmoCrateData(tier);
        this.cooking = new AmmoCrateCooking(data);
    }

    public AmmoCrateData data() {
        return data;
    }

    public AmmoCrateCooking cooking() {
        return cooking;
    }

    /**
     * 每 tick：左槽弹料制作 + 右槽子弹折算 + **热源检测**（2026-11-16 新增）。
     * 两者都会改变 pending，变化了才广播，避免每 tick 一包。
     */
    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  AmmoCrateBlockEntity be) {
        // ===== 热源检测（2026-11-16 新增：箱子也易燃易爆了，和文案对齐）=====
        be.hazardTicks++;
        if (be.hazardTicks % 20 == 0) {
            float power = be.explosionPower();
            if (HazardUtil.selfDetonateIfHeated(level, pos, power)) {
                return;   // 炸了就别再跑制作了
            }
            // 2026-12-14 主人定：空箱子不会炸，就别再喊「再靠近就会炸」了
            if (power > 0.0F) {
                long[] until = {be.warnCooldownUntil};
                HazardUtil.warnNearbyHeat(level, pos, be.hazardTicks, until);
                be.warnCooldownUntil = (int) until[0];
            }
        }

        boolean changed = false;
        if (be.cooking.tick(level.random)) {
            changed = true;
        }
        if (be.cooking.convertAmmo() > 0) {
            changed = true;
        }
        if (changed) {
            be.setChanged();
        }
    }

    /**
     * 殉爆威力（2026-11-16 新增）。
     *
     * 和弹药台不同，箱子的「火药量」就是它存的东西：
     *   · 分类存量各占一定点数
     *   · pending（待分配点数）也算
     *   · 两个输入槽也算燃料：弹料按每个的产出算，子弹按口径权重折算（2026-12-14 起）
     *
     * 公式（2026-12-14 主人定，要跟着箱里的量动态变）：
     *   威力 = 装满程度 × 这一档的满箱威力 × 扩容加成，封顶读配置。
     *   · 装满程度 = 箱内点数（含两个输入槽）÷ 当前总容量
     *   · 满箱威力：初级 4（= TNT）/ 中级 8 / 高级 16，读配置 `tuning.crateBlastFull.*`
     *   · 扩容加成：没扩容 ×1，每升一级扩容平均加一档，下界合金 ×4（`tuning.crateBlastUpgradeFactor`）
     *     → 高级箱满扩容后装满 = 64，只有它追得上创造弹药箱
     *
     * 空箱子返回 0 —— 不炸，方块也不会被删（{@link HazardUtil} 见 0 直接放手）。
     * 以前是「基础 4 + 存量/500」：空箱也有一块 TNT 的威力，装满的箱子各档又差不了多少。
     */
    public float explosionPower() {
        // 2026-12-10：两条爆炸路径都关掉时返回 0 兜底（和弹药台同一套规矩）
        if (Config.stationExplosionDisabled()) {
            return 0.0F;
        }
        // 箱内一共值多少点：已存的 + 两个输入槽里还没转化的
        int inside = data.totalPoints() + cooking.pending();
        if (!cooking.fuel().isEmpty()) {
            inside += cooking.fuel().getCount() * Config.cratePointsPerMaterial;
        }
        // 2026-12-14 主人定：子弹按这槽实际能转出的点数算（口径权重），不再一律每发 4 点
        inside += cooking.ammoInputPoints();

        // 2026-12-14 主人定：空箱子不炸
        int capacity = data.genericCapacity();
        if (inside <= 0 || capacity <= 0) {
            return 0.0F;
        }
        float fill = Math.min(1.0F, inside / (float) capacity);

        float fullPower = switch (data.tier()) {
            case BASIC -> (float) Config.crateBlastFullBasic;
            case INTERMEDIATE -> (float) Config.crateBlastFullIntermediate;
            case ADVANCED -> (float) Config.crateBlastFullAdvanced;
        };
        int maxLevel = Math.max(1, CrateUpgradeType.CAPACITY.maxLevel);
        int level = Math.min(maxLevel, data.upgradeLevel());
        float factor = 1.0F + ((float) Config.crateBlastUpgradeFactor - 1.0F) * level / maxLevel;

        // 2026-12-10：跟弹药台统一封顶到 64（主人定的一版上限）
        float cap = (float) Math.min(64, Config.explosionPowerCap);
        return Math.max(0.0F, Math.min(cap, fill * fullPower * factor));
    }

    /**
     * 数据一变就推给附近客户端。
     * 界面里的容量条、分类存量、待分配点数全靠这条链路刷新。
     */
    @Override
    public void setChanged() {
        super.setChanged();
        if (this.level != null && !this.level.isClientSide) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(),
                    this.getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /**
     * ⚠️ 原版默认实现返回**空 CompoundTag**，客户端收到空包后 load 不到 "Crate"，
     * 镜像永远是 0 —— 这就是"里面消耗了但界面不涨条"的根因。
     */
    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        CompoundTag root = data.save();
        cooking.save(root);
        tag.put("Crate", root);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Crate")) {
            CompoundTag root = tag.getCompound("Crate");
            data.load(root);
            cooking.load(root);
        }
    }
}