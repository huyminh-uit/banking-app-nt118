package vn.edu.uit.bankingapp.ui;

import android.graphics.Rect;
import android.media.Image;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import java.util.List;

/**
 * Kiểm tra khuôn mặt người thật trước camera trước (ML Kit Face Detection, chạy trên máy):
 * 1. Có đúng 1 khuôn mặt, đủ lớn, nhìn thẳng và giữ yên một lúc.
 * 2. Chớp mắt 1 lần (ảnh chụp / màn hình khác không chớp mắt được) → đạt.
 */
public class FaceCheck implements ImageAnalysis.Analyzer {

    public interface Listener {
        /** progress 0..1 để vẽ vòng tiến trình. */
        void onStatus(String text, float progress);

        void onPassed();
    }

    private static final int HOLD_FRAMES = 8;        // số khung hình liên tiếp giữ yên
    private static final float MIN_FACE_RATIO = 0.28f;
    private static final float EYE_CLOSED = 0.25f, EYE_OPEN = 0.6f;
    private static final float MAX_TURN = 15f;        // độ quay đầu tối đa (trái/phải)

    private final FaceDetector detector;
    private final Listener listener;
    private int holdFrames = 0;
    private boolean eyesClosedSeen = false;
    private boolean done = false;
    private boolean busy = false;

    public FaceCheck(Listener listener) {
        this.listener = listener;
        detector = FaceDetection.getClient(new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build());
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    @Override
    public void analyze(@NonNull ImageProxy proxy) {
        Image media = proxy.getImage();
        if (media == null || done || busy) {
            proxy.close();
            return;
        }
        busy = true;
        int rotation = proxy.getImageInfo().getRotationDegrees();
        int frameWidth = rotation % 180 == 0 ? proxy.getWidth() : proxy.getHeight();
        InputImage img = InputImage.fromMediaImage(media, rotation);
        detector.process(img)
                .addOnSuccessListener(faces -> handle(faces, frameWidth))
                .addOnCompleteListener(t -> {
                    busy = false;
                    proxy.close();
                });
    }

    private void handle(List<Face> faces, int frameWidth) {
        if (done) return;
        if (faces.isEmpty()) {
            reset("Đưa khuôn mặt vào giữa khung");
            return;
        }
        if (faces.size() > 1) {
            reset("Chỉ để một người trong khung hình");
            return;
        }
        Face face = faces.get(0);
        Rect box = face.getBoundingBox();
        if (box.width() < frameWidth * MIN_FACE_RATIO) {
            reset("Đưa điện thoại lại gần hơn");
            return;
        }
        if (Math.abs(face.getHeadEulerAngleY()) > MAX_TURN) {
            reset("Nhìn thẳng vào camera");
            return;
        }

        if (holdFrames < HOLD_FRAMES) {
            holdFrames++;
            listener.onStatus("Giữ yên khuôn mặt…", 0.5f * holdFrames / HOLD_FRAMES);
            return;
        }

        Float left = face.getLeftEyeOpenProbability();
        Float right = face.getRightEyeOpenProbability();
        if (left == null || right == null) {
            listener.onStatus("Bỏ kính / khẩu trang để thấy rõ mắt", 0.5f);
            return;
        }
        if (!eyesClosedSeen) {
            if (left < EYE_CLOSED && right < EYE_CLOSED) {
                eyesClosedSeen = true;
                listener.onStatus("Mở mắt ra…", 0.8f);
            } else {
                listener.onStatus("Chớp mắt một lần", 0.5f);
            }
            return;
        }
        if (left > EYE_OPEN && right > EYE_OPEN) {
            done = true;
            listener.onStatus("✓  Đã xác thực khuôn mặt", 1f);
            listener.onPassed();
        }
    }

    private void reset(String message) {
        holdFrames = 0;
        eyesClosedSeen = false;
        listener.onStatus(message, 0f);
    }

    public void close() {
        detector.close();
    }
}
