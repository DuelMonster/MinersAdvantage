package uk.co.duelmonster.minersadvantage.common.services.input;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps rapid block breaks from queuing a pile of harvesting workers before the first one gets moving.
 */
public final class BlockBreakProcessorCooldown {
  public static final long COOLDOWN_TICKS = 5L;

  private final Map<Long, Long> lastTriggerTicks = new ConcurrentHashMap<>();

  /**
   * Accept a player's processor trigger after the previous one has cleared its short cooldown.
   */
  public boolean tryTrigger(long playerId, long currentTick) {
    AtomicBoolean accepted = new AtomicBoolean();
    lastTriggerTicks.compute(playerId, (ignored, lastTriggerTick) -> {
      if (lastTriggerTick == null
          || currentTick < lastTriggerTick
          || currentTick - lastTriggerTick >= COOLDOWN_TICKS) {
        accepted.set(true);
        return currentTick;
      }
      return lastTriggerTick;
    });
    return accepted.get();
  }

  /**
   * Forget cooldown state when its player session ends.
   */
  public void clear(long playerId) {
    lastTriggerTicks.remove(playerId);
  }
}
