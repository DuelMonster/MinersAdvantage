package uk.co.duelmonster.minersadvantage.agent;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import uk.co.duelmonster.minersadvantage.common.config.CommonConfig;
import uk.co.duelmonster.minersadvantage.common.config.IlluminationConfig;
import uk.co.duelmonster.minersadvantage.common.config.MAServerRootConfig;
import uk.co.duelmonster.minersadvantage.common.Functions;

import java.util.Collection;
import java.util.LinkedList;
import java.util.Queue;
import java.util.function.BooleanSupplier;

/**
 * Illumination worker that places torches through a queued area/radius while respecting light thresholds.
 */
public class IlluminationAgent extends Agent {
  private final BlockPos origin;
  private final IlluminationConfig config;
  private final Queue<BlockPos> queue = new LinkedList<>();
  private int placed = 0;
  private final int ticksPerBlock;
  private final int maxBlocksPerTick;
  private final BooleanSupplier illuminationEnabled;

  /**
   * Convenience constructor that delegates to default illumination config.
   */
  public IlluminationAgent(ServerPlayer player, BlockPos origin, int length) {
    this(player, origin, MAServerRootConfig.defaults().illumination(), new CommonConfig());
  }

  /**
   * Constructor variant that enqueues all block positions in an AABB area.
   */
  public IlluminationAgent(ServerPlayer player, AABB area, IlluminationConfig config, CommonConfig commonConfig) {
    this(player, area, config, commonConfig, () -> config == null || config.enabled());
  }

  /**
   * Constructor variant that rechecks feature availability while its queued work is running.
   */
  public IlluminationAgent(
      ServerPlayer player,
      AABB area,
      IlluminationConfig config,
      CommonConfig commonConfig,
      BooleanSupplier illuminationEnabled) {
    super(player);
    this.origin = new BlockPos((int) area.minX, (int) area.minY, (int) area.minZ);
    this.config = config == null ? MAServerRootConfig.defaults().illumination() : config;
    this.ticksPerBlock = commonConfig == null ? 1 : Math.max(1, commonConfig.ticksPerBlock());
    this.maxBlocksPerTick = commonConfig == null ? 1 : Math.max(1, commonConfig.maxBlocksPerTick());
    this.illuminationEnabled = illuminationEnabled == null ? this.config::enabled : illuminationEnabled;

    for (BlockPos pos : Functions.getAllPositionsInArea(area)) {
      queue.add(pos.immutable());
    }
  }

  /**
   * Constructor variant that enqueues an explicit position set (e.g. carved shape blocks).
   */
  public IlluminationAgent(ServerPlayer player, Collection<BlockPos> positions, IlluminationConfig config,
      CommonConfig commonConfig) {
    this(player, positions, config, commonConfig, () -> config == null || config.enabled());
  }

  /**
   * Constructor variant that rechecks feature availability while its queued work is running.
   */
  public IlluminationAgent(
      ServerPlayer player,
      Collection<BlockPos> positions,
      IlluminationConfig config,
      CommonConfig commonConfig,
      BooleanSupplier illuminationEnabled) {
    super(player);
    BlockPos first = (positions == null || positions.isEmpty()) ? player.blockPosition() : positions.iterator().next();
    this.origin = first.immutable();
    this.config = config == null ? MAServerRootConfig.defaults().illumination() : config;
    this.ticksPerBlock = commonConfig == null ? 1 : Math.max(1, commonConfig.ticksPerBlock());
    this.maxBlocksPerTick = commonConfig == null ? 1 : Math.max(1, commonConfig.maxBlocksPerTick());
    this.illuminationEnabled = illuminationEnabled == null ? this.config::enabled : illuminationEnabled;

    if (positions != null) {
      for (BlockPos pos : positions) {
        if (pos != null) {
          queue.add(pos.immutable());
        }
      }
    }
  }

  /**
   * Constructor variant that enqueues a configurable radius around origin.
   */
  public IlluminationAgent(ServerPlayer player, BlockPos origin, IlluminationConfig config, CommonConfig commonConfig) {
    this(player, origin, config, commonConfig, () -> config == null || config.enabled());
  }

  /**
   * Constructor variant that rechecks feature availability while its queued work is running.
   */
  public IlluminationAgent(
      ServerPlayer player,
      BlockPos origin,
      IlluminationConfig config,
      CommonConfig commonConfig,
      BooleanSupplier illuminationEnabled) {
    super(player);
    this.origin = origin;
    this.config = config == null ? MAServerRootConfig.defaults().illumination() : config;
    this.ticksPerBlock = commonConfig == null ? 1 : Math.max(1, commonConfig.ticksPerBlock());
    this.maxBlocksPerTick = commonConfig == null ? 1 : Math.max(1, commonConfig.maxBlocksPerTick());
    this.illuminationEnabled = illuminationEnabled == null ? this.config::enabled : illuminationEnabled;

    int horizontal = Math.max(0, this.config.radiusHorizontal());
    int vertical = Math.max(0, this.config.radiusVertical());
    for (int dy = -vertical; dy <= vertical; dy++) {
      for (int dx = -horizontal; dx <= horizontal; dx++) {
        for (int dz = -horizontal; dz <= horizontal; dz++) {
          if (dx == 0 && dy == 0 && dz == 0) {
            continue;
          }
          queue.add(origin.offset(dx, dy, dz).immutable());
        }
      }
    }
  }

  /**
   * Per-tick torch placement loop bounded by blocks-per-tick and block limit.
   */
  @Override
  /**
   * t ic k exists so this path stays predictable and easier to debug when things get weird.
   */
  public boolean tick() {
    if (!this.config.enabled() || !illuminationEnabled.getAsBoolean()) {
      return finish("illumination disabled");
    }

    if (!shouldProcessThisTick(ticksPerBlock)) {
      return false;
    }

    int count = 0;
    while (!queue.isEmpty() && count < maxBlocksPerTick) {
      if (!playerHasTorches()) {
        return finish("illumination area stopped: no torches in inventory");
      }
      BlockPos pos = queue.poll();
      BlockState state = world.getBlockState(pos);
      if (state.isAir() && shouldPlaceAt(pos)) {
        if (placeTorchWithInventory(pos, null)) {
          placed++;
          count++;
        }
      }
    }

    if (queue.isEmpty()) {
      return finish("illumination queue exhausted");
    }
    return false;
  }

  /**
   * Reports whether this agent already claims the given position (origin or still queued).
   */
  public boolean owns(BlockPos pos) {
    return pos != null && (pos.equals(origin) || queue.contains(pos));
  }

  /**
   * Check light threshold and torch-placeability at candidate position.
   */
  private boolean shouldPlaceAt(BlockPos pos) {
    int lightLevel = config.useBlockLight() ? world.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos)
        : world.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos);
    if (lightLevel > config.lowestLightLevel()) {
      return false;
    }

    return canPlaceTorchAt(pos, null);
  }
}
