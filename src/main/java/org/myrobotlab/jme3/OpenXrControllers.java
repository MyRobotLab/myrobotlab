package org.myrobotlab.jme3;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

import org.myrobotlab.logging.LoggerFactory;
import org.myrobotlab.service.JMonkeyEngine;
import org.myrobotlab.service.config.JMonkeyEngineConfig;
import org.slf4j.Logger;

import com.jme3.app.Application;
import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Line;
import com.onemillionworlds.tamarin.actions.ActionType;
import com.onemillionworlds.tamarin.actions.HandSide;
import com.onemillionworlds.tamarin.actions.XrActionAppState;
import com.onemillionworlds.tamarin.actions.actionprofile.Action;
import com.onemillionworlds.tamarin.actions.actionprofile.ActionHandle;
import com.onemillionworlds.tamarin.actions.actionprofile.ActionManifest;
import com.onemillionworlds.tamarin.actions.actionprofile.ActionSet;
import com.onemillionworlds.tamarin.actions.controllerprofile.OculusTouchController;
import com.onemillionworlds.tamarin.actions.state.BooleanActionState;
import com.onemillionworlds.tamarin.actions.state.FloatActionState;
import com.onemillionworlds.tamarin.actions.state.PoseActionState;
import com.onemillionworlds.tamarin.actions.state.Vector2fActionState;
import com.onemillionworlds.tamarin.openxr.XrAppState;

/**
 * Oculus Touch (and any other OpenXR controller the runtime can map) for the
 * headset view. Draws a tracked marker and aim ray for each hand and moves the
 * observer with the thumbsticks:
 *
 * <ul>
 * <li>left stick: walk forward/back and strafe, relative to where the headset
 * looks</li>
 * <li>right stick left/right: smooth turn ({@code openXrSmoothTurnDegPerSec});
 * set {@code openXrSnapTurnDeg} above 0 for snap turning instead</li>
 * <li>right stick up/down: rise / descend</li>
 * <li>trigger: ray-pick the scene from the aim pose, like a mouse click (a hit
 * on the OAK-D cloud publishes {@code publishClickPoint})</li>
 * <li>Y / B: put the headset back where the desktop camera is</li>
 * <li>X / A: hide or show the aim rays</li>
 * </ul>
 *
 * Attached after {@link OpenXrView.Session}; if that session failed this state
 * stays idle so the desktop window keeps running.
 */
public final class OpenXrControllers extends XrActionAppState {

  public final static Logger log = LoggerFactory.getLogger(OpenXrControllers.class);

  public static final String ACTION_SET = "mrl";

  public static final ActionHandle GRIP = new ActionHandle(ACTION_SET, "grip_pose");
  public static final ActionHandle AIM = new ActionHandle(ACTION_SET, "aim_pose");
  public static final ActionHandle MOVE = new ActionHandle(ACTION_SET, "move");
  public static final ActionHandle TURN = new ActionHandle(ACTION_SET, "turn");
  public static final ActionHandle TRIGGER = new ActionHandle(ACTION_SET, "trigger");
  public static final ActionHandle PRIMARY = new ActionHandle(ACTION_SET, "primary");
  public static final ActionHandle SECONDARY = new ActionHandle(ACTION_SET, "secondary");
  public static final ActionHandle HAPTIC = new ActionHandle(ACTION_SET, "haptic");

  /** Stick travel below this is ignored (Touch sticks rest a little off centre). */
  public static final float DEADZONE = 0.15f;

  /** Trigger value that counts as a press, and the release level that re-arms it. */
  public static final float TRIGGER_PRESS = 0.6f;
  public static final float TRIGGER_RELEASE = 0.4f;

  /** Length of the drawn aim ray in meters. */
  public static final float RAY_LENGTH = 3f;

  private final JMonkeyEngine jme;

  private boolean failed;

  private Node root;

  private final Map<HandSide, HandMarker> hands = new EnumMap<>(HandSide.class);

  private final SnapTurn snapTurn = new SnapTurn();

  private boolean raysVisible = true;

  private boolean announced;

  /** Frames in a row the runtime may error before the controllers give up. */
  public static final int MAX_CONSECUTIVE_FAILURES = 90;

  private int consecutiveFailures;

  public OpenXrControllers(JMonkeyEngine jme) {
    super(manifest(), ACTION_SET);
    this.jme = jme;
  }

  /** Actions this simulator understands, with Oculus Touch bindings. */
  public static ActionManifest manifest() {
    OculusTouchController.BindingPathBuilderLeftHand left = OculusTouchController.pathBuilder().leftHand();
    OculusTouchController.BindingPathBuilderRightHand right = OculusTouchController.pathBuilder().rightHand();
    String touch = OculusTouchController.PROFILE;
    return ActionManifest.builder()
        .withActionSet(ActionSet.builder().name(ACTION_SET).translatedName("MyRobotLab simulator")
            .withAction(Action.builder().actionHandle(GRIP).translatedName("Controller position").actionType(ActionType.POSE)
                .withSuggestAllKnownGripPoseBindings())
            .withAction(Action.builder().actionHandle(AIM).translatedName("Controller aim").actionType(ActionType.POSE)
                .withSuggestAllKnownAimPoseBindings())
            .withAction(Action.builder().actionHandle(MOVE).translatedName("Move").actionType(ActionType.VECTOR2F)
                .withSuggestedBinding(touch, left.thumbStick()))
            .withAction(Action.builder().actionHandle(TURN).translatedName("Turn and rise").actionType(ActionType.VECTOR2F)
                .withSuggestedBinding(touch, right.thumbStick()))
            .withAction(Action.builder().actionHandle(TRIGGER).translatedName("Pick").actionType(ActionType.FLOAT)
                .withSuggestedBinding(touch, left.triggerValue()).withSuggestedBinding(touch, right.triggerValue()))
            .withAction(Action.builder().actionHandle(PRIMARY).translatedName("Toggle aim rays").actionType(ActionType.BOOLEAN)
                .withSuggestedBinding(touch, left.xClick()).withSuggestedBinding(touch, right.aClick()))
            .withAction(Action.builder().actionHandle(SECONDARY).translatedName("Recenter").actionType(ActionType.BOOLEAN)
                .withSuggestedBinding(touch, left.yClick()).withSuggestedBinding(touch, right.bClick()))
            .withAction(Action.builder().actionHandle(HAPTIC).translatedName("Buzz").actionType(ActionType.HAPTIC)
                .withSuggestAllKnownHapticBindings()))
        .build();
  }

  // ---- locomotion math (pure, unit tested) ----

  /** Rescales past the dead zone so motion starts smoothly from zero. */
  public static float applyDeadzone(float value, float deadzone) {
    float magnitude = Math.abs(value);
    if (magnitude < deadzone) {
      return 0f;
    }
    float scaled = (magnitude - deadzone) / (1f - deadzone);
    return Math.copySign(Math.min(1f, scaled), value);
  }

  /**
   * Observer displacement for one frame.
   *
   * @param stickX
   *          left stick right (+) / left (-)
   * @param stickY
   *          left stick forward (+) / back (-)
   * @param rise
   *          right stick up (+) / down (-)
   * @param look
   *          headset look direction in world space; only its heading is used
   * @param speed
   *          meters per second at full deflection
   * @param tpf
   *          seconds this frame
   */
  public static Vector3f moveDelta(float stickX, float stickY, float rise, Vector3f look, float speed, float tpf) {
    Vector3f forward = new Vector3f(look.x, 0f, look.z);
    if (forward.lengthSquared() < 1e-6f) {
      forward.set(0f, 0f, -1f);
    } else {
      forward.normalizeLocal();
    }
    // forward x UNIT_Y
    Vector3f right = new Vector3f(-forward.z, 0f, forward.x);
    float x = applyDeadzone(stickX, DEADZONE);
    float y = applyDeadzone(stickY, DEADZONE);
    float up = applyDeadzone(rise, DEADZONE);
    return forward.multLocal(y).addLocal(right.multLocal(x)).addLocal(0f, up, 0f).multLocal(speed * tpf);
  }

  /**
   * Right-stick turning. Snap mode turns once per flick and re-arms when the
   * stick returns to centre; smooth mode turns continuously.
   */
  public static final class SnapTurn {
    private boolean armed = true;

    /**
     * @param stickX
     *          right stick right (+) / left (-)
     * @param snapDeg
     *          degrees per flick; 0 or less selects smooth turning
     * @param smoothDegPerSec
     *          smooth-mode rate at full deflection
     * @return radians to rotate the observer this frame, positive = left
     */
    public float update(float stickX, float snapDeg, float smoothDegPerSec, float tpf) {
      if (snapDeg <= 0f) {
        return -applyDeadzone(stickX, DEADZONE) * smoothDegPerSec * FastMath.DEG_TO_RAD * tpf;
      }
      float magnitude = Math.abs(stickX);
      if (magnitude < 0.3f) {
        armed = true;
        return 0f;
      }
      if (armed && magnitude > 0.7f) {
        armed = false;
        return -Math.signum(stickX) * snapDeg * FastMath.DEG_TO_RAD;
      }
      return 0f;
    }
  }

  /** Rising edge of an analog trigger with hysteresis. */
  public static final class TriggerEdge {
    private boolean down;

    /** @return true on the frame the trigger crosses into "pressed" */
    public boolean pressed(float value) {
      if (!down && value >= TRIGGER_PRESS) {
        down = true;
        return true;
      }
      if (down && value <= TRIGGER_RELEASE) {
        down = false;
      }
      return false;
    }
  }

  // ---- app state ----

  @Override
  public void initialize(Application app) {
    XrAppState xr = getState(XrAppState.class);
    if (xr == null || xr.getXrSession() == null) {
      failed = true;
      log.info("OpenXR controllers idle: no headset session");
      return;
    }
    try {
      super.initialize(app);
      root = new Node("_marker.xr.controllers");
      AssetManager assets = app.getAssetManager();
      hands.put(HandSide.LEFT, new HandMarker(assets, HandSide.LEFT, new ColorRGBA(0.2f, 0.5f, 1f, 1f)));
      hands.put(HandSide.RIGHT, new HandMarker(assets, HandSide.RIGHT, new ColorRGBA(1f, 0.35f, 0.2f, 1f)));
      for (HandMarker hand : hands.values()) {
        root.attachChild(hand.node);
      }
      Node scene = jme == null ? null : jme.getRootNode();
      if (scene != null) {
        scene.attachChild(root);
      }
      log.info("OpenXR controllers attached");
    } catch (Throwable t) {
      failed = true;
      log.warn("OpenXR controllers did not start: {}", t.toString());
      if (jme != null) {
        jme.error("OpenXR controllers did not start: %s", t.getMessage() == null ? t.toString() : t.getMessage());
      }
    }
  }

  @Override
  public void update(float tpf) {
    if (failed) {
      return;
    }
    try {
      super.update(tpf);
      if (!isReady()) {
        return;
      }
      XrAppState xr = getState(XrAppState.class);
      if (xr == null || xr.getXrSession() == null) {
        return;
      }
      if (!announced) {
        // Actions only register once the session is FOCUSED (headset worn).
        // Do not query bound sources here: xrEnumerateBoundSourcesForAction
        // can answer XR_ERROR_PATH_INVALID on the first focused frame and
        // Tamarin throws on it.
        announced = true;
        log.info("OpenXR controllers live");
        if (jme != null) {
          jme.info("OpenXR controllers live. Left stick walks, right stick turns, trigger picks, Y/B recenters.");
        }
      }
      JMonkeyEngineConfig cfg = jme == null ? null : jme.getConfig();
      updateHands(xr, cfg);
      locomote(xr, cfg, tpf);
      consecutiveFailures = 0;
    } catch (Throwable t) {
      consecutiveFailures++;
      if (consecutiveFailures == 1) {
        log.warn("OpenXR controller update failed; retrying. {}", t.toString());
      }
      if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
        failed = true;
        log.warn("OpenXR controller update kept failing; controllers stopped. {}", t.toString());
        if (jme != null) {
          jme.error("OpenXR controllers stopped: %s", t.getMessage() == null ? t.toString() : t.getMessage());
        }
      }
    }
  }

  private void updateHands(XrAppState xr, JMonkeyEngineConfig cfg) {
    for (HandMarker hand : hands.values()) {
      String input = hand.side.restrictToInputString;
      Optional<PoseActionState> grip = getPose_worldRelative(GRIP, hand.side);
      Optional<PoseActionState> aim = getPose_worldRelative(AIM, hand.side);
      hand.place(grip.orElse(null), aim.orElse(null), raysVisible);

      FloatActionState trigger = getFloatActionState(TRIGGER, input);
      if (hand.trigger.pressed(trigger.getState()) && aim.isPresent()) {
        PoseActionState pose = aim.get();
        Vector3f dir = pose.orientation().mult(Vector3f.UNIT_Z).negateLocal().normalizeLocal();
        Ray ray = new Ray(pose.position().clone(), dir);
        triggerHapticAction(HAPTIC, 0.05f, 60f, 0.5f, input);
        if (jme != null) {
          jme.pickWithRay(ray, "OpenXR " + hand.side.name().toLowerCase() + " trigger");
        }
      }

      BooleanActionState primary = getBooleanActionState(PRIMARY, input);
      if (primary.hasChanged() && primary.getState()) {
        raysVisible = !raysVisible;
      }
      BooleanActionState secondary = getBooleanActionState(SECONDARY, input);
      if (secondary.hasChanged() && secondary.getState()) {
        triggerHapticAction(HAPTIC, 0.1f, 60f, 0.8f, input);
        if (jme != null) {
          jme.recenterOpenXr();
        }
      }
    }
  }

  private void locomote(XrAppState xr, JMonkeyEngineConfig cfg, float tpf) {
    float speed = cfg == null ? 1.5f : cfg.openXrMoveSpeed;
    float snapDeg = cfg == null ? 0f : cfg.openXrSnapTurnDeg;
    float smoothDegPerSec = cfg == null ? 60f : cfg.openXrSmoothTurnDegPerSec;

    Vector2fActionState move = getVector2fActionState(MOVE, HandSide.LEFT.restrictToInputString);
    Vector2fActionState turn = getVector2fActionState(TURN, HandSide.RIGHT.restrictToInputString);

    Vector3f delta = moveDelta(move.getX(), move.getY(), turn.getY(), xr.getVrCameraLookDirection(), speed, tpf);
    if (delta.lengthSquared() > 0f) {
      xr.setObserverPosition(xr.getObserverPosition().add(delta));
    }
    float radians = snapTurn.update(turn.getX(), snapDeg, smoothDegPerSec, tpf);
    if (radians != 0f) {
      xr.rotateObserverWithoutMovingPlayer(radians);
    }
  }

  @Override
  protected void cleanup(Application app) {
    if (root != null) {
      root.removeFromParent();
      root = null;
    }
    hands.clear();
    if (failed) {
      return;
    }
    try {
      super.cleanup(app);
    } catch (Throwable t) {
      log.warn("OpenXR controller cleanup failed: {}", t.toString());
    }
  }

  /** Controller body at the grip pose plus a ray along the aim pose. */
  private static final class HandMarker {
    final HandSide side;
    final Node node;
    final Node grip;
    final Node aim;
    final Geometry ray;
    final TriggerEdge trigger = new TriggerEdge();

    HandMarker(AssetManager assets, HandSide side, ColorRGBA color) {
      this.side = side;
      String name = "_marker.xr." + side.name().toLowerCase();
      node = new Node(name);
      grip = new Node(name + ".grip");
      aim = new Node(name + ".aim");
      node.attachChild(grip);
      node.attachChild(aim);

      Material solid = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
      solid.setColor("Color", color);
      Geometry body = new Geometry(name + ".body", new Box(0.02f, 0.03f, 0.06f));
      body.setMaterial(solid);
      grip.attachChild(body);

      Material rayMat = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
      ColorRGBA faint = color.clone();
      faint.a = 0.6f;
      rayMat.setColor("Color", faint);
      rayMat.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
      ray = new Geometry(name + ".ray", new Line(Vector3f.ZERO, new Vector3f(0f, 0f, -RAY_LENGTH)));
      ray.setMaterial(rayMat);
      ray.setQueueBucket(Bucket.Transparent);
      aim.attachChild(ray);

      node.setCullHint(CullHint.Always);
    }

    void place(PoseActionState gripPose, PoseActionState aimPose, boolean showRay) {
      if (gripPose == null && aimPose == null) {
        node.setCullHint(CullHint.Always);
        return;
      }
      node.setCullHint(CullHint.Inherit);
      if (gripPose != null) {
        grip.setLocalTranslation(gripPose.position());
        grip.setLocalRotation(new Quaternion(gripPose.orientation()));
        grip.setCullHint(CullHint.Inherit);
      } else {
        grip.setCullHint(CullHint.Always);
      }
      if (aimPose != null) {
        aim.setLocalTranslation(aimPose.position());
        aim.setLocalRotation(new Quaternion(aimPose.orientation()));
      }
      ray.setCullHint(aimPose != null && showRay ? CullHint.Inherit : CullHint.Always);
    }
  }
}
