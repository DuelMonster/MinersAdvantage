package uk.co.duelmonster.minersadvantage.common.feature.mining;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the deterministic block volume used by ventilation carving and its preview.
 */
public final class VentilationGeometry {
  public record Target(int xOffset, int yOffset, int zOffset, int layer, boolean centerColumn) {
  }

  private VentilationGeometry() {
  }

  public static List<Target> targets(
      boolean upward,
      int width,
      int height,
      int depth) {
    int normalizedWidth = Math.max(1, width);
    int normalizedHeight = Math.max(1, height);
    int normalizedDepth = Math.max(1, depth);
    int minX = minRightBiasedCenteredOffset(normalizedWidth);
    int maxX = minX + normalizedWidth - 1;
    int minZ = minRightBiasedCenteredOffset(normalizedDepth);
    int maxZ = minZ + normalizedDepth - 1;
    int verticalStep = upward ? 1 : -1;

    List<Target> targets = new ArrayList<>(normalizedWidth * normalizedHeight * normalizedDepth);
    for (int layer = 0; layer < normalizedHeight; layer++) {
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          targets.add(new Target(x, verticalStep * layer, z, layer, x == 0 && z == 0));
        }
      }
    }
    return List.copyOf(targets);
  }

  private static int minRightBiasedCenteredOffset(int size) {
    return -Math.floorDiv(size, 2) + ((size & 1) == 0 ? 1 : 0);
  }
}
