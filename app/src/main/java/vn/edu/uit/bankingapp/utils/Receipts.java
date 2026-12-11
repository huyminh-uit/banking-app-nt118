package vn.edu.uit.bankingapp.utils;

import android.app.Activity;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.View;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** Lưu biên lai giao dịch thành ảnh PNG trong thư viện ảnh (Pictures/BankingApp). */
public final class Receipts {

    private Receipts() {}

    /** Chụp lại view (ẩn tạm các view trong hide) rồi lưu ảnh. */
    public static void save(Activity a, View content, String fileName, View... hide) {
        int[] old = new int[hide.length];
        for (int i = 0; i < hide.length; i++) {
            old[i] = hide[i].getVisibility();
            hide[i].setVisibility(View.GONE);
        }
        // Đo lại sau khi ẩn rồi mới vẽ
        content.measure(View.MeasureSpec.makeMeasureSpec(content.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = content.getMeasuredHeight();
        content.layout(content.getLeft(), content.getTop(), content.getRight(), content.getTop() + h);

        Bitmap bmp = Bitmap.createBitmap(Math.max(1, content.getWidth()), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(Color.WHITE);
        content.draw(canvas);

        for (int i = 0; i < hide.length; i++) hide[i].setVisibility(old[i]);
        content.requestLayout();

        boolean ok = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? saveToGallery(a, bmp, fileName) : saveToAppFolder(a, bmp, fileName);
        Toast.makeText(a, ok ? "Đã lưu biên lai vào thư viện ảnh" : "Không lưu được biên lai",
                Toast.LENGTH_SHORT).show();
    }

    /**
     * Ghi ảnh vào thư viện ảnh qua MediaStore (Android 10 trở lên, không cần xin quyền bộ nhớ). Trả false nếu ghi
     * lỗi.
     */
    private static boolean saveToGallery(Activity a, Bitmap bmp, String fileName) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName + ".png");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/BankingApp");
        Uri uri = a.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) return false;
        try (OutputStream os = a.getContentResolver().openOutputStream(uri)) {
            return os != null && bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
        } catch (Exception e) {
            return false;
        }
    }

    /** Android 8, 9: lưu vào thư mục ảnh riêng của app (không cần xin quyền bộ nhớ). */
    private static boolean saveToAppFolder(Activity a, Bitmap bmp, String fileName) {
        File dir = a.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        if (dir == null) return false;
        try (OutputStream os = new FileOutputStream(new File(dir, fileName + ".png"))) {
            return bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
        } catch (Exception e) {
            return false;
        }
    }
}
