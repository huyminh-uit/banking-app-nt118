package vn.edu.uit.bankingapp.ui.auth;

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
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.common.util.concurrent.ListenableFuture;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 92: đăng nhập bằng khuôn mặt (bảng trượt từ dưới lên màn đăng nhập).
 * Camera trước chạy thật; bước nhận diện đang giả lập (sau này so khớp với ảnh eKYC trên server).
 */
public class FaceLoginSheet {

    public static void show(AppCompatActivity activity, Runnable onSuccess) {
        new FaceLoginSheet(activity, onSuccess);
    }

    private final AppCompatActivity activity;
    private final BottomSheetDialog dialog;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ProcessCameraProvider provider;

    private FaceLoginSheet(AppCompatActivity activity, Runnable onSuccess) {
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
        dialog.setOnDismissListener(d -> {
            handler.removeCallbacksAndMessages(null);
            if (provider != null) provider.unbindAll();
        });

        startCamera(preview, ivFace);

        // Giả lập nhận diện: 2,5 giây
        handler.postDelayed(() -> {
            tvStatus.setText("✓  Đã nhận diện");
            tvStatus.setTextColor(Ui.color(activity, R.color.success));
            handler.postDelayed(() -> {
                dialog.dismiss();
                onSuccess.run();
            }, 500);
        }, 2500);

        dialog.show();
    }

    private void startCamera(PreviewView previewView, View placeholder) {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(activity);
        future.addListener(() -> {
            try {
                provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                provider.unbindAll();
                provider.bindToLifecycle(activity, CameraSelector.DEFAULT_FRONT_CAMERA, preview);
                placeholder.setVisibility(View.GONE);
            } catch (Exception e) {
                placeholder.setVisibility(View.VISIBLE);
            }
        }, ContextCompat.getMainExecutor(activity));
    }
}
