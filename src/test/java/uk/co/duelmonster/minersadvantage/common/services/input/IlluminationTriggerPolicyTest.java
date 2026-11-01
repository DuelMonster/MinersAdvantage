package uk.co.duelmonster.minersadvantage.common.services.input;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import uk.co.duelmonster.minersadvantage.common.config.IlluminationConfig;

class IlluminationTriggerPolicyTest {
  @Test
  void requiresBothFeatureAndServerSettingToBeEnabled() {
    IlluminationConfig enabled = new IlluminationConfig(true, 4, 4);
    IlluminationConfig disabled = new IlluminationConfig(false, 4, 4);

    assertTrue(IlluminationTriggerPolicy.isEnabled(true, enabled));
    assertFalse(IlluminationTriggerPolicy.isEnabled(false, enabled));
    assertFalse(IlluminationTriggerPolicy.isEnabled(true, disabled));
    assertFalse(IlluminationTriggerPolicy.isEnabled(true, null));
  }
}
