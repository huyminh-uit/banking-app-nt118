package vn.edu.uit.bankingapp.ui.qr;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.Image;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.api.TokenStore;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.QrCodes;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 27: quét mã QR chuyển tiền. Phần camera làm giống hệt màn quét CCCD (CameraX đưa khung hình cho ML Kit),
 * khác ở chỗ xử lý nội dung mã: ở đây đọc mã VietQR thành thông tin chuyển khoản rồi mở màn Chuyển tiền đã điền
 * sẵn.
 * Màn này mở được cả khi chưa đăng nhập (có lối tắt ở màn Đăng nhập), lúc đó chỉ báo mã hợp lệ và nhắc đăng nhập.
 */
public class ScanQrActivity extends AppCompatActivity {


    private PreviewView previewView;
    private TextView tvHint;
    private Camera camera;
    private boolean torchOn = false;
    private boolean handled = false;   // đã bắt được mã thì ngừng xử lý khung hình
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    private final BarcodeScanner scanner = BarcodeScanning.getClient(
            new BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build());

    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera();
                else tvHint.setText("Chưa có quyền camera.\nBạn vẫn có thể chọn \"Ảnh có sẵn\" để quét.");
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickImage = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), this::scanImage);

    /** Gắn các nút (mẹo quét, ảnh có sẵn, flash, mã QR của tôi) và xin quyền camera nếu chưa có. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_scan_qr);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        previewView = findViewById(R.id.previewView);
        tvHint = findViewById(R.id.tvHint);

        findViewById(R.id.btnClose).setOnClickListener(v -> finish());
        findViewById(R.id.btnHelp).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("Mẹo quét mã")
                .setMessage("• Giữ máy cách mã khoảng 15–25 cm\n"
                        + "• Đặt cả mã QR nằm gọn trong khung\n"
                        + "• Chỗ tối thì bật đèn flash\n"
                        + "• Có ảnh chụp mã QR thì chọn \"Ảnh có sẵn\"")
                .setPositiveButton("Đã hiểu", null)
                .show());
        findViewById(R.id.btnGallery).setOnClickListener(v -> pickImage.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));
        findViewById(R.id.btnFlash).setOnClickListener(v -> toggleTorch());
        findViewById(R.id.btnMyQr).setOnClickListener(v -> {
            startActivity(new Intent(this, MyQrActivity.class));
            finish();
        });

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    /**
     * Gắn camera sau vào Preview và ImageAnalysis. Mỗi khung hình phải close() sau khi ML Kit xử lý xong (trong
     * addOnCompleteListener), quên là camera đứng hình. Đã bắt được mã (handled) thì bỏ qua các khung sau.
     */
    @OptIn(markerClass = ExperimentalGetImage.class)
    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(analyzer, proxy -> {
                    Image media = proxy.getImage();
                    if (media == null || handled) {
                        proxy.close();
                        return;
                    }
                    InputImage img = InputImage.fromMediaImage(media, proxy.getImageInfo().getRotationDegrees());
                    scanner.process(img)
                            .addOnSuccessListener(this::onBarcodes)
                            .addOnCompleteListener(t -> proxy.close());
                });

                provider.unbindAll();
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);
            } catch (Exception e) {
                tvHint.setText("Không mở được camera.\nHãy chọn \"Ảnh có sẵn\" để quét.");
            }
        }, ContextCompat.getMainExecutor(this));
    }

    /** Quét mã trong ảnh người dùng chọn từ thư viện. */
    private void scanImage(Uri uri) {
        if (uri == null) return;
        try {
            InputImage img = InputImage.fromFilePath(this, uri);
            scanner.process(img).addOnSuccessListener(list -> {
                if (list.isEmpty()) {
                    Toast.makeText(this, "Không tìm thấy mã QR trong ảnh", Toast.LENGTH_SHORT).show();
                } else {
                    onBarcodes(list);
                }
            });
        } catch (Exception e) {
            Toast.makeText(this, "Không đọc được ảnh", Toast.LENGTH_SHORT).show();
        }
    }

    /** Lấy mã đầu tiên có nội dung trong các mã ML Kit tìm thấy. */
    private void onBarcodes(List<Barcode> list) {
        for (Barcode b : list) {
            if (b.getRawValue() != null) {
                onCode(b.getRawValue());
                return;
            }
        }
    }

    /**
     * Xử lý nội dung mã vừa quét. QrCodes.parse lo việc kiểm tra CRC và tách thông tin; ở đây chỉ xét 3 trường hợp
     * phải dừng: không phải mã chuyển khoản, chưa đăng nhập, hoặc quét trúng mã của chính mình.
     * Tên người nhận ghi trong mã QR không được tin dùng: màn Chuyển tiền sẽ tra lại tên từ server theo số tài
     * khoản.
     */
    private void onCode(String raw) {
        if (handled) return;
        handled = true;

        TransferRequest req = QrCodes.parse(raw);
        if (req == null) {
            showError("Mã QR không được hỗ trợ",
                    "Đây không phải mã VietQR chuyển khoản, hoặc ngân hàng của mã chưa hỗ trợ chuyển nhanh trên Banking App.\n\nNội dung mã: "
                            + (raw.length() > 80 ? raw.substring(0, 80) + "…" : raw));
            return;
        }
        if (!TokenStore.hasSession()) {
            showError("Đăng nhập để chuyển tiền", "Mã QR hợp lệ (tài khoản " + req.accountNo
                    + "). Hãy đăng nhập rồi quét lại để chuyển tiền.");
            return;
        }
        if (Banks.INTERNAL_CODE.equals(req.bankCode) && req.accountNo.equals(AccountStore.accountNo())) {
            showError("Đây là mã QR của bạn", "Hãy quét mã QR của người bạn muốn chuyển tiền.");
            return;
        }

        // Tên người nhận sẽ được tra lại từ backend ở màn Chuyển tiền
        TransferActivity.open(this, req);
        finish();
    }

    /** Báo lỗi, đóng hộp thoại thì bỏ cờ handled để quét tiếp được. */
    private void showError(String title, String message) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Quét lại", null)
                .setOnDismissListener(d -> handled = false)
                .show();
    }

    /** Bật / tắt đèn flash. */
    private void toggleTorch() {
        if (camera == null || !camera.getCameraInfo().hasFlashUnit()) {
            Toast.makeText(this, "Máy không có đèn flash", Toast.LENGTH_SHORT).show();
            return;
        }
        torchOn = !torchOn;
        camera.getCameraControl().enableTorch(torchOn);
        findViewById(R.id.flashCircle).setBackgroundTintList(torchOn
                ? Ui.tint(this, R.color.peach)
                : android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#33FFFFFF")));
    }

    /** Dừng luồng phân tích và giải phóng bộ quét. */
    @Override
    protected void onDestroy() {
        analyzer.shutdown();
        scanner.close();
        super.onDestroy();
    }
}
