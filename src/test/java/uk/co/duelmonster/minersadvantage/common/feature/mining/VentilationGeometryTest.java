package uk.co.duelmonster.minersadvantage.common.feature.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class VentilationGeometryTest {
  private record Offset(int x, int y, int z) {
  }

  @Test
  void buildsCenteredWidthByDepthCrossSectionStartingAtOriginLevel() {
    List<VentilationGeometry.Target> targets = VentilationGeometry.targets(false, 3, 2, 2);
    Set<Offset> expected = Set.of(
        new Offset(-1, 0, 0), new Offset(-1, 0, 1),
        new Offset(0, 0, 0), new Offset(0, 0, 1),
        new Offset(1, 0, 0), new Offset(1, 0, 1),
        new Offset(-1, -1, 0), new Offset(-1, -1, 1),
        new Offset(0, -1, 0), new Offset(0, -1, 1),
        new Offset(1, -1, 0), new Offset(1, -1, 1));

    assertEquals(12, targets.size());
    assertEquals(
        expected,
        targets.stream()
            .map(target -> new Offset(target.xOffset(), target.yOffset(), target.zOffset()))
            .collect(java.util.stream.Collectors.toSet()));
    assertEquals(2, targets.stream().filter(VentilationGeometry.Target::centerColumn).count());
    assertTrue(targets.stream().allMatch(target -> target.layer() == 0 || target.layer() == 1));
  }

  @Test
  void buildsUpwardSingleBlockColumnStartingAtOriginLevel() {
    List<VentilationGeometry.Target> targets = VentilationGeometry.targets(true, 1, 3, 1);

    assertEquals(
        List.of(0, 1, 2),
        targets.stream().map(VentilationGeometry.Target::yOffset).toList());
    assertTrue(targets.stream().allMatch(VentilationGeometry.Target::centerColumn));
  }
}
