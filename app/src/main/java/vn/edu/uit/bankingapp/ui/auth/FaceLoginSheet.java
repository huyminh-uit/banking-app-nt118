package vn.edu.uit.bankingapp.ui.auth;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.ApiError;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.FaceCheck;
import vn.edu.uit.bankingapp.utils.Images;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 92: đăng nhập bằng khuôn mặt (bảng trượt từ dưới lên màn đăng nhập).
 * Camera trước + ML Kit kiểm tra người thật (nhìn thẳng, chớp mắt), đạt thì chụp 1 ảnh gửi server cùng refresh token
 * của máy này; server so với khuôn mặt mẫu của chủ tài khoản rồi mới cấp phiên đăng nhập.
 */
public class FaceLoginSheet {

    /** Kết quả đăng nhập bằng khuôn mặt. */
    public interface Listener {
        void onSession(Dto.Session s);

        void onError(ApiError e);
    }

    /** Mở bảng. Mọi việc nằm trong constructor, đóng bảng là tự dọn camera. */
    public static void show(AppCompatActivity activity, String refreshToken, Listener listener) {
        new FaceLoginSheet(activity, refreshToken, listener);
    }

    private final AppCompatActivity activity;
    private final BottomSheetDialog dialog;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ProcessCameraProvider provider;
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    private FaceCheck check;

    /**
     * Dựng bảng, bật camera trước và cho FaceCheck soi từng khung hình. Trình tự:
     * 1. FaceCheck báo trạng thái ("Đưa mặt vào khung", "Hãy chớp mắt"...) qua onStatus.
     * 2. Đủ điều kiện người thật thì onPassed chạy: đợi 0,5 giây cho mắt mở lại (ảnh đang nhắm mắt thì server so
     * không khớp), lấy 1 khung hình từ PreviewView.
     * 3. Gửi ảnh + refresh token lên POST /auth/face-login. Server so với ảnh mẫu rồi trả phiên mới hoặc lỗi; cả 2
     * trường hợp đều đóng bảng và báo về màn Đăng nhập qua listener.
     * Việc so khuôn mặt làm ở server, trên máy chỉ kiểm tra có phải người thật đang đứng trước camera không.
     */
    private FaceLoginSheet(AppCompatActivity activity, String refreshToken, Listener listener) {
        this.activity = activity;

        View view = LayoutInflater.from(activity).inflate(R.layout.sheet_face_login, null);
        dialog = new BottomSheetDialog(activity);
        dialog.setContentView(view);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        View parent = (View) view.getParent();
        if (parent != null) parent.setBackgroundColor(Color.TRANSPARENT);

        PreviewView preview = view.findViewById(R.id.previewView);
        View ivFace = view.findViewById(R.id.ivFace);
        TextView tvStatus = view.findViewById(R.id.tvStatus);

        // Khung camera tròn
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        preview.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
        preview.setClipToOutline(true);

        view.findViewById(R.id.tvUsePassword).setOnClickListener(v -> dialog.dismiss());
        // Đóng bảng (bấm ra ngoài, vuốt xuống, hoặc xong việc): tắt camera, dừng luồng phân tích ảnh, giải phóng
        // ML Kit
        dialog.setOnDismissListener(d -> {
            handler.removeCallbacksAndMessages(null);
            if (provider != null) provider.unbindAll();
            analyzer.shutdown();
            if (check != null) check.close();
        });

        check = new FaceCheck(new FaceCheck.Listener() {
            @Override
            public void onStatus(String text, float progress) {
                tvStatus.setText(text);
            }

            @Override
            public void onPassed() {
                tvStatus.setTextColor(Ui.color(activity, R.color.success));
                // Đợi mắt mở lại sau cái chớp rồi chụp 1 khung hình gửi server đối chiếu
                handler.postDelayed(() -> {
                    if (!dialog.isShowing()) return;
                    Bitmap frame = preview.getBitmap();
                    if (provider != null) provider.unbindAll();
                    if (frame == null) {
                        tvStatus.setTextColor(Ui.color(activity, R.color.danger));
                        tvStatus.setText("Không chụp được ảnh, vui lòng thử lại");
                        return;
                    }
                    tvStatus.setText("Đang đối chiếu khuôn mặt…");
                    Api.call(activity, Api.get().faceLogin(Images.text(refreshToken), Images.part("image", Images.jpeg(frame, 720))),
                            s -> {
                                dialog.dismiss();
                                listener.onSession(s);
                            }, e -> {
                                dialog.dismiss();
                                listener.onError(e);
                            });
                }, 500);
            }
        });
        startCamera(preview, ivFace);

        dialog.show();
    }

    /**
     * Gắn camera trước vào 2 đầu ra: Preview để người dùng thấy mặt mình, ImageAnalysis đưa từng khung hình cho
     * FaceCheck. KEEP_ONLY_LATEST: ML Kit xử lý không kịp thì bỏ khung cũ, chỉ lấy khung mới nhất, để hình không
     * bị trễ.
     * Không mở được camera thì hiện lại hình minh hoạ.
     */
    private void startCamera(PreviewView previewView, View placeholder) {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(activity);
        future.addListener(() -> {
            try {
                provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(analyzer, check);
                provider.unbindAll();
                provider.bindToLifecycle(activity, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis);
                placeholder.setVisibility(View.GONE);
            } catch (Exception e) {
                placeholder.setVisibility(View.VISIBLE);
            }
        }, ContextCompat.getMainExecutor(activity));
    }
}
