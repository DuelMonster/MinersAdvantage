package uk.co.duelmonster.minersadvantage.common.services.input;

import uk.co.duelmonster.minersadvantage.common.feature.FeatureId;

/**
 * Resolves the shared shaft/vent action using the face being mined.
 */
public final class ShaftVentRouting {
  private ShaftVentRouting() {
  }

  public static FeatureId featureForHitFace(boolean verticalFace) {
    return verticalFace ? FeatureId.VENTILATION : FeatureId.SHAFTANATION;
  }

  public static boolean isEnabledForHitFace(
      boolean verticalFace,
      boolean shaftanationEnabled,
      boolean ventilationEnabled) {
    return switch (featureForHitFace(verticalFace)) {
      case SHAFTANATION -> shaftanationEnabled;
      case VENTILATION -> ventilationEnabled;
      default -> false;
    };
  }

  public static boolean isAnyFeatureEnabled(boolean shaftanationEnabled, boolean ventilationEnabled) {
    return shaftanationEnabled || ventilationEnabled;
  }
}
