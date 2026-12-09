package org.myrobotlab.service.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.myrobotlab.jme3.UserDataConfig;

public class JMonkeyEngineConfig extends ServiceConfig {

  /**
   * JME renderer id ({@code LWJGL-OpenGL2}, {@code LWJGL-OpenGL31}, …). Null
   * chooses from the CPU: OpenGL 2.0 on ARM / Raspberry Pi (Mesa is not 3.2
   * core), OpenGL 3.2 elsewhere. When {@link #openXr} is on and this is null,
   * desktop uses OpenGL 4.5.
   */
  public String renderer;

  /**
   * Stereo OpenXR view of this scene for an Oculus Rift (Meta PC runtime).
   * Off keeps the desktop window. Ignored on ARM. Do not also run the
   * OculusRift service; LibOVR and this runtime will fight over the headset.
   */
  public boolean openXr = false;

  /**
   * With {@link #openXr}: track the Oculus Touch controllers (marker + aim ray
   * per hand), move with the thumbsticks, trigger ray-picks the scene, Y/B
   * recenters, X/A hides the rays.
   */
  public boolean openXrControllers = true;

  /** Left-stick walking speed in meters per second at full deflection. */
  public float openXrMoveSpeed = 1.5f;

  /**
   * Degrees per right-stick flick. 0 (the default) turns smoothly at
   * {@link #openXrSmoothTurnDegPerSec} instead.
   */
  public float openXrSnapTurnDeg = 0f;

  /** Smooth-turn rate at full right-stick deflection, degrees per second. */
  public float openXrSmoothTurnDegPerSec = 60f;


  /**
   * Models for JMonkeyEngine to load - can be of format
   */
  public List<String> models = new ArrayList<>();
  
  /**
   * A spatial associated with some part of the scene graph
   */
  public Map<String, UserDataConfig> nodes = new LinkedHashMap<>();
  public Map<String, String[]> multiMapped = new LinkedHashMap<>();
  
  /**
   * The name of the node which the camera should look at
   */
  public String cameraLookAt;

  /**
   * VinMoov node to parent the chest depth camera (e.g. {@code i01.torso.topStom}).
   */
  public String chestCameraParent;

  /** Scene-graph name of the dummy chest depth camera. */
  public String chestCameraNode = "i01.chest.depthCamera";

  /**
   * Place the dummy camera at the visual center of the torso mesh (excluding
   * head/arms), then apply {@link #chestCameraX}/{@link #chestCameraY}/
   * {@link #chestCameraZ} as a local offset. Without this the camera often
   * lands at the world origin (on the floor) when the joint pivot is not the
   * chest center.
   */
  public boolean chestCameraCenterOnTorso = true;

  /**
   * Local translation offset in meters (JME Y-up), added after torso centering.
   * Default is a few centimeters forward of the chest plate.
   */
  public float chestCameraX = 0f;
  public float chestCameraY = 0f;
  public float chestCameraZ = 0.06f;

  /**
   * Extra rotation relative to the chest plate, degrees (pitch about X, yaw
   * about Y, roll about Z). Zero keeps the depth cone level with the plate.
   * The VinMoov {@code topStom} joint is pitched nose-up and the torso mesh
   * cancels that; the mount copies the mesh, so this pitch is not added on
   * top of the joint axis.
   */
  public float chestCameraPitchDeg = 0f;
  public float chestCameraYawDeg = 0f;
  public float chestCameraRollDeg = 0f;

  /** Draw the colorized depth map on the HUD. */
  public boolean depthHud = true;

  /** Draw the 3D depth point cloud parented to the chest camera. */
  public boolean depthCloud = true;

  /**
   * Calibration multiplier on camera-frame meters. {@code 1} is real-world
   * (same units as IK / VinMoov). Use {@code setDepthCloudScale} or
   * {@code calibrateDepthScale} after a mesh click if a tape measure disagrees.
   */
  public float depthCloudScale = 1f;

  /** Yellow 1 m stick along the chest camera +Z (forward) for scale checks. */
  public boolean depthMeterStick = true;

  /**
   * Divide out the chest node's world scale so 1 m of depth stays 1 m even
   * when the rig is imported with a non-unit scale.
   */
  public boolean depthCloudMatchWorldMeters = true;

  /**
   * Edge length of each depth voxel in meters (before scale). ~3 cm fills a
   * stride-8 OAK-D cloud at 1–2 m so it reads as a surface, not dust.
   */
  public float depthCloudVoxelM = 0.03f;

  /**
   * Draw an organized RGB-textured mesh instead of voxel cubes. OakD's
   * {@code rgbMesh} checkbox publishes this to the simulator.
   */
  public boolean depthRgbMesh = false;

  /**
   * Drop a mesh quad when any edge's Z jump exceeds this (meters). Stops
   * rubber-sheet triangles across object silhouettes.
   */
  public float depthMeshMaxEdgeM = 0.12f;

  /**
   * Left-click on the visible OAK-D voxel cloud or RGB mesh publishes that
   * world point ({@code publishClickPoint}) so Fabrik can {@code moveTo} it.
   */
  public boolean depthClickToIk = true;

  /**
   * Cyan voxel cloud of palm positions the InMoov left arm can reach. Off until
   * the JMonkeyEngine or Fabrik panel turns it on.
   */
  public boolean reachCloud = false;

  /** Servo samples per left-arm joint when the simulator builds the cloud. */
  public int reachCloudSteps = 8;

  /** Merge nearby palm samples into this cell size (meters). */
  public float reachCloudVoxelM = 0.025f;

}
