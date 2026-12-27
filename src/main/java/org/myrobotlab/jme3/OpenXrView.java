package org.myrobotlab.jme3;

import org.myrobotlab.logging.LoggerFactory;
import org.myrobotlab.service.JMonkeyEngine;
import org.slf4j.Logger;

import com.jme3.app.Application;
import com.onemillionworlds.tamarin.openxr.XrAppState;
import com.onemillionworlds.tamarin.openxr.XrSettings;

import org.lwjgl.PointerBuffer;
import org.lwjgl.openxr.XR10;
import org.lwjgl.openxr.XrApplicationInfo;
import org.lwjgl.openxr.XrInstance;
import org.lwjgl.openxr.XrInstanceCreateInfo;
import org.lwjgl.system.MemoryStack;

/**
 * OpenXR session for the simulator window. A missing runtime is logged and
 * ignored so the desktop window keeps running.
 */
public final class OpenXrView {

  public final static Logger log = LoggerFactory.getLogger(OpenXrView.class);

  private OpenXrView() {
  }

  /** {@code XR_MAKE_VERSION} from the OpenXR specification. */
  static long xrVersion(int major, int minor, int patch) {
    return (((long) major & 0xffffL) << 48) | (((long) minor & 0xffffL) << 32) | ((long) patch & 0xffffffffL);
  }

  /**
   * Create and destroy an OpenXR instance. False when the Meta (or other)
   * runtime is not installed, not running, or the loader cannot be found.
   */
  public static boolean runtimeAvailable() {
    try (MemoryStack stack = MemoryStack.stackPush()) {
      XrApplicationInfo applicationInfo = XrApplicationInfo.calloc(stack);
      applicationInfo.applicationName(stack.UTF8("MyRobotLab"));
      applicationInfo.applicationVersion(1);
      applicationInfo.engineName(stack.UTF8("jMonkeyEngine"));
      applicationInfo.engineVersion(1);
      // OpenXR 1.0. LWJGL 3.3.3 only exposes XR_CURRENT_API_VERSION, which is
      // newer than the Oculus runtime and comes back as XR_ERROR_API_VERSION_UNSUPPORTED.
      applicationInfo.apiVersion(xrVersion(1, 0, 0));

      XrInstanceCreateInfo createInfo = XrInstanceCreateInfo.calloc(stack);
      createInfo.type(XR10.XR_TYPE_INSTANCE_CREATE_INFO);
      createInfo.applicationInfo(applicationInfo);

      PointerBuffer instancePtr = stack.mallocPointer(1);
      int result = XR10.xrCreateInstance(createInfo, instancePtr);
      if (result != XR10.XR_SUCCESS || instancePtr.get(0) == 0L) {
        log.info("OpenXR xrCreateInstance returned {}", result);
        return false;
      }
      XrInstance instance = new XrInstance(instancePtr.get(0), createInfo);
      XR10.xrDestroyInstance(instance);
      return true;
    } catch (Throwable t) {
      log.info("OpenXR runtime not available: {}", t.toString());
      return false;
    }
  }

  /**
   * Eye cameras for {@code rootNode}. Failures stay inside this state so
   * {@code LwjglWindow} does not tear down the desktop view.
   */
  public static final class Session extends XrAppState {

    private final JMonkeyEngine jme;
    private boolean failed;

    public Session(XrSettings settings, JMonkeyEngine jme) {
      super(settings);
      this.jme = jme;
    }

    @Override
    protected void initialize(Application app) {
      try {
        super.initialize(app);
        log.info("OpenXR session started ({})", getSystemName());
        if (jme != null) {
          jme.info("OpenXR view is on (%s). Put on the headset. This window keeps the mouse orbit.", getSystemName());
        }
      } catch (Throwable t) {
        failed = true;
        String msg = t.getMessage() == null ? t.toString() : t.getMessage();
        log.warn("OpenXR session did not start. The desktop window is unchanged. {}", msg);
        if (jme != null) {
          jme.error("OpenXR session did not start: %s", msg);
        }
      }
    }

    @Override
    public void update(float tpf) {
      if (failed || getXrSession() == null) {
        return;
      }
      try {
        super.update(tpf);
      } catch (Throwable t) {
        failed = true;
        String msg = t.getMessage() == null ? t.toString() : t.getMessage();
        log.warn("OpenXR frame failed. Headset view stopped. {}", msg);
        if (jme != null) {
          jme.error("OpenXR frame failed: %s", msg);
        }
      }
    }

    @Override
    public void postRender() {
      if (failed || getXrSession() == null) {
        return;
      }
      try {
        super.postRender();
      } catch (Throwable t) {
        failed = true;
        log.warn("OpenXR present failed. Headset view stopped. {}", t.toString());
      }
    }

    @Override
    protected void cleanup(Application app) {
      if (getXrSession() == null) {
        return;
      }
      try {
        super.cleanup(app);
      } catch (Throwable t) {
        log.warn("OpenXR cleanup failed: {}", t.toString());
      }
    }
  }
}
