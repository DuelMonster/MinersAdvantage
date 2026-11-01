package uk.co.duelmonster.minersadvantage.agent;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import uk.co.duelmonster.minersadvantage.common.config.CommonConfig;
import uk.co.duelmonster.minersadvantage.common.config.IlluminationConfig;
import uk.co.duelmonster.minersadvantage.common.config.MAServerRootConfig;
import uk.co.duelmonster.minersadvantage.common.config.VeinationConfig;
import uk.co.duelmonster.minersadvantage.common.config.VentilationConfig;
import uk.co.duelmonster.minersadvantage.common.feature.mining.VentilationGeometry;
import uk.co.duelmonster.minersadvantage.common.services.input.IlluminationTriggerPolicy;
import uk.co.duelmonster.minersadvantage.common.services.utility.VeinationRuntimeService;

import java.util.Deque;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.function.BooleanSupplier;

/**
 * Vent-shaft worker that carves vertical volumes and optionally ladders/torch support for downward runs.
 */
public class VentilationAgent extends Agent {
  private record VentTarget(BlockPos pos, int depth, boolean centerColumn) {
  }

  private final BlockPos origin;
  private final Direction direction;
  private final VentilationConfig config;
  private final Queue<VentTarget> queue = new LinkedList<>();
  private final Deque<BlockPos> ladderQueue = new LinkedList<>();
  private int dug = 0;
  private final int ticksPerBlock;
  private final int maxBlocksPerTick;
  private final boolean mineVeins;
  private final CommonConfig commonConfig;
  private final VeinationRuntimeService veinationRuntime;
  private final VeinationConfig veinationConfig;
  private final IlluminationConfig illuminationConfig;
  private final BooleanSupplier illuminationEnabled;
  private ItemStack veinationTriggerTool;
  private int ladderPlacements = 0;
  private BlockPos lowestDugPos;
  private boolean bottomTorchProcessed = false;
  private int activeVentLayer = Integer.MIN_VALUE;
  private boolean activeVentLayerHasNonAir = false;
  private boolean ventEmptyLayerAborted = false;

  /**
   * Convenience constructor with downward direction and default config.
   */
  public VentilationAgent(ServerPlayer player, BlockPos origin, int length) {
    this(player, origin, Direction.DOWN, new VentilationConfig(true, 1, Math.max(1, length), 1, 8), new CommonConfig());
  }

  /**
   * Convenience constructor with explicit ventilation/common config.
   */
  public VentilationAgent(ServerPlayer player, BlockPos origin, VentilationConfig config, CommonConfig commonConfig) {
    this(player, origin, Direction.DOWN, config, commonConfig);
  }

  /**
   * Constructor with explicit direction and default veination wiring.
   */
  public VentilationAgent(ServerPlayer player, BlockPos origin, Direction direction, VentilationConfig config,
      CommonConfig commonConfig) {
    this(player, origin, direction, config, commonConfig, null, null);
  }

  /**
   * Constructor with optional veination runtime service.
   */
  public VentilationAgent(
      ServerPlayer player,
      BlockPos origin,
      Direction direction,
      VentilationConfig config,
      CommonConfig commonConfig,
      VeinationRuntimeService veinationRuntime,
      VeinationConfig veinationConfig) {
    this(player, origin, direction, config, commonConfig, veinationRuntime, veinationConfig, ItemStack.EMPTY);
  }

  /**
   * Full constructor that seeds dig queue and optional ladder queue.
   */
  public VentilationAgent(
      ServerPlayer player,
      BlockPos origin,
      Direction direction,
      VentilationConfig config,
      CommonConfig commonConfig,
      VeinationRuntimeService veinationRuntime,
      VeinationConfig veinationConfig,
      ItemStack veinationTriggerTool) {
    this(player, origin, direction, config, commonConfig, veinationRuntime, veinationConfig, veinationTriggerTool,
        MAServerRootConfig.defaults().illumination());
  }

  /**
   * Full constructor that also receives effective Illumination settings for the bottom torch.
   */
  public VentilationAgent(
      ServerPlayer player,
      BlockPos origin,
      Direction direction,
      VentilationConfig config,
      CommonConfig commonConfig,
      VeinationRuntimeService veinationRuntime,
      VeinationConfig veinationConfig,
      ItemStack veinationTriggerTool,
      IlluminationConfig illuminationConfig) {
    this(
        player,
        origin,
        direction,
        config,
        commonConfig,
        veinationRuntime,
        veinationConfig,
        veinationTriggerTool,
        illuminationConfig,
        () -> illuminationConfig != null && illuminationConfig.enabled());
  }

  /**
   * Full constructor that keeps the delayed bottom-light request tied to current feature state.
   */
  public VentilationAgent(
      ServerPlayer player,
      BlockPos origin,
      Direction direction,
      VentilationConfig config,
      CommonConfig commonConfig,
      VeinationRuntimeService veinationRuntime,
      VeinationConfig veinationConfig,
      ItemStack veinationTriggerTool,
      IlluminationConfig illuminationConfig,
      BooleanSupplier illuminationEnabled) {
    super(player, commonConfig == null ? new CommonConfig() : commonConfig);
    this.origin = origin;
    this.direction = direction == Direction.UP ? Direction.UP : Direction.DOWN;
    this.config = config == null ? MAServerRootConfig.defaults().ventilation() : config;
    this.ticksPerBlock = commonConfig == null ? 1 : Math.max(1, commonConfig.ticksPerBlock());
    int globalMaxBlocksPerTick = commonConfig == null ? 1 : Math.max(1, commonConfig.maxBlocksPerTick());
    this.maxBlocksPerTick = Math.max(1, Math.min(globalMaxBlocksPerTick, this.config.processesPerTick()));
    this.mineVeins = commonConfig == null || commonConfig.mineVeins();
    this.commonConfig = commonConfig;
    this.veinationRuntime = veinationRuntime;
    this.veinationConfig = veinationConfig;
    this.illuminationConfig = illuminationConfig;
    this.illuminationEnabled = illuminationEnabled == null
        ? () -> illuminationConfig != null && illuminationConfig.enabled()
        : illuminationEnabled;
    this.veinationTriggerTool = veinationTriggerTool == null ? ItemStack.EMPTY : veinationTriggerTool.copy();

    for (VentilationGeometry.Target target : VentilationGeometry.targets(
        this.direction == Direction.UP,
        this.config.width(),
        this.config.height(),
        this.config.depth())) {
      queue.add(new VentTarget(
          origin.offset(target.xOffset(), target.yOffset(), target.zOffset()).immutable(),
          target.layer(),
          target.centerColumn()));
    }

    if (this.direction == Direction.DOWN && this.config.placeLadders()) {
      ladderQueue.addLast(origin.immutable());
    }
  }

  /**
   * Per-tick ventilation loop with carve phase then ladder/torch placement phase.
   */
  @Override
  /**
   * t ic k exists so this path stays predictable and easier to debug when things get weird.
   */
  public boolean tick() {
    if (!shouldProcessThisTick(ticksPerBlock)) {
      return false;
    }

    int count = 0;
    while (!queue.isEmpty() && count < maxBlocksPerTick) {
      VentTarget target = queue.poll();
      BlockPos pos = target == null ? null : target.pos();
      if (target == null) {
        continue;
      }

      if (target.depth() != activeVentLayer) {
        if (activeVentLayer > 0 && !activeVentLayerHasNonAir) {
          ventEmptyLayerAborted = true;
          queue.clear();
          break;
        }
        activeVentLayer = target.depth();
        activeVentLayerHasNonAir = false;
      }

      BlockState state = world.getBlockState(pos);
      if (!state.isAir()) {
        activeVentLayerHasNonAir = true;
        BreakOutcome breakOutcome = breakBlockWithTool(pos, veinationTriggerTool);
        if (breakOutcome.broken()) {
          veinationTriggerTool = breakOutcome.toolAfterBreak().copy();
          maybeFanOutVeination(pos, state, mineVeins, this.commonConfig, veinationRuntime, veinationConfig,
              veinationTriggerTool);
          dug++;
          count++;

          if (direction == Direction.DOWN) {
            lowestDugPos = pos.immutable();
            if (config.placeLadders() && target.centerColumn()) {
              // Prepended so ladder placement runs from far-to-near once digging completes.
              ladderQueue.addFirst(pos.immutable());
            }
          }
        }
      }
    }

    boolean diggingComplete = queue.isEmpty();
    if (diggingComplete) {
      if (direction == Direction.DOWN && !bottomTorchProcessed && count < maxBlocksPerTick) {
        bottomTorchProcessed = true;
        if (lowestDugPos != null) {
          ladderQueue.remove(lowestDugPos);
          maybeQueueBottomIllumination();
        }
        count++;
      }

      while (count < maxBlocksPerTick && !ladderQueue.isEmpty()) {
        BlockPos ladderPos = ladderQueue.pollFirst();
        tryPlaceLadder(ladderPos);
        count++;
      }
    }

    boolean placementComplete = ladderQueue.isEmpty() && (direction != Direction.DOWN || bottomTorchProcessed);
    if (diggingComplete && placementComplete) {
      return finish(ventEmptyLayerAborted ? "ventilation empty layer"
          : (queue.isEmpty() ? "ventilation queue exhausted" : "ventilation target reached"));
    }
    return false;
  }

  private void maybeQueueBottomIllumination() {
    if ((commonConfig != null && !commonConfig.autoIlluminate())
        || !IlluminationTriggerPolicy.isEnabled(illuminationEnabled.getAsBoolean(), illuminationConfig)) {
      return;
    }

    AgentManager manager = AgentManager.get();
    if (manager.getAgentsOfType(player, IlluminationAgent.class).stream()
        .noneMatch(agent -> agent.owns(lowestDugPos))) {
      manager.addAgent(player,
          new IlluminationAgent(player, List.of(lowestDugPos), illuminationConfig, commonConfig, illuminationEnabled));
    }
  }

  /**
   * Attempt ladder placement at position using available inventory ladders.
   */
  private void tryPlaceLadder(BlockPos pos) {
    int ladderSlot = findLadderInInventory();
    if (ladderSlot < 0) {
      return;
    }
    if (!world.getBlockState(pos).canBeReplaced()) {
      return;
    }

    Direction[] sides = { Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST };
    for (Direction wallDir : sides) {
      BlockPos supportPos = pos.relative(wallDir);
      BlockState supportState = world.getBlockState(supportPos);
      if (supportState.isFaceSturdy(world, supportPos, wallDir.getOpposite())) {
        if (placeItemFromInventoryByUse(ladderSlot, supportPos, wallDir.getOpposite())) {
          ladderPlacements++;
        }
        return;
      }
    }
  }

  /**
   * Find first ladder slot in player inventory.
   */
  private int findLadderInInventory() {
    return findFirstInventorySlot(Items.LADDER);
  }

}
