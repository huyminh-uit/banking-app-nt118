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

    /** Màn quét mặt nhận tiến độ và kết quả qua đây (đều được gọi trên luồng giao diện). */
    public interface Listener {
        /** progress 0..1 để vẽ vòng tiến trình. */
        void onStatus(String text, float progress);

        /** Đã qua đủ các bước. Chỉ được gọi 1 lần. */
        void onPassed();
    }

    private static final int HOLD_FRAMES = 8;        // số khung hình liên tiếp giữ yên
    /** Khuôn mặt phải rộng ít nhất 28% bề ngang khung hình, nhỏ hơn là đang để máy quá xa. */
    private static final float MIN_FACE_RATIO = 0.28f;
    /**
     * ML Kit trả "xác suất mắt đang mở" từ 0 đến 1. Dưới 0,25 coi là nhắm, trên 0,6 coi là mở. Để 2 ngưỡng cách xa
     * nhau cho khỏi nhầm lúc mắt lim dim.
     */
    private static final float EYE_CLOSED = 0.25f, EYE_OPEN = 0.6f;
    private static final float MAX_TURN = 15f;        // độ quay đầu tối đa (trái/phải)

    private final FaceDetector detector;
    private final Listener listener;
    private int holdFrames = 0;
    /** Đã thấy 2 mắt nhắm chưa. Một cái chớp = thấy nhắm rồi sau đó thấy mở lại. */
    private boolean eyesClosedSeen = false;
    private boolean done = false;
    /** ML Kit đang xử lý khung trước thì bỏ qua khung mới, không xếp hàng. */
    private boolean busy = false;

    /**
     * Bật chế độ nhanh (ưu tiên tốc độ hơn độ chính xác vị trí) và bật phân loại để có thông tin mắt mở / nhắm.
     */
    public FaceCheck(Listener listener) {
        this.listener = listener;
        detector = FaceDetection.getClient(new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build());
    }

    /**
     * CameraX gọi hàm này cho từng khung hình, trên luồng nền. Lưu ý bắt buộc phải proxy.close() sau khi xử lý
     * xong, quên là camera đứng hình vì không nhận được khung tiếp theo.
     * Ảnh từ camera có thể đang nằm ngang nên phải tính bề ngang thật theo góc xoay trước khi so kích thước khuôn
     * mặt.
     */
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

    /**
     * Kiểm tra lần lượt, sai bước nào thì đếm lại từ đầu (reset):
     * 1. đúng 1 khuôn mặt trong khung;
     * 2. mặt đủ gần;
     * 3. nhìn thẳng (đầu quay trái / phải không quá 15 độ);
     * 4. giữ được như vậy 8 khung hình liên tiếp;
     * 5. chớp mắt: thấy cả 2 mắt nhắm, rồi thấy cả 2 mắt mở lại.
     * Bước 5 là cái chặn ảnh in / ảnh trên màn hình khác, vì ảnh tĩnh không chớp mắt được.
     */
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
        // Đeo kính râm / khẩu trang che mắt thì ML Kit không tính được, trả null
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

    /** Người dùng rời khung hoặc quay đi: xoá tiến độ, làm lại từ bước giữ yên. */
    private void reset(String message) {
        holdFrames = 0;
        eyesClosedSeen = false;
        listener.onStatus(message, 0f);
    }

    /** Giải phóng bộ nhận diện của ML Kit khi đóng màn. */
    public void close() {
        detector.close();
    }
}
