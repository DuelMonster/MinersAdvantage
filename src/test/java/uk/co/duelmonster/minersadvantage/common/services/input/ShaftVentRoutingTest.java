package uk.co.duelmonster.minersadvantage.common.services.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import uk.co.duelmonster.minersadvantage.common.feature.FeatureId;

class ShaftVentRoutingTest {
  @Test
  void routesVerticalFacesToVentilationAndHorizontalFacesToShaftanation() {
    assertEquals(FeatureId.VENTILATION, ShaftVentRouting.featureForHitFace(true));
    assertEquals(FeatureId.SHAFTANATION, ShaftVentRouting.featureForHitFace(false));
  }

  @Test
  void gatesEachHitFaceByItsOwnFeatureFlag() {
    assertTrue(ShaftVentRouting.isEnabledForHitFace(true, false, true));
    assertFalse(ShaftVentRouting.isEnabledForHitFace(true, true, false));
    assertTrue(ShaftVentRouting.isEnabledForHitFace(false, true, false));
    assertFalse(ShaftVentRouting.isEnabledForHitFace(false, false, true));
    assertFalse(ShaftVentRouting.isAnyFeatureEnabled(false, false));
  }
}
