package vn.edu.uit.bankingapp.ui.ekyc;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 14: chụp mặt trước hoặc mặt sau CCCD bằng CameraX. Dùng chung 1 màn cho cả 2 mặt, khác nhau ở tham số
 * backSide.
 * Ảnh lưu vào thư mục cache của app (cccd_front.jpg / cccd_back.jpg), trả ĐƯỜNG DẪN về cho màn xác nhận chứ không
 * trả ảnh, vì ảnh quá lớn để nhét vào Intent.
 */
public class CccdCaptureActivity extends AppCompatActivity {

    public static final String EXTRA_PATH = "path";
    private static final String EXTRA_BACK = "back";

    /** backSide = true: chụp mặt sau. */
    public static Intent intent(Context c, boolean backSide) {
        return new Intent(c, CccdCaptureActivity.class).putExtra(EXTRA_BACK, backSide);
    }

    private boolean backSide;
    private PreviewView previewView;
    private ImageCapture imageCapture;
    private Camera camera;
    private boolean torchOn = false;

    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera();
                else Toast.makeText(this, "Không có quyền camera, hãy chọn ảnh từ thư viện",
                        Toast.LENGTH_LONG).show();
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickImage = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), this::useGalleryImage);

    /** Gắn nút chụp, flash, chọn ảnh từ thư viện; xin quyền camera nếu chưa có. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_cccd_capture);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        backSide = getIntent().getBooleanExtra(EXTRA_BACK, false);
        ((TextView) findViewById(R.id.tvSide)).setText(backSide ? "Mặt sau CCCD" : "Mặt trước CCCD");
        previewView = findViewById(R.id.previewView);

        findViewById(R.id.btnClose).setOnClickListener(v -> finish());
        findViewById(R.id.btnShutter).setOnClickListener(v -> takePhoto());
        findViewById(R.id.btnFlash).setOnClickListener(v -> toggleTorch());
        findViewById(R.id.btnGallery).setOnClickListener(v -> pickImage.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    /** File lưu ảnh trong cache. Chụp lại thì ghi đè file cũ nên không bị đầy bộ nhớ. */
    private File outputFile() {
        return new File(getCacheDir(), "cccd_" + (backSide ? "back" : "front") + ".jpg");
    }

    /**
     * Gắn camera sau vào Preview và ImageCapture (chụp ảnh tĩnh). MINIMIZE_LATENCY: ưu tiên chụp nhanh, chất lượng
     * vừa đủ để đọc chữ trên thẻ.
     */
    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build();
                provider.unbindAll();
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture);
            } catch (Exception e) {
                Toast.makeText(this, "Không mở được camera, hãy chọn ảnh từ thư viện", Toast.LENGTH_LONG).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    /** Chụp và lưu thẳng ra file, xong thì trả đường dẫn về. */
    private void takePhoto() {
        if (imageCapture == null) {
            Toast.makeText(this, "Camera chưa sẵn sàng", Toast.LENGTH_SHORT).show();
            return;
        }
        File file = outputFile();
        imageCapture.takePicture(new ImageCapture.OutputFileOptions.Builder(file).build(),
                ContextCompat.getMainExecutor(this), new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(@NonNull ImageCapture.OutputFileResults results) {
                        done(file);
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException e) {
                        Toast.makeText(CccdCaptureActivity.this, "Chụp không thành công, thử lại",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    /** Ảnh chọn từ thư viện: chép vào bộ nhớ đệm của app rồi trả về. */
    private void useGalleryImage(Uri uri) {
        if (uri == null) return;
        File file = outputFile();
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(file)) {
            if (in == null) throw new Exception();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            done(file);
        } catch (Exception e) {
            Toast.makeText(this, "Không đọc được ảnh", Toast.LENGTH_SHORT).show();
        }
    }

    /** Trả đường dẫn ảnh cho màn gọi rồi đóng. */
    private void done(File file) {
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_PATH, file.getAbsolutePath()));
        finish();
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
                : ColorStateList.valueOf(Color.parseColor("#33FFFFFF")));
    }
}
