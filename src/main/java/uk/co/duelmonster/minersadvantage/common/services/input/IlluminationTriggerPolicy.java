package uk.co.duelmonster.minersadvantage.common.services.input;

import uk.co.duelmonster.minersadvantage.common.config.IlluminationConfig;

/**
 * Keeps manual and worker-created lighting on the same feature-enable leash.
 */
public final class IlluminationTriggerPolicy {
  private IlluminationTriggerPolicy() {
  }

  /**
   * Report whether both the player's effective feature state and server setting permit lighting work.
   */
  public static boolean isEnabled(boolean featureEnabled, IlluminationConfig config) {
    return featureEnabled && config != null && config.enabled();
  }
}
