package org.myrobotlab.jme3;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;

/**
 * Thumbstick locomotion math for the headset view. No OpenXR runtime needed.
 */
public class OpenXrControllersTest {

  private static final float EPS = 1e-5f;

  @Test
  public void deadzoneRescalesFromZero() {
    assertEquals(0f, OpenXrControllers.applyDeadzone(0.1f, 0.15f), EPS);
    assertEquals(0f, OpenXrControllers.applyDeadzone(-0.1f, 0.15f), EPS);
    assertEquals(0f, OpenXrControllers.applyDeadzone(0.15f, 0.15f), EPS);
    assertEquals(1f, OpenXrControllers.applyDeadzone(1f, 0.15f), EPS);
    assertEquals(-1f, OpenXrControllers.applyDeadzone(-1f, 0.15f), EPS);
    // half way between the dead zone edge and full deflection
    assertEquals(0.5f, OpenXrControllers.applyDeadzone(0.575f, 0.15f), EPS);
    assertEquals(1f, OpenXrControllers.applyDeadzone(1.5f, 0.15f), EPS);
  }

  @Test
  public void forwardFollowsHeadsetHeadingIgnoringPitch() {
    // looking down-forward along -Z: only the heading counts
    Vector3f look = new Vector3f(0f, -0.7f, -0.7f);
    Vector3f d = OpenXrControllers.moveDelta(0f, 1f, 0f, look, 2f, 0.5f);
    assertEquals(0f, d.x, EPS);
    assertEquals(0f, d.y, EPS);
    assertEquals(-1f, d.z, EPS);
  }

  @Test
  public void strafeIsRightOfHeading() {
    Vector3f look = new Vector3f(0f, 0f, -1f);
    Vector3f d = OpenXrControllers.moveDelta(1f, 0f, 0f, look, 1f, 1f);
    assertEquals(1f, d.x, EPS);
    assertEquals(0f, d.z, EPS);

    // facing +X, right is +Z
    d = OpenXrControllers.moveDelta(1f, 0f, 0f, new Vector3f(1f, 0f, 0f), 1f, 1f);
    assertEquals(0f, d.x, EPS);
    assertEquals(1f, d.z, EPS);
  }

  @Test
  public void riseIsVerticalAndStickRestIsStill() {
    Vector3f d = OpenXrControllers.moveDelta(0f, 0f, 1f, new Vector3f(0f, 0f, -1f), 1f, 1f);
    assertEquals(new Vector3f(0f, 1f, 0f), d);
    d = OpenXrControllers.moveDelta(0.05f, -0.1f, 0.1f, new Vector3f(0f, 0f, -1f), 1f, 1f);
    assertEquals(0f, d.lengthSquared(), EPS);
  }

  @Test
  public void straightDownLookStillWalksSomewhere() {
    Vector3f d = OpenXrControllers.moveDelta(0f, 1f, 0f, new Vector3f(0f, -1f, 0f), 1f, 1f);
    assertEquals(1f, d.length(), EPS);
    assertEquals(0f, d.y, EPS);
  }

  @Test
  public void snapTurnFiresOncePerFlick() {
    OpenXrControllers.SnapTurn turn = new OpenXrControllers.SnapTurn();
    // push right: one 30 degree right turn (negative = right)
    assertEquals(-30f * FastMath.DEG_TO_RAD, turn.update(0.9f, 30f, 60f, 0.016f), EPS);
    assertEquals(0f, turn.update(1f, 30f, 60f, 0.016f), EPS);
    assertEquals(0f, turn.update(0.5f, 30f, 60f, 0.016f), EPS);
    // return to centre re-arms
    assertEquals(0f, turn.update(0.1f, 30f, 60f, 0.016f), EPS);
    assertEquals(30f * FastMath.DEG_TO_RAD, turn.update(-0.8f, 30f, 60f, 0.016f), EPS);
  }

  @Test
  public void smoothTurnScalesWithTimeAndDeflection() {
    OpenXrControllers.SnapTurn turn = new OpenXrControllers.SnapTurn();
    float oneSecondFull = turn.update(1f, 0f, 60f, 1f);
    assertEquals(-60f * FastMath.DEG_TO_RAD, oneSecondFull, EPS);
    assertEquals(0f, turn.update(0.1f, 0f, 60f, 1f), EPS);
    assertTrue(turn.update(-1f, 0f, 60f, 0.5f) > 0f);
  }

  /**
   * Every Oculus Touch binding must be a path the OpenXR 1.0 spec lists for
   * {@code /interaction_profiles/oculus/touch_controller}; one bad path makes
   * the runtime drop the whole profile.
   */
  @Test
  public void touchBindingsAreSpecPaths() {
    java.util.Set<String> both = java.util.Set.of("/input/squeeze/value", "/input/trigger/value", "/input/trigger/touch",
        "/input/thumbstick", "/input/thumbstick/x", "/input/thumbstick/y", "/input/thumbstick/click",
        "/input/thumbstick/touch", "/input/thumbrest/touch", "/input/grip/pose", "/input/aim/pose", "/output/haptic");
    java.util.Set<String> left = java.util.Set.of("/input/x/click", "/input/x/touch", "/input/y/click", "/input/y/touch",
        "/input/menu/click");
    java.util.Set<String> right = java.util.Set.of("/input/a/click", "/input/a/touch", "/input/b/click", "/input/b/touch",
        "/input/system/click");
    int touchBindings = 0;
    for (com.onemillionworlds.tamarin.actions.actionprofile.ActionSet set : OpenXrControllers.manifest().getActionSets()) {
      for (com.onemillionworlds.tamarin.actions.actionprofile.Action action : set.getActions()) {
        for (com.onemillionworlds.tamarin.actions.actionprofile.SuggestedBinding b : action.getSuggestedBindings()) {
          if (!com.onemillionworlds.tamarin.actions.controllerprofile.OculusTouchController.PROFILE.equals(b.getProfile())) {
            continue;
          }
          touchBindings++;
          String hand = b.getBinding().startsWith("/user/hand/left") ? "/user/hand/left" : "/user/hand/right";
          assertTrue(b.getBinding(), b.getBinding().startsWith(hand));
          String component = b.getBinding().substring(hand.length());
          java.util.Set<String> handOnly = hand.endsWith("left") ? left : right;
          assertTrue("not a Touch path: " + b.getBinding(), both.contains(component) || handOnly.contains(component));
        }
      }
    }
    // grip, aim, move, turn, trigger x2, primary x2, secondary x2, haptic x2
    assertEquals(14, touchBindings);
  }

  @Test
  public void triggerEdgeHasHysteresis() {
    OpenXrControllers.TriggerEdge edge = new OpenXrControllers.TriggerEdge();
    assertFalse(edge.pressed(0.3f));
    assertFalse(edge.pressed(0.5f));
    assertTrue(edge.pressed(0.7f));
    assertFalse(edge.pressed(1f));
    assertFalse(edge.pressed(0.5f)); // not yet released
    assertFalse(edge.pressed(0.3f)); // released
    assertTrue(edge.pressed(0.9f));
  }
}
