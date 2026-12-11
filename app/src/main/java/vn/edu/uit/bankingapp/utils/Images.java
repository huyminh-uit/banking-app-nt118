package vn.edu.uit.bankingapp.utils;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;

/**
 * Xử lý ảnh trước khi gửi lên server. Ảnh camera gốc thường 3–10 MB, gửi nguyên thì chậm và tốn dung lượng server,
 * nên luôn thu nhỏ + nén JPEG trước.
 * Có 3 hàm jpeg() cho 3 kiểu đầu vào: đường dẫn file (ảnh app tự chụp), Uri (ảnh chọn từ thư viện), Bitmap (khung
 * hình lấy từ camera).
 */
public final class Images {

    private static final MediaType JPEG = MediaType.parse("image/jpeg");

    private Images() {}

    /**
     * Ảnh từ file. Làm theo 2 bước để không tràn bộ nhớ với ảnh lớn:
     * 1. inJustDecodeBounds = true: chỉ đọc kích thước, chưa nạp điểm ảnh.
     * 2. Tính inSampleSize (1, 2, 4, 8...) để lúc nạp thật ảnh đã được giảm sẵn gần tới maxSide, rồi mới thu nhỏ
     * chính xác.
     * Ảnh chụp dọc thường được lưu nằm ngang kèm ghi chú EXIF "xoay 90 độ", nên phải xoay lại cho đúng chiều,
     * không thì server nhận ảnh nằm nghiêng và không tìm thấy khuôn mặt. Trả null nếu lỗi.
     */
    public static byte[] jpeg(String path, int maxSide) {
        if (path == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int side = Math.max(o.outWidth, o.outHeight);
        if (side <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (side / (o.inSampleSize * 2) >= maxSide) o.inSampleSize *= 2;
        Bitmap bmp = BitmapFactory.decodeFile(path, o);
        if (bmp == null) return null;
        bmp = rotate(bmp, path);
        return jpeg(bmp, maxSide);
    }

    /**
     * Ảnh chọn từ thư viện (content://...). Cách làm giống bản đọc từ file, nhưng Uri không có đường dẫn nên mỗi
     * lần cần đọc (lấy kích thước, nạp ảnh, đọc EXIF) phải mở lại luồng 1 lần.
     */
    public static byte[] jpeg(android.content.Context c, android.net.Uri uri, int maxSide) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (java.io.InputStream in = c.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int side = Math.max(o.outWidth, o.outHeight);
            if (side <= 0) return null;
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (side / (o.inSampleSize * 2) >= maxSide) o.inSampleSize *= 2;
            Bitmap bmp;
            try (java.io.InputStream in = c.getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, o);
            }
            if (bmp == null) return null;
            int deg = 0;
            try (java.io.InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    int ori = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                    deg = ori == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : ori == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                            : ori == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
                }
            } catch (Exception ignored) {
                // ảnh PNG không có EXIF
            }
            if (deg != 0) {
                Matrix m = new Matrix();
                m.postRotate(deg);
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            }
            return jpeg(bmp, maxSide);
        } catch (Exception e) {
            return null;
        }
    }

    /** Thu nhỏ Bitmap cho cạnh dài không quá maxSide rồi nén JPEG chất lượng 88. */
    public static byte[] jpeg(Bitmap bmp, int maxSide) {
        int side = Math.max(bmp.getWidth(), bmp.getHeight());
        if (side > maxSide) {
            float k = (float) maxSide / side;
            bmp = Bitmap.createScaledBitmap(bmp, Math.round(bmp.getWidth() * k), Math.round(bmp.getHeight() * k), true);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 88, out);
        return out.toByteArray();
    }

    /** Xoay ảnh theo ghi chú EXIF của file (90 / 180 / 270 độ). */
    private static Bitmap rotate(Bitmap bmp, String path) {
        try {
            int o = new ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int deg = o == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : o == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : o == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            if (deg == 0) return bmp;
            Matrix m = new Matrix();
            m.postRotate(deg);
            return Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        } catch (IOException e) {
            return bmp;
        }
    }

    /** Phần ảnh trong form multipart. */
    public static MultipartBody.Part part(String field, byte[] jpeg) {
        return MultipartBody.Part.createFormData(field, field + ".jpg", RequestBody.create(jpeg, JPEG));
    }

    /** 1 trường chữ trong form multipart. */
    public static RequestBody text(String value) {
        return RequestBody.create(value == null ? "" : value, MediaType.parse("text/plain"));
    }

    /** Ghi dữ liệu ảnh ra file, trả false nếu lỗi. */
    public static boolean save(byte[] data, File file) {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(data);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
