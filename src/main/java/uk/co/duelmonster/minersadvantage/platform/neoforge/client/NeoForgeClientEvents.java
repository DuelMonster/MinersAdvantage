//? if neoforge {
package uk.co.duelmonster.minersadvantage.platform.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import uk.co.duelmonster.minersadvantage.client.ClientActionInputSupport;
import uk.co.duelmonster.minersadvantage.client.ClientRuntimeCompat;
import uk.co.duelmonster.minersadvantage.client.KeyBindings;
import uk.co.duelmonster.minersadvantage.client.ShapePreviewRenderer;
import uk.co.duelmonster.minersadvantage.common.config.MAServerRootConfig;
import uk.co.duelmonster.minersadvantage.common.feature.FeatureId;
import uk.co.duelmonster.minersadvantage.common.network.AbortWorkersPacket;
import uk.co.duelmonster.minersadvantage.common.network.ComponentTogglePacket;
import uk.co.duelmonster.minersadvantage.common.network.IlluminationActionPacket;
import uk.co.duelmonster.minersadvantage.common.network.SupremeVantagePacket;
import uk.co.duelmonster.minersadvantage.common.shape.api.MAShapeBootstrap;
import uk.co.duelmonster.minersadvantage.common.shape.api.MAShapeRegistry;
import uk.co.duelmonster.minersadvantage.common.services.input.ClientInputService;
import uk.co.duelmonster.minersadvantage.common.services.utility.SupremeVantageService;

@EventBusSubscriber(modid = "minersadvantage", value = Dist.CLIENT)
public class NeoForgeClientEvents {
  private static final Map<KeyBindings.ClientAction, KeyMapping> KEY_MAPPINGS = new EnumMap<>(
      KeyBindings.ClientAction.class);
  private static final ClientInputService INPUT_SERVICE = new ClientInputService();
  private static final KeyMapping.Category KEY_CATEGORY = ClientActionInputSupport.createKeyCategory();
  private static ClientInputService.ClientInputState inputState = ClientInputService.ClientInputState.defaults();
  private static ClientInputService.ClientInputState lastSyncedState = ClientInputService.ClientInputState.defaults();
  private static java.util.UUID activePlayerId;
  private static final SupremeVantageService supremeVantageService = new SupremeVantageService();
  private static SupremeVantageService.ClientState supremeVantageState = SupremeVantageService.ClientState.defaults();

  public NeoForgeClientEvents() {
  }

  public static void applyFeatureConfigChanges(
      MAServerRootConfig previousConfig,
      MAServerRootConfig updatedConfig) {
    Minecraft client = Minecraft.getInstance();
    if (client.player == null || !client.hasSingleplayerServer()) {
      return;
    }

    ClientInputService.FeatureConfigResult result = INPUT_SERVICE.synchronizeFeatureSettings(
        inputState,
        previousConfig,
        updatedConfig);
    inputState = result.state();
    for (ComponentTogglePacket packet : result.togglePackets()) {
      ClientPacketDistributor.sendToServer(packet);
    }
  }

  @SubscribeEvent
  public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
    for (KeyBindings.KeyBindingSpec spec : KeyBindings.all()) {
      String translationKey = ClientActionInputSupport.keyMappingTranslationKey(spec.action());
      InputConstants.Key key = ClientActionInputSupport.resolveDefaultKey(spec.defaultKey());
      KeyMapping keyMapping = ClientActionInputSupport.createKeyMapping(translationKey, key, KEY_CATEGORY);
      event.register(keyMapping);
      KEY_MAPPINGS.put(spec.action(), keyMapping);
    }
  }

  @SubscribeEvent
  public static void onClientTick(ClientTickEvent.Post event) {
    Minecraft client = Minecraft.getInstance();
    if (client.player == null || client.level == null) {
      activePlayerId = null;
      return;
    }

    java.util.UUID currentPlayerId = client.player.getUUID();
    if (!currentPlayerId.equals(activePlayerId)) {
      inputState = ClientActionInputSupport.initialInputState(client.hasSingleplayerServer());
      lastSyncedState = inputState;
      activePlayerId = currentPlayerId;
    }

    Set<KeyBindings.ClientAction> pressedSet = ClientActionInputSupport.collectPressedActions(KEY_MAPPINGS);
    ClientInputService.ClientInputState previousState = inputState;

    ClientInputService.ClientInputResult result = INPUT_SERVICE.process(
        inputState,
        pressedSet,
        false);
    inputState = result.state();
    showShapeHudIfChangedOrActivated(previousState, inputState);

    SupremeVantageService.ClientUpdate supremeUpdate = supremeVantageService.processClientTick(
        supremeVantageState,
        ClientActionInputSupport.collectPressedSupremeDigits(),
        inputState.excavationToggled(),
        areAllFeaturesEnabled(inputState));
    supremeVantageState = supremeUpdate.state();

    if (supremeUpdate.notifyWorthy()) {
      ClientRuntimeCompat.showOverlayMessage(client,
          Component.literal("SupremeVantage code accepted"));
    }

    if (supremeUpdate.shouldSendRewardPacket() && !supremeUpdate.packetCode().isEmpty()) {
      long playerId = ClientActionInputSupport.resolveLocalPlayerId();
      if (playerId != 0L) {
        ClientPacketDistributor.sendToServer(new SupremeVantagePacket(playerId, supremeUpdate.packetCode()));
      }
    }

    for (ComponentTogglePacket packet : result.togglePackets()) {
      ClientPacketDistributor.sendToServer(packet);
    }
    ClientActionInputSupport.applyFeatureToggles(result.togglePackets());

    if (result.illuminatePlace()) {
      sendIlluminationAction(false);
    }
    if (result.illuminateArea()) {
      sendIlluminationAction(true);
    }

    if (result.abortRequested()) {
      long playerId = ClientActionInputSupport.resolveLocalPlayerId();
      ClientPacketDistributor.sendToServer(new AbortWorkersPacket(playerId, "client:keybind"));
    }

    boolean activationStateChanged = ClientActionInputSupport.hasActivationStateChanged(lastSyncedState,
        result.state());

    if (activationStateChanged && (result.shouldSyncConfig() || result.shouldSyncVariables())) {
      syncStateToServer(result.state());
    }
  }

  @SubscribeEvent
  public static void onExtractBlockOutlineRenderState(ExtractBlockOutlineRenderStateEvent event) {
    Minecraft client = Minecraft.getInstance();
    if (client.level == null || client.player == null || ClientRuntimeCompat.getCurrentScreen(client) != null) {
      return;
    }

    double[] cameraPosition = extractCameraCoordinates(event.getCamera());
    // 26.2 replaced the buffer source and translucent-pass flag with a submit node collector.
    //? if >=26.2 {
    event.addCustomRenderer((blockOutlineRenderState, submitNodeCollector, poseStack, levelRenderState) -> {
      ShapePreviewRenderer.renderHeldPreview(
          inputState,
          submitNodeCollector,
          ensurePoseStack(poseStack),
          cameraPosition[0],
          cameraPosition[1],
          cameraPosition[2]);
      return false;
    });
    //?} else {
    event.addCustomRenderer((blockOutlineRenderState, bufferSource, poseStack, translucentPass, levelRenderState) -> {
      ShapePreviewRenderer.renderHeldPreview(
          inputState,
          bufferSource,
          ensurePoseStack(poseStack),
          cameraPosition[0],
          cameraPosition[1],
          cameraPosition[2]);
      return false;
    });
    //?}
  }

  public static ClientInputService.ClientInputState getInputState() {
    return inputState;
  }

  public static boolean isActionKeyHeld(KeyBindings.ClientAction action) {
    if (action == null) {
      return false;
    }

    KeyMapping mapping = KEY_MAPPINGS.get(action);
    return mapping != null && mapping.isDown();
  }

  public static boolean onMouseScroll(double scrollY) {
    if (scrollY == 0.0d) {
      return false;
    }

    boolean excavationActive = isActionKeyHeld(KeyBindings.ClientAction.EXCAVATION_MODE_TOGGLE)
        && inputState.featureEnabled().getOrDefault(FeatureId.EXCAVATION, false);
    boolean shaftActive = isActionKeyHeld(KeyBindings.ClientAction.SHAFT_VENT_TOGGLE)
        && inputState.featureEnabled().getOrDefault(FeatureId.SHAFTANATION, false);

    if (!excavationActive && !shaftActive) {
      return false;
    }

    Set<KeyBindings.ClientAction> actions = new HashSet<>();
    if (excavationActive) {
      actions.add(scrollY > 0.0d ? KeyBindings.ClientAction.EXCAVATION_SHAPE_PREV
          : KeyBindings.ClientAction.EXCAVATION_SHAPE_NEXT);
    }
    if (shaftActive) {
      actions.add(scrollY > 0.0d ? KeyBindings.ClientAction.SHAFTANATION_SHAPE_PREV
          : KeyBindings.ClientAction.SHAFTANATION_SHAPE_NEXT);
    }

    if (actions.isEmpty()) {
      return false;
    }

    ClientInputService.ClientInputState previousState = inputState;

    int nextExcavationShapeIndex = previousState.selectedExcavationShapeIndex();
    int nextShaftanationShapeIndex = previousState.selectedShaftanationShapeIndex();

    if (actions.contains(KeyBindings.ClientAction.EXCAVATION_SHAPE_NEXT)
        || actions.contains(KeyBindings.ClientAction.EXCAVATION_SHAPE_PREV)) {
      int excavationShapeCount = MAShapeRegistry.forFeature(FeatureId.EXCAVATION).size();
      if (excavationShapeCount > 0) {
        if (actions.contains(KeyBindings.ClientAction.EXCAVATION_SHAPE_NEXT)) {
          nextExcavationShapeIndex = Math.floorMod(nextExcavationShapeIndex + 1, excavationShapeCount);
        }
        if (actions.contains(KeyBindings.ClientAction.EXCAVATION_SHAPE_PREV)) {
          nextExcavationShapeIndex = Math.floorMod(nextExcavationShapeIndex - 1, excavationShapeCount);
        }
      }
    }

    if (actions.contains(KeyBindings.ClientAction.SHAFTANATION_SHAPE_NEXT)
        || actions.contains(KeyBindings.ClientAction.SHAFTANATION_SHAPE_PREV)) {
      int shaftShapeCount = MAShapeRegistry.forFeature(FeatureId.SHAFTANATION).size();
      if (shaftShapeCount > 0) {
        if (actions.contains(KeyBindings.ClientAction.SHAFTANATION_SHAPE_NEXT)) {
          nextShaftanationShapeIndex = Math.floorMod(nextShaftanationShapeIndex + 1, shaftShapeCount);
        }
        if (actions.contains(KeyBindings.ClientAction.SHAFTANATION_SHAPE_PREV)) {
          nextShaftanationShapeIndex = Math.floorMod(nextShaftanationShapeIndex - 1, shaftShapeCount);
        }
      }
    }

    inputState = new ClientInputService.ClientInputState(
        previousState.featureEnabled(),
        previousState.excavationToggled(),
        previousState.shaftVentToggled(),
        nextExcavationShapeIndex,
        nextShaftanationShapeIndex);

    if (previousState.selectedExcavationShapeIndex() == inputState.selectedExcavationShapeIndex()
        && previousState.selectedShaftanationShapeIndex() == inputState.selectedShaftanationShapeIndex()) {
      return false;
    }

    showShapeHudIfChangedOrActivated(previousState, inputState);
    syncStateToServer(inputState);
    return true;
  }

  private static void showShapeHudIfChangedOrActivated(ClientInputService.ClientInputState previous,
      ClientInputService.ClientInputState current) {
    boolean excavationChanged = previous.selectedExcavationShapeIndex() != current.selectedExcavationShapeIndex();
    boolean shaftChanged = previous.selectedShaftanationShapeIndex() != current.selectedShaftanationShapeIndex();
    boolean excavationActivated = !previous.excavationToggled() && current.excavationToggled();
    boolean shaftActivated = !previous.shaftVentToggled() && current.shaftVentToggled();
    if (!excavationChanged && !shaftChanged && !excavationActivated && !shaftActivated) {
      return;
    }

    MAShapeBootstrap.ensureInitialized();
    StringBuilder message = new StringBuilder();
    if (excavationChanged || excavationActivated) {
      String excavationName = MAShapeRegistry.byIndex(FeatureId.EXCAVATION, current.selectedExcavationShapeIndex())
          .map(shape -> shape.displayName())
          .orElse("#" + current.selectedExcavationShapeIndex());
      message.append("Excavation Shape: ").append(excavationName);
    }
    if (shaftChanged || shaftActivated) {
      if (!message.isEmpty()) {
        message.append(" | ");
      }
      if (shaftChanged) {
        String shaftName = MAShapeRegistry.byIndex(FeatureId.SHAFTANATION, current.selectedShaftanationShapeIndex())
            .map(shape -> shape.displayName())
            .orElse("#" + current.selectedShaftanationShapeIndex());
        message.append("Shaft Shape: ").append(shaftName);
      } else {
        message.append("Shaftanation/Ventilation Active");
      }
    }

    Minecraft minecraft = Minecraft.getInstance();
    ClientRuntimeCompat.showOverlayMessage(minecraft, Component.literal(message.toString()));
  }

  private static void syncStateToServer(ClientInputService.ClientInputState state) {
    ClientPacketDistributor.sendToServer(ClientActionInputSupport.createPlayerStateSyncPacket(state));
    lastSyncedState = state;
  }

  private static boolean areAllFeaturesEnabled(ClientInputService.ClientInputState state) {
    for (FeatureId feature : FeatureId.values()) {
      if (!state.featureEnabled().getOrDefault(feature, false)) {
        return false;
      }
    }
    return true;
  }

  private static void sendIlluminationAction(boolean area) {
    Minecraft client = Minecraft.getInstance();
    if (!(client.hitResult instanceof BlockHitResult blockHit)) {
      return;
    }

    var hitFace = blockHit.getDirection();
    var pos = area ? blockHit.getBlockPos() : blockHit.getBlockPos().relative(hitFace);
    ClientPacketDistributor
        .sendToServer(new IlluminationActionPacket(pos.getX(), pos.getY(), pos.getZ(), area, hitFace));
  }

  private static PoseStack ensurePoseStack(PoseStack poseStack) {
    return poseStack == null ? new PoseStack() : poseStack;
  }

  private static double[] extractCameraCoordinates(Object camera) {
    if (camera == null) {
      return new double[] { 0.0d, 0.0d, 0.0d };
    }

    try {
      Method getX = camera.getClass().getMethod("getX");
      Method getY = camera.getClass().getMethod("getY");
      Method getZ = camera.getClass().getMethod("getZ");
      return new double[] {
          ((Number) getX.invoke(camera)).doubleValue(),
          ((Number) getY.invoke(camera)).doubleValue(),
          ((Number) getZ.invoke(camera)).doubleValue()
      };
    } catch (ReflectiveOperationException ignored) {
    }

    try {
      for (String positionMethodName : new String[] { "getPosition", "getPos", "position" }) {
        try {
          Method positionMethod = camera.getClass().getMethod(positionMethodName);
          Object position = positionMethod.invoke(camera);
          if (position != null) {
            return extractVectorCoordinates(position);
          }
        } catch (NoSuchMethodException ignored) {
        }
      }
    } catch (ReflectiveOperationException ignored) {
    }

    return new double[] { 0.0d, 0.0d, 0.0d };
  }

  private static double[] extractVectorCoordinates(Object vector) {
    try {
      Method xMethod = vector.getClass().getMethod("x");
      Method yMethod = vector.getClass().getMethod("y");
      Method zMethod = vector.getClass().getMethod("z");
      return new double[] {
          ((Number) xMethod.invoke(vector)).doubleValue(),
          ((Number) yMethod.invoke(vector)).doubleValue(),
          ((Number) zMethod.invoke(vector)).doubleValue()
      };
    } catch (ReflectiveOperationException ignored) {
    }

    try {
      return new double[] {
          ((Number) vector.getClass().getField("x").get(vector)).doubleValue(),
          ((Number) vector.getClass().getField("y").get(vector)).doubleValue(),
          ((Number) vector.getClass().getField("z").get(vector)).doubleValue()
      };
    } catch (ReflectiveOperationException ignored) {
      return new double[] { 0.0d, 0.0d, 0.0d };
    }
  }
}
//?} else {
/*
// This class is NeoForge-only (client-side event registration).
*/ //?}
