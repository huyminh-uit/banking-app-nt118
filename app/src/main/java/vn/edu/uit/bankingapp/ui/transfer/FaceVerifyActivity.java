package vn.edu.uit.bankingapp.ui.transfer;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Outline;
import android.os.Bundle;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.common.util.concurrent.ListenableFuture;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 94: xác thực khuôn mặt cho giao dịch trên 10 triệu.
 * Camera trước chạy thật; bước so khớp với ảnh CCCD đang giả lập (sau này gọi API eKYC).
 */
public class FaceVerifyActivity extends AppCompatActivity {

    private static final String EXTRA_REQ = "req";
    private static final String EXTRA_PASSWORD = "password";

    public static Intent intent(Context c, TransferRequest req) {
        return new Intent(c, FaceVerifyActivity.class).putExtra(EXTRA_REQ, req);
    }

    /** Màn 56: bước cuối của đổi mật khẩu (Mật khẩu → Mã OTP → Khuôn mặt). */
    public static Intent intentPassword(Context c) {
        return new Intent(c, FaceVerifyActivity.class).putExtra(EXTRA_PASSWORD, true);
    }

    private PreviewView previewView;
    private View ivPlaceholder, stepFaceBar;
    private FaceRingView ringView;
    private TextView tvStatus;
    private ValueAnimator scan;

    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) begin();
                else askPermissionAgain();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_face_verify);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        TransferRequest req = (TransferRequest) getIntent().getSerializableExtra(EXTRA_REQ);
        if (req != null) {
            ((TextView) findViewById(R.id.tvDesc)).setText("Chuyển " + Format.money(req.amount)
                    + " VND đến " + req.receiverName + ". Đưa khuôn mặt vào khung và giữ yên.");
        }

        if (getIntent().getBooleanExtra(EXTRA_PASSWORD, false)) {
            ((TextView) findViewById(R.id.tvStep1)).setText("Mật khẩu");
            ((TextView) findViewById(R.id.tvStep2)).setText("Mã OTP");
            ((TextView) findViewById(R.id.tvDesc)).setText("Đưa khuôn mặt vào khung và giữ yên trong 2 giây");
        }

        previewView = findViewById(R.id.previewView);
        ivPlaceholder = findViewById(R.id.ivPlaceholder);
        stepFaceBar = findViewById(R.id.stepFaceBar);
        ringView = findViewById(R.id.ringView);
        tvStatus = findViewById(R.id.tvStatus);

        // Cắt khung camera thành hình oval
        previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        previewView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        previewView.setClipToOutline(true);

        findViewById(R.id.btnClose).setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            begin();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    private void begin() {
        startCamera();
        startScan();
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview);
                ivPlaceholder.setVisibility(View.GONE);
            } catch (Exception e) {
                // Máy không có camera trước: vẫn hiện hình người mẫu
                ivPlaceholder.setVisibility(View.VISIBLE);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void startScan() {
        scan = ValueAnimator.ofInt(0, 100);
        scan.setStartDelay(800);
        scan.setDuration(3500);
        scan.addUpdateListener(a -> {
            int p = (int) a.getAnimatedValue();
            ringView.setProgress(p / 100f);
            tvStatus.setText("Đang so khớp… " + p + "%");
        });
        scan.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (isFinishing()) return;
                tvStatus.setText("✓  Khớp với ảnh CCCD đã eKYC");
                stepFaceBar.setBackgroundTintList(Ui.tint(FaceVerifyActivity.this, R.color.success));
                tvStatus.postDelayed(() -> {
                    setResult(RESULT_OK);
                    finish();
                }, 700);
            }
        });
        scan.start();
    }

    private void askPermissionAgain() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Cần quyền camera")
                .setMessage(getIntent().getBooleanExtra(EXTRA_PASSWORD, false)
                        ? "Đổi mật khẩu cần xác thực khuôn mặt. Vui lòng cho phép Banking App dùng camera."
                        : "Giao dịch trên 10 triệu bắt buộc xác thực khuôn mặt. "
                        + "Vui lòng cho phép Banking App dùng camera.")
                .setNegativeButton("Huỷ", (d, w) -> finish())
                .setPositiveButton("Thử lại", (d, w) -> cameraPermission.launch(Manifest.permission.CAMERA))
                .setCancelable(false)
                .show();
    }

    @Override
    protected void onDestroy() {
        if (scan != null) {
            scan.removeAllListeners();
            scan.cancel();
        }
        super.onDestroy();
    }
}
