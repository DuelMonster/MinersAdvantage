package uk.co.duelmonster.minersadvantage.common.shape.builtin.shaft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import uk.co.duelmonster.minersadvantage.common.shape.api.MAShapeContext;
import uk.co.duelmonster.minersadvantage.common.shape.api.MAShapeProcessor;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Classic straight shaft processor: dig forward, then fill each cross-section by height and width.
 */
public final class ShaftShapeProcessor implements MAShapeProcessor {
  /**
   * Compute a horizontal shaft volume centered on the originating block.
   */
  @Override
  /**
   * c om pu te exists so this path stays predictable and easier to debug when things get weird.
   */
  public Set<BlockPos> compute(MAShapeContext context) {
    // Vertical face hits don't define a meaningful horizontal shaft direction, so we decline politely.
    if (context.hitFace().getAxis().isVertical()) {
      return Set.of();
    }

    return computeAtOrigin(
        context.hitFace(),
        context.width(),
        context.height(),
        context.depth());
  }

  /**
   * Compute shaft geometry relative to origin so it can be precomputed and reused.
   */
  public static Set<BlockPos> computeAtOrigin(
      Direction hitFace,
      int width,
      int height,
      int depth) {
    if (hitFace.getAxis().isVertical()) {
      return Set.of();
    }

    LinkedHashSet<BlockPos> out = new LinkedHashSet<>();
    Direction forward = hitFace.getOpposite();
    List<ShaftGeometry.Offset> offsets = ShaftGeometry.offsets(
        forward.getStepX(),
        forward.getStepZ(),
        width,
        height,
        depth);

    // Depth-first traversal gives predictable forward growth for both visuals and behavior parity.
    for (ShaftGeometry.Offset offset : offsets) {
      out.add(new BlockPos(offset.x(), offset.y(), offset.z()));
    }
    return out;
  }
}
