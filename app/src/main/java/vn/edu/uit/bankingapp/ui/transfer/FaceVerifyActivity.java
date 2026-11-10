package vn.edu.uit.bankingapp.ui.transfer;

import android.Manifest;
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
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.ui.FaceCheck;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 94: xác thực khuôn mặt cho giao dịch trên 10 triệu.
 * Dùng camera trước + ML Kit kiểm tra người thật (1 khuôn mặt, nhìn thẳng, chớp mắt) rồi mới cho qua.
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
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    private FaceCheck check;
    private ProcessCameraProvider provider;
    private final Runnable timeout = this::onTimeout;
    private static final long TIMEOUT_MS = 40_000;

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
                    + " VND đến " + req.receiverName + ". Đưa khuôn mặt vào khung, giữ yên rồi chớp mắt.");
        }

        if (getIntent().getBooleanExtra(EXTRA_PASSWORD, false)) {
            ((TextView) findViewById(R.id.tvStep1)).setText("Mật khẩu");
            ((TextView) findViewById(R.id.tvStep2)).setText("Mã OTP");
            ((TextView) findViewById(R.id.tvDesc)).setText("Đưa khuôn mặt vào khung, giữ yên rồi chớp mắt một lần");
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
        check = new FaceCheck(new FaceCheck.Listener() {
            @Override
            public void onStatus(String text, float progress) {
                tvStatus.setText(text);
                ringView.setProgress(progress);
            }

            @Override
            public void onPassed() {
                tvStatus.removeCallbacks(timeout);
                stepFaceBar.setBackgroundTintList(Ui.tint(FaceVerifyActivity.this, R.color.success));
                tvStatus.postDelayed(() -> {
                    if (isFinishing()) return;
                    setResult(RESULT_OK);
                    finish();
                }, 600);
            }
        });
        startCamera();
        tvStatus.postDelayed(timeout, TIMEOUT_MS);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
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
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis);
                ivPlaceholder.setVisibility(View.GONE);
            } catch (Exception e) {
                ivPlaceholder.setVisibility(View.VISIBLE);
                tvStatus.setText("Không mở được camera trước của máy");
            }
        }, ContextCompat.getMainExecutor(this));
    }

    /** Quá 40 giây chưa đạt: cho thử lại hoặc huỷ giao dịch. */
    private void onTimeout() {
        if (isFinishing()) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle("Chưa xác thực được khuôn mặt")
                .setMessage("Hãy ở nơi đủ sáng, bỏ kính râm / khẩu trang, nhìn thẳng vào camera và chớp mắt một lần.")
                .setNegativeButton("Huỷ", (d, w) -> {
                    setResult(RESULT_CANCELED);
                    finish();
                })
                .setPositiveButton("Thử lại", (d, w) -> tvStatus.postDelayed(timeout, TIMEOUT_MS))
                .setCancelable(false)
                .show();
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
        tvStatus.removeCallbacks(timeout);
        if (provider != null) provider.unbindAll();
        analyzer.shutdown();
        if (check != null) check.close();
        super.onDestroy();
    }
}
