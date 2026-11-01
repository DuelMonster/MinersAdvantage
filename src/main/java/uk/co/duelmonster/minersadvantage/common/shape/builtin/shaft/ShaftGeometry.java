package uk.co.duelmonster.minersadvantage.common.shape.builtin.shaft;

import java.util.ArrayList;
import java.util.List;

/**
 * Produces origin-relative offsets for a straight shaft with a centered width-and-height cross-section.
 */
public final class ShaftGeometry {
  public record Offset(int x, int y, int z) {
  }

  private ShaftGeometry() {
  }

  public static boolean shouldStopAfterEmptyLayer(int depth, boolean layerHasBlocks) {
    return depth > 0 && !layerHasBlocks;
  }

  public static List<Offset> offsets(
      int forwardStepX,
      int forwardStepZ,
      int width,
      int height,
      int depth) {
    int normalizedWidth = Math.max(1, width);
    int normalizedHeight = Math.max(1, height);
    int normalizedDepth = Math.max(1, depth);
    int minWidthOffset = -Math.floorDiv(normalizedWidth, 2) + ((normalizedWidth & 1) == 0 ? 1 : 0);
    int maxWidthOffset = minWidthOffset + normalizedWidth - 1;
    int minHeightOffset = -Math.floorDiv(normalizedHeight, 2) + ((normalizedHeight & 1) == 0 ? 1 : 0);
    int rightStepX = -forwardStepZ;
    int rightStepZ = forwardStepX;

    List<Offset> offsets = new ArrayList<>();
    for (int depthOffset = 0; depthOffset < normalizedDepth; depthOffset++) {
      for (int heightOffset = 0; heightOffset < normalizedHeight; heightOffset++) {
        for (int widthOffset = minWidthOffset; widthOffset <= maxWidthOffset; widthOffset++) {
          offsets.add(new Offset(
              forwardStepX * depthOffset + rightStepX * widthOffset,
              minHeightOffset + heightOffset,
              forwardStepZ * depthOffset + rightStepZ * widthOffset));
        }
      }
    }
    return List.copyOf(offsets);
  }
}
