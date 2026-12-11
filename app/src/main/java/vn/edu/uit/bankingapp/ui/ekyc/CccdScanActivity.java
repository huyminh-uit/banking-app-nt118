package vn.edu.uit.bankingapp.ui.ekyc;

import android.Manifest;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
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
import vn.edu.uit.bankingapp.data.model.CccdInfo;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 13: quét mã QR ở mặt trước CCCD gắn chip để tự điền thông tin, người dùng khỏi phải gõ tay 6 trường.
 * CameraX lấy hình từ camera sau, mỗi khung hình đưa cho ML Kit tìm mã QR. Đọc được thì CccdInfo.parse tách chuỗi
 * trong mã thành số CCCD, họ tên, ngày sinh... rồi chuyển sang màn xác nhận (màn 15).
 * Không quét được vẫn có 2 lối khác: chọn ảnh có sẵn trong máy, hoặc nhập tay.
 */
public class CccdScanActivity extends AppCompatActivity {

    private PreviewView previewView;
    private TextView tvHint;
    private Camera camera;
    private boolean torchOn = false;
    /**
     * Đã xử lý 1 mã rồi. Camera vẫn tiếp tục đưa khung hình tới nên phải có cờ này, không thì cùng 1 mã sẽ mở màn
     * xác nhận nhiều lần.
     */
    private boolean handled = false;
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    private final BarcodeScanner scanner = BarcodeScanning.getClient(
            new BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build());

    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera();
                else tvHint.setText("Chưa có quyền camera.\nBạn có thể chọn \"Ảnh có sẵn\" hoặc nhập tay.");
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickImage = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), this::scanImage);

    /**
     * Gắn các nút và xin quyền camera nếu chưa có. Màn nền tối nên đổi biểu tượng thanh trạng thái sang màu trắng.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_cccd_scan);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        previewView = findViewById(R.id.previewView);
        tvHint = findViewById(R.id.tvHint);

        findViewById(R.id.btnClose).setOnClickListener(v -> finish());
        findViewById(R.id.btnHelp).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("Mẹo quét QR trên CCCD")
                .setMessage("• Mã QR nằm ở góc trên bên phải mặt trước CCCD gắn chip\n"
                        + "• Đặt thẻ trên mặt phẳng, đủ sáng, không bị loá\n"
                        + "• Giữ máy cách thẻ khoảng 10–15 cm")
                .setPositiveButton("Đã hiểu", null)
                .show());
        findViewById(R.id.btnGallery).setOnClickListener(v -> pickImage.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));
        findViewById(R.id.btnFlash).setOnClickListener(v -> toggleTorch());
        findViewById(R.id.btnManual).setOnClickListener(v -> {
            CccdConfirmActivity.open(this, null);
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
     * Gắn camera sau vào Preview (hình người dùng thấy) và ImageAnalysis (đưa khung hình cho ML Kit).
     * Điểm dễ sai: mỗi khung hình (proxy) BẮT BUỘC phải close() sau khi xử lý xong, quên thì CameraX không gửi
     * khung tiếp theo và màn quét đứng hình. Vì ML Kit chạy bất đồng bộ nên close đặt trong addOnCompleteListener.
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
                tvHint.setText("Không mở được camera.\nHãy chọn \"Ảnh có sẵn\" hoặc nhập tay.");
            }
        }, ContextCompat.getMainExecutor(this));
    }

    /** Tìm mã QR trong 1 ảnh chọn từ thư viện (dùng khi camera hỏng hoặc đã chụp sẵn CCCD). */
    private void scanImage(Uri uri) {
        if (uri == null) return;
        try {
            scanner.process(InputImage.fromFilePath(this, uri)).addOnSuccessListener(list -> {
                if (list.isEmpty()) Toast.makeText(this, "Không tìm thấy mã QR trong ảnh", Toast.LENGTH_SHORT).show();
                else onBarcodes(list);
            });
        } catch (Exception e) {
            Toast.makeText(this, "Không đọc được ảnh", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * ML Kit trả về các mã tìm thấy trong khung hình. Lấy mã đầu tiên có nội dung: đúng định dạng CCCD thì sang
     * màn xác nhận, không đúng (quét nhầm QR khác) thì báo và cho quét lại.
     */
    private void onBarcodes(List<Barcode> list) {
        for (Barcode b : list) {
            if (b.getRawValue() == null || handled) continue;
            handled = true;
            CccdInfo info = CccdInfo.parse(b.getRawValue());
            if (info == null) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Không phải mã QR trên CCCD")
                        .setMessage("Hãy quét mã QR ở góc trên mặt trước thẻ CCCD gắn chip.")
                        .setPositiveButton("Quét lại", null)
                        .setOnDismissListener(d -> handled = false)
                        .show();
            } else {
                CccdConfirmActivity.open(this, info);
                finish();
            }
            return;
        }
    }

    /** Bật / tắt đèn flash để quét trong chỗ tối. */
    private void toggleTorch() {
        if (camera == null || !camera.getCameraInfo().hasFlashUnit()) {
            Toast.makeText(this, "Máy không có đèn flash", Toast.LENGTH_SHORT).show();
            return;
        }
        torchOn = !torchOn;
        camera.getCameraControl().enableTorch(torchOn);
        findViewById(R.id.flashCircle).setBackgroundTintList(torchOn
                ? Ui.tint(this, R.color.peach)
                : ColorStateList.valueOf(Color.parseColor("#33FFFFFF")));
    }

    /** Dừng luồng phân tích và giải phóng bộ quét của ML Kit. */
    @Override
    protected void onDestroy() {
        analyzer.shutdown();
        scanner.close();
        super.onDestroy();
    }
}
