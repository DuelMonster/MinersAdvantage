package uk.co.duelmonster.minersadvantage.common.shape.builtin.shaft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ShaftGeometryTest {
  private record Offset(int x, int y, int z) {
  }

  @Test
  void centersOddWidthAndHeightOnOriginForEveryTravelDirection() {
    int[][] directions = {
        {0, -1, 1, 0},
        {1, 0, 0, 1},
        {0, 1, -1, 0},
        {-1, 0, 0, -1}
    };

    for (int[] direction : directions) {
      Set<Offset> expected = new HashSet<>();
      for (int depth = 0; depth < 2; depth++) {
        for (int height = -1; height <= 1; height++) {
          for (int width = -1; width <= 1; width++) {
            expected.add(new Offset(
                direction[0] * depth + direction[2] * width,
                height,
                direction[1] * depth + direction[3] * width));
          }
        }
      }

      var actual = ShaftGeometry.offsets(direction[0], direction[1], 3, 3, 2);

      assertEquals(expected, asOffsets(actual));
      assertEquals(18, actual.size());
      assertTrue(actual.stream().anyMatch(offset -> offset.x() == 0 && offset.y() == 0 && offset.z() == 0));
      assertTrue(actual.stream().anyMatch(offset -> offset.x() == 0 && offset.y() == -1 && offset.z() == 0));
      assertTrue(actual.stream().anyMatch(offset -> offset.x() == 0 && offset.y() == 1 && offset.z() == 0));
    }
  }

  @Test
  void evenDimensionsKeepConfiguredCountsAndBiasExtraColumnsRightAndUp() {
    int[][] directions = {
        {0, -1, 1, 0},
        {1, 0, 0, 1},
        {0, 1, -1, 0},
        {-1, 0, 0, -1}
    };

    for (int[] direction : directions) {
      Set<Offset> expected = new HashSet<>();
      for (int depth = 0; depth < 2; depth++) {
        for (int height = 0; height <= 1; height++) {
          expected.add(new Offset(direction[0] * depth, height, direction[1] * depth));
          expected.add(new Offset(
              direction[0] * depth + direction[2],
              height,
              direction[1] * depth + direction[3]));
        }
      }

      var actual = ShaftGeometry.offsets(direction[0], direction[1], 2, 2, 2);

      assertEquals(expected, asOffsets(actual));
      assertEquals(8, actual.size());
      assertTrue(actual.stream().anyMatch(offset -> offset.x() == 0 && offset.y() == 0 && offset.z() == 0));
      assertTrue(actual.stream().anyMatch(offset -> offset.x() == 0 && offset.y() == 1 && offset.z() == 0));
    }
  }

  @Test
  void allowsTheAlreadyMinedOriginLayerToBeEmptyButStopsAtLaterEmptyLayers() {
    assertFalse(ShaftGeometry.shouldStopAfterEmptyLayer(0, false));
    assertTrue(ShaftGeometry.shouldStopAfterEmptyLayer(1, false));
    assertFalse(ShaftGeometry.shouldStopAfterEmptyLayer(1, true));
  }

  private static Set<Offset> asOffsets(java.util.List<ShaftGeometry.Offset> offsets) {
    Set<Offset> result = new HashSet<>();
    for (ShaftGeometry.Offset offset : offsets) {
      result.add(new Offset(offset.x(), offset.y(), offset.z()));
    }
    return result;
  }
}
