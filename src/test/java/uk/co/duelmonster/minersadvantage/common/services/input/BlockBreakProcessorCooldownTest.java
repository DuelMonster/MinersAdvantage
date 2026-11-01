package uk.co.duelmonster.minersadvantage.common.services.input;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BlockBreakProcessorCooldownTest {
  @Test
  void blocksRapidRepeatTriggerAndAllowsItAfterFiveServerTicks() {
    BlockBreakProcessorCooldown cooldown = new BlockBreakProcessorCooldown();

    assertTrue(cooldown.tryTrigger(17L, 100L));
    assertFalse(cooldown.tryTrigger(17L, 104L));
    assertTrue(cooldown.tryTrigger(17L, 105L));
  }

  @Test
  void tracksPlayersIndependentlyAndClearsCooldownOnLogout() {
    BlockBreakProcessorCooldown cooldown = new BlockBreakProcessorCooldown();

    assertTrue(cooldown.tryTrigger(17L, 100L));
    assertTrue(cooldown.tryTrigger(42L, 100L));
    assertFalse(cooldown.tryTrigger(17L, 101L));

    cooldown.clear(17L);
    assertTrue(cooldown.tryTrigger(17L, 101L));
  }
}
