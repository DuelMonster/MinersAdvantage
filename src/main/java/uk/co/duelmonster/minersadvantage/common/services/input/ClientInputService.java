package uk.co.duelmonster.minersadvantage.common.services.input;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import uk.co.duelmonster.minersadvantage.client.KeyBindings.ClientAction;
import uk.co.duelmonster.minersadvantage.common.config.MAServerRootConfig;
import uk.co.duelmonster.minersadvantage.common.feature.FeatureId;
import uk.co.duelmonster.minersadvantage.common.network.ComponentTogglePacket;
import uk.co.duelmonster.minersadvantage.common.shape.api.MAShapeRegistry;

/**
 * ClientInputService keeps this part of MinersAdvantage running without turning server ticks into confetti.
 * It's here to make the behavior obvious, reliable, and slightly less mysterious at 2 AM.
 */
public final class ClientInputService {
  /**
   * ClientInputState keeps this part of MinersAdvantage running without turning server ticks into confetti.
   * It's here to make the behavior obvious, reliable, and slightly less mysterious at 2 AM.
   */
  public record ClientInputState(
      Map<FeatureId, Boolean> featureEnabled,
      boolean excavationToggled,
      boolean shaftVentToggled,
      int selectedExcavationShapeIndex,
      int selectedShaftanationShapeIndex) {
    public ClientInputState {
      featureEnabled = Map.copyOf(featureEnabled);
      selectedExcavationShapeIndex = Math.max(0, selectedExcavationShapeIndex);
      selectedShaftanationShapeIndex = Math.max(0, selectedShaftanationShapeIndex);
    }

    /**
     * c li en ti np ut st at e exists so this path stays predictable and easier to debug when things get weird.
     */
    public ClientInputState(Map<FeatureId, Boolean> featureEnabled, boolean excavationToggled,
        boolean shaftVentToggled) {
      this(featureEnabled, excavationToggled, shaftVentToggled, 0, 0);
    }

    /**
     * defaults exists so this code path does one job clearly instead of spreading chaos across callers.
     * Think of it as a guardrail for correctness, minus the dramatic cliff scene.
     */
    public static ClientInputState defaults() {
      EnumMap<FeatureId, Boolean> features = new EnumMap<>(FeatureId.class);
      for (FeatureId feature : FeatureId.values()) {
        features.put(feature, true);
      }
      return new ClientInputState(features, false, false, 0, 0);
    }
  }

  /**
   * ClientInputResult keeps this part of MinersAdvantage running without turning server ticks into confetti.
   * It's here to make the behavior obvious, reliable, and slightly less mysterious at 2 AM.
   */
  public record ClientInputResult(
      ClientInputState state,
      List<ComponentTogglePacket> togglePackets,
      boolean illuminatePlace,
      boolean illuminateArea,
      boolean abortRequested,
      boolean shouldSyncVariables,
      boolean shouldSyncConfig) {
  }

  /**
   * Result of aligning changed config-level feature flags with the current player's input state.
   */
  public record FeatureConfigResult(ClientInputState state, List<ComponentTogglePacket> togglePackets) {
  }

  /**
   * Apply only feature enablement changes made in the local gameplay config, preserving other player preferences.
   */
  public FeatureConfigResult synchronizeFeatureSettings(
      ClientInputState state,
      MAServerRootConfig previousConfig,
      MAServerRootConfig updatedConfig) {
    if (state == null || previousConfig == null || updatedConfig == null) {
      throw new IllegalArgumentException("Input state and both server configs are required");
    }

    EnumMap<FeatureId, Boolean> features = new EnumMap<>(state.featureEnabled());
    List<ComponentTogglePacket> packets = new ArrayList<>();
    boolean excavationToggled = state.excavationToggled();
    boolean shaftVentToggled = state.shaftVentToggled();

    for (FeatureId feature : FeatureId.values()) {
      boolean previousEnabled = previousConfig.isFeatureEnabled(feature);
      boolean updatedEnabled = updatedConfig.isFeatureEnabled(feature);
      if (previousEnabled == updatedEnabled) {
        continue;
      }

      boolean currentEnabled = features.getOrDefault(feature, previousEnabled);
      features.put(feature, updatedEnabled);
      if (currentEnabled != updatedEnabled) {
        packets.add(new ComponentTogglePacket(feature, updatedEnabled));
      }

      if (!updatedEnabled && feature == FeatureId.EXCAVATION) {
        excavationToggled = false;
      }
    }
    if (!ShaftVentRouting.isAnyFeatureEnabled(
        features.getOrDefault(FeatureId.SHAFTANATION, false),
        features.getOrDefault(FeatureId.VENTILATION, false))) {
      shaftVentToggled = false;
    }

    ClientInputState updatedState = new ClientInputState(
        features,
        excavationToggled,
        shaftVentToggled,
        state.selectedExcavationShapeIndex(),
        state.selectedShaftanationShapeIndex());
    return new FeatureConfigResult(updatedState, List.copyOf(packets));
  }

  public ClientInputResult process(
      ClientInputState state,
      Set<ClientAction> pressedActions,
      boolean excavationToggleMode) {
    EnumMap<FeatureId, Boolean> features = new EnumMap<>(state.featureEnabled());
    List<ComponentTogglePacket> packets = new ArrayList<>();

    toggleFeature(features, packets, FeatureId.CAPTIVATION, ClientAction.CAPTIVATION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.CROPINATION, ClientAction.CROPINATION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.CULTIVATION, ClientAction.CULTIVATION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.EXCAVATION, ClientAction.EXCAVATION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.PATHANATION, ClientAction.PATHANATION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.ILLUMINATION, ClientAction.ILLUMINATION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.LUMBINATION, ClientAction.LUMBINATION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.SHAFTANATION, ClientAction.SHAFTANATION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.SUBSTITUTION, ClientAction.SUBSTITUTION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.VEINATION, ClientAction.VEINATION_TOGGLE, pressedActions);
    toggleFeature(features, packets, FeatureId.VENTILATION, ClientAction.VENTILATION_TOGGLE, pressedActions);

    boolean excavationEnabled = features.getOrDefault(FeatureId.EXCAVATION, false);
    boolean excavationToggled = state.excavationToggled();
    if (excavationEnabled) {
      if (!excavationToggleMode) {
        excavationToggled = pressedActions.contains(ClientAction.EXCAVATION_MODE_TOGGLE);
      } else if (pressedActions.contains(ClientAction.EXCAVATION_MODE_TOGGLE)) {
        excavationToggled = !excavationToggled;
      }
    } else {
      excavationToggled = false;
    }

    boolean shaftEnabled = features.getOrDefault(FeatureId.SHAFTANATION, false);
    boolean ventilationEnabled = features.getOrDefault(FeatureId.VENTILATION, false);
    boolean shaftVentToggled = ShaftVentRouting.isAnyFeatureEnabled(shaftEnabled, ventilationEnabled)
        && pressedActions.contains(ClientAction.SHAFT_VENT_TOGGLE);
    boolean illuminationEnabled = features.getOrDefault(FeatureId.ILLUMINATION, false);

    int selectedExcavationShapeIndex = state.selectedExcavationShapeIndex();
    if (excavationEnabled) {
      selectedExcavationShapeIndex = cycleIndex(
          selectedExcavationShapeIndex,
          MAShapeRegistry.forFeature(FeatureId.EXCAVATION).size(),
          pressedActions.contains(ClientAction.EXCAVATION_SHAPE_NEXT),
          pressedActions.contains(ClientAction.EXCAVATION_SHAPE_PREV));
    }

    int selectedShaftanationShapeIndex = state.selectedShaftanationShapeIndex();
    if (shaftEnabled) {
      selectedShaftanationShapeIndex = cycleIndex(
          selectedShaftanationShapeIndex,
          MAShapeRegistry.forFeature(FeatureId.SHAFTANATION).size(),
          pressedActions.contains(ClientAction.SHAFTANATION_SHAPE_NEXT),
          pressedActions.contains(ClientAction.SHAFTANATION_SHAPE_PREV));
    }

    ClientInputState nextState = new ClientInputState(
        features,
        excavationToggled,
        shaftVentToggled,
        selectedExcavationShapeIndex,
        selectedShaftanationShapeIndex);
    return new ClientInputResult(
        nextState,
        List.copyOf(packets),
        illuminationEnabled && pressedActions.contains(ClientAction.ILLUMINATION_PLACE),
        illuminationEnabled && pressedActions.contains(ClientAction.ILLUMINATION_AREA),
        pressedActions.contains(ClientAction.ABORT_WORKERS),
        true,
        true);
  }

  private void toggleFeature(
      EnumMap<FeatureId, Boolean> features,
      List<ComponentTogglePacket> packets,
      FeatureId feature,
      ClientAction action,
      Set<ClientAction> pressedActions) {
    if (!pressedActions.contains(action)) {
      return;
    }
    boolean next = !features.getOrDefault(feature, false);
    features.put(feature, next);
    packets.add(new ComponentTogglePacket(feature, next));
  }

  /**
   * c yc le in de x exists so this path stays predictable and easier to debug when things get weird.
   */
  private int cycleIndex(int currentIndex, int size, boolean nextPressed, boolean prevPressed) {
    if (size <= 0) {
      return 0;
    }
    int result = currentIndex;
    if (nextPressed) {
      result = Math.floorMod(result + 1, size);
    }
    if (prevPressed) {
      result = Math.floorMod(result - 1, size);
    }
    return result;
  }
}
