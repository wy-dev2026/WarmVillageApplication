package com.xxxy.yy.warmvillageapplication;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.display.DisplayManager;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Display;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 失重瞬间静默抓拍：不显示预览界面，通过 Camera2 直接输出一张 JPEG。
 * 抓拍发生在自由落体（g<2.5）刚被识别的瞬间，尽量在手机仍处于手中、朝向正常时取到有效画面。
 */
public final class FallCameraCapture {

    private static final long TIMEOUT_MS = 2800L;

    public interface Callback {
        void onCaptured(byte[] jpeg);
        void onFailed(String reason);
    }

    private FallCameraCapture() {
    }

    public static void capture(Context context, Callback callback) {
        if (context == null || callback == null) {
            return;
        }
        final Context app = context.getApplicationContext();
        if (app.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            callback.onFailed("未授予相机权限");
            return;
        }
        HandlerThread thread = new HandlerThread("wv-fall-camera");
        thread.start();
        new Task(app, thread, new Handler(thread.getLooper()), callback).start();
    }

    private static final class Task extends CameraDevice.StateCallback {
        private final Context ctx;
        private final HandlerThread thread;
        private final Handler handler;
        private final Callback callback;
        private final AtomicBoolean finished = new AtomicBoolean(false);
        private CameraDevice device;
        private CameraCaptureSession session;
        private ImageReader reader;
        private int jpegOrientation = 90;

        Task(Context ctx, HandlerThread thread, Handler handler, Callback callback) {
            this.ctx = ctx;
            this.thread = thread;
            this.handler = handler;
            this.callback = callback;
        }

        void start() {
            handler.postDelayed(() -> finish(null, "抓拍超时"), TIMEOUT_MS);
            try {
                CameraManager manager = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
                if (manager == null) {
                    finish(null, "相机服务不可用");
                    return;
                }
                String cameraId = chooseCamera(manager);
                if (cameraId == null) {
                    finish(null, "未找到可用摄像头");
                    return;
                }
                CameraCharacteristics ch = manager.getCameraCharacteristics(cameraId);
                Size size = chooseSize(ch);
                jpegOrientation = computeOrientation(ch);
                reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.JPEG, 1);
                reader.setOnImageAvailableListener(r -> {
                    Image img = null;
                    try {
                        img = r.acquireNextImage();
                        if (img == null) {
                            return;
                        }
                        ByteBuffer buf = img.getPlanes()[0].getBuffer();
                        byte[] bytes = new byte[buf.remaining()];
                        buf.get(bytes);
                        finish(bytes, null);
                    } catch (Exception e) {
                        finish(null, "读取抓拍照片失败：" + e.getMessage());
                    } finally {
                        if (img != null) {
                            try {
                                img.close();
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }, handler);
                manager.openCamera(cameraId, this, handler);
            } catch (Exception e) {
                finish(null, "打开相机失败：" + e.getMessage());
            }
        }

        /** 优先前置摄像头（手机在手中时朝向人），无前置则用后置。 */
        private String chooseCamera(CameraManager manager) {
            try {
                String front = null;
                String back = null;
                for (String id : manager.getCameraIdList()) {
                    Integer facing = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT && front == null) {
                        front = id;
                    }
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK && back == null) {
                        back = id;
                    }
                }
                return front != null ? front : back;
            } catch (Exception e) {
                return null;
            }
        }

        private Size chooseSize(CameraCharacteristics ch) {
            try {
                android.hardware.camera2.params.StreamConfigurationMap map =
                        ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                Size[] sizes = map == null ? null : map.getOutputSizes(ImageFormat.JPEG);
                Size best = null;
                if (sizes != null) {
                    for (Size s : sizes) {
                        if (s.getWidth() <= 1600 && s.getHeight() <= 1200
                                && (best == null || s.getWidth() * s.getHeight() > best.getWidth() * best.getHeight())) {
                            best = s;
                        }
                    }
                }
                if (best != null) {
                    return best;
                }
            } catch (Exception ignored) {
            }
            return new Size(1280, 960);
        }

        /** 按当前屏幕方向与摄像头方向设置 JPEG 旋转角，保证照片中人物方向正常。 */
        private int computeOrientation(CameraCharacteristics ch) {
            try {
                Integer sensor = ch.get(CameraCharacteristics.SENSOR_ORIENTATION);
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
                Display display = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
                int rotation = display == null ? Surface.ROTATION_0 : display.getRotation();
                int degrees = 0;
                if (rotation == Surface.ROTATION_90) {
                    degrees = 90;
                } else if (rotation == Surface.ROTATION_180) {
                    degrees = 180;
                } else if (rotation == Surface.ROTATION_270) {
                    degrees = 270;
                }
                int so = sensor == null ? 90 : sensor;
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) {
                    int o = (so + degrees) % 360;
                    return (360 - o) % 360;
                }
                return (so - degrees + 360) % 360;
            } catch (Exception e) {
                return 90;
            }
        }

        @Override
        public void onOpened(CameraDevice camera) {
            device = camera;
            try {
                final Surface surface = reader.getSurface();
                List<Surface> surfaces = new ArrayList<>();
                surfaces.add(surface);
                camera.createCaptureSession(surfaces, new CameraCaptureSession.StateCallback() {
                    @Override
                    public void onConfigured(CameraCaptureSession s) {
                        session = s;
                        try {
                            CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                            b.addTarget(surface);
                            b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                            b.set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation);
                            session.capture(b.build(), new CameraCaptureSession.CaptureCallback() {
                            }, handler);
                        } catch (Exception e) {
                            finish(null, "发起抓拍失败：" + e.getMessage());
                        }
                    }

                    @Override
                    public void onConfigureFailed(CameraCaptureSession s) {
                        finish(null, "相机抓拍会话配置失败");
                    }
                }, handler);
            } catch (Exception e) {
                finish(null, "创建抓拍会话失败：" + e.getMessage());
            }
        }

        @Override
        public void onDisconnected(CameraDevice camera) {
            finish(null, "相机连接断开");
        }

        @Override
        public void onError(CameraDevice camera, int error) {
            finish(null, "相机错误 code=" + error);
        }

        void finish(byte[] jpeg, String reason) {
            if (!finished.compareAndSet(false, true)) {
                return;
            }
            try {
                handler.removeCallbacksAndMessages(null);
            } catch (Exception ignored) {
            }
            try {
                if (session != null) {
                    session.close();
                }
            } catch (Exception ignored) {
            }
            try {
                if (device != null) {
                    device.close();
                }
            } catch (Exception ignored) {
            }
            try {
                if (reader != null) {
                    reader.close();
                }
            } catch (Exception ignored) {
            }
            try {
                thread.quitSafely();
            } catch (Exception ignored) {
            }
            if (jpeg != null && jpeg.length > 0) {
                callback.onCaptured(jpeg);
            } else {
                callback.onFailed(reason == null ? "未获得照片" : reason);
            }
        }
    }
}
