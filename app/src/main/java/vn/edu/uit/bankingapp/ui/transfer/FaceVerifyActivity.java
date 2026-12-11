package vn.edu.uit.bankingapp.ui.transfer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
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

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.ui.FaceCheck;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Images;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 94: quét khuôn mặt. Một màn dùng cho 3 việc, phân biệt bằng extra lúc mở:
 * - intent(req): chuyển tiền trên 10 triệu → trả về faceToken;
 * - intentPassword(): bước cuối khi đổi mật khẩu → trả về faceToken (hoặc chỉ RESULT_OK nếu tài khoản chưa eKYC);
 * - intentSelfie(): chụp ảnh chân dung cho hồ sơ eKYC → trả về đường dẫn file ảnh, không gọi server.
 * Việc kiểm tra gồm 2 lớp. Lớp 1 chạy trên máy (FaceCheck + ML Kit): phải có đúng 1 khuôn mặt, nhìn thẳng, giữ yên
 * và chớp mắt, để chặn việc giơ ảnh chụp trước camera. Lớp 2 ở server: ảnh vừa chụp được so với ảnh chân dung lúc
 * eKYC, khớp mới cấp faceToken. App không tự quyết định "khớp hay không".
 */
public class FaceVerifyActivity extends AppCompatActivity {

    private static final String EXTRA_REQ = "req";
    private static final String EXTRA_PASSWORD = "password";
    private static final String EXTRA_SELFIE = "selfie";
    private static final String EXTRA_TOKEN = "faceToken";
    public static final String EXTRA_PATH = "path";

    /** Mở để xác thực cho 1 lệnh chuyển tiền (req chỉ dùng để hiện số tiền và người nhận lên màn hình). */
    public static Intent intent(Context c, TransferRequest req) {
        return new Intent(c, FaceVerifyActivity.class).putExtra(EXTRA_REQ, req);
    }

    /** Màn 56: bước cuối của đổi mật khẩu (Mật khẩu → Mã OTP → Khuôn mặt). */
    public static Intent intentPassword(Context c) {
        return new Intent(c, FaceVerifyActivity.class).putExtra(EXTRA_PASSWORD, true);
    }

    /** eKYC: chụp ảnh chân dung (sau khi kiểm tra người thật) rồi trả đường dẫn ảnh, không gửi server. */
    public static Intent intentSelfie(Context c) {
        return new Intent(c, FaceVerifyActivity.class).putExtra(EXTRA_SELFIE, true);
    }

    /** faceToken server cấp sau khi khuôn mặt khớp (dùng 1 lần, hạn 5 phút). */
    public static String faceToken(Intent data) {
        return data == null ? null : data.getStringExtra(EXTRA_TOKEN);
    }

    private PreviewView previewView;
    private View ivPlaceholder, stepFaceBar;
    private FaceRingView ringView;
    private TextView tvStatus;
    /** Luồng riêng để phân tích từng khung hình, không làm giật giao diện. */
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    private FaceCheck check;
    private ProcessCameraProvider provider;
    private final Runnable timeout = this::onTimeout;
    private static final long TIMEOUT_MS = 40_000;

    /** Kết quả xin quyền camera: cho thì bắt đầu, từ chối thì giải thích vì sao cần và cho xin lại. */
    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) begin();
                else askPermissionAgain();
            });

    /**
     * Đổi chữ hướng dẫn theo việc đang làm (chuyển tiền / đổi mật khẩu / eKYC), cắt khung camera thành hình oval
     * rồi xin quyền camera nếu chưa có.
     */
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
        if (getIntent().getBooleanExtra(EXTRA_SELFIE, false)) {
            ((TextView) findViewById(R.id.tvStep1)).setText("Chụp CCCD");
            ((TextView) findViewById(R.id.tvStep2)).setText("Thông tin");
            ((TextView) findViewById(R.id.tvDesc)).setText("Chụp ảnh chân dung để đối chiếu với ảnh trên CCCD. "
                    + "Đưa khuôn mặt vào khung, giữ yên rồi chớp mắt.");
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

    /**
     * Bắt đầu quét. FaceCheck báo tiến độ qua onStatus (chữ hướng dẫn + vòng tròn tiến độ) và gọi onPassed khi đã
     * qua đủ các bước nhìn thẳng, giữ yên, chớp mắt. Đặt luôn hẹn giờ 40 giây.
     */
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
                // Đợi mắt mở lại sau cái chớp rồi mới chụp
                tvStatus.postDelayed(() -> {
                    if (!isFinishing()) capture();
                }, 600);
            }
        });
        startCamera();
        tvStatus.postDelayed(timeout, TIMEOUT_MS);
    }

    /**
     * Mở camera trước với 2 đầu ra: Preview để người dùng thấy mặt mình và ImageAnalysis đưa khung hình cho
     * FaceCheck. KEEP_ONLY_LATEST: máy xử lý không kịp thì bỏ khung cũ, luôn phân tích khung mới nhất.
     */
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

    /**
     * Chụp ngay khung hình đang hiển thị (không chụp ảnh riêng để khỏi lệch với lúc vừa kiểm tra người thật), thu
     * nhỏ còn cạnh dài 720px rồi:
     * - eKYC: lưu vào thư mục cache và trả đường dẫn cho màn gọi;
     * - còn lại: gửi POST /face/verify, khớp thì trả faceToken cho màn gọi.
     */
    private void capture() {
        Bitmap frame = previewView.getBitmap();
        if (provider != null) provider.unbindAll();
        if (frame == null) {
            failed("Không chụp được ảnh từ camera, vui lòng thử lại.");
            return;
        }
        byte[] jpeg = Images.jpeg(frame, 720);
        if (getIntent().getBooleanExtra(EXTRA_SELFIE, false)) {
            File file = new File(getCacheDir(), "ekyc_selfie.jpg");
            if (!Images.save(jpeg, file)) {
                failed("Không lưu được ảnh, vui lòng thử lại.");
                return;
            }
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_PATH, file.getAbsolutePath()));
            finish();
            return;
        }
        tvStatus.setText("Đang đối chiếu khuôn mặt…");
        boolean password = getIntent().getBooleanExtra(EXTRA_PASSWORD, false);
        Api.call(this, Api.get().verifyFace(Images.part("image", jpeg)), r -> {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_TOKEN, r.faceToken));
            finish();
        }, e -> {
            if (password && e.is("EKYC_REQUIRED")) {
                // Chưa có khuôn mặt mẫu (chưa xác thực CCCD): đổi mật khẩu chỉ cần kiểm tra người thật
                setResult(RESULT_OK);
                finish();
            } else {
                failed(e.message);
            }
        });
    }

    /**
     * Không khớp hoặc lỗi chụp: cho thử lại (tạo lại cả màn để camera và FaceCheck bắt đầu từ đầu) hoặc huỷ.
     */
    private void failed(String message) {
        stepFaceBar.setBackgroundTintList(Ui.tint(this, R.color.danger));
        tvStatus.setText(message);
        new MaterialAlertDialogBuilder(this)
                .setTitle("Xác thực khuôn mặt không thành công")
                .setMessage(message)
                .setNegativeButton("Huỷ", (d, w) -> {
                    setResult(RESULT_CANCELED);
                    finish();
                })
                .setPositiveButton("Thử lại", (d, w) -> recreate())
                .setCancelable(false)
                .show();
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

    /** Người dùng từ chối quyền camera. */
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

    /** Tắt hẹn giờ, nhả camera, dừng luồng phân tích và đóng bộ nhận diện của ML Kit để không rò bộ nhớ. */
    @Override
    protected void onDestroy() {
        tvStatus.removeCallbacks(timeout);
        if (provider != null) provider.unbindAll();
        analyzer.shutdown();
        if (check != null) check.close();
        super.onDestroy();
    }
}
