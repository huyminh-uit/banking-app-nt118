package vn.edu.uit.bankingapp.utils;

import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;

/**
 * 1 dòng giấy tờ trong hồ sơ vay / hồ sơ thẻ tín dụng (sao kê lương, hợp đồng lao động, giấy phép kinh doanh...).
 * Luồng: bấm vào dòng → chọn file PDF hoặc ảnh trên máy → app tải file lên server ngay (POST /documents) → server
 * trả về mã giấy tờ → lúc nộp hồ sơ chỉ gửi kèm các mã này (documentIds). Nhân viên thẩm định mở xem file trên web
 * nội bộ.
 * Tách việc tải file khỏi việc nộp hồ sơ để file nặng được tải trước từng cái một, lúc bấm Nộp hồ sơ thì nhanh và
 * không bị mất hết nếu 1 file lỗi.
 * Lớp này không tự mở trình chọn file được vì ActivityResultLauncher phải đăng ký trong Activity. Nên màn hình giữ
 * launcher, truyền vào đây hàm pick để mở, chọn xong thì màn hình gọi lại onPicked(uri).
 */
public final class DocUpload {

    /** Loại file được nhận khi mở trình chọn file. */
    public static final String[] MIME_TYPES = {"application/pdf", "image/jpeg", "image/png"};
    private static final int MAX_BYTES = 5 * 1024 * 1024;

    private final AppCompatActivity activity;
    private final View row;
    private final String kind, hint;
    private final boolean required;
    private final Runnable pick;
    private Dto.Document doc;
    private boolean uploading;

    /**
     * @param kind     loại giấy tờ phía máy chủ: salary | contract | business_license | lease
     * @param required true: bắt buộc có mới nộp được hồ sơ
     * @param pick     mở trình chọn file (màn hình giữ ActivityResultLauncher rồi gọi lại onPicked)
     */
    public DocUpload(AppCompatActivity activity, LinearLayout parent, String kind, String title, boolean required, Runnable pick) {
        this.activity = activity;
        this.kind = kind;
        this.required = required;
        this.pick = pick;
        this.hint = required ? "Bắt buộc · PDF hoặc ảnh, tối đa 5 MB" : "Không bắt buộc";
        this.row = Docs.add(parent, title, hint, false, this::onTap);
    }

    /** Giấy tờ này có bắt buộc không. */
    public boolean isRequired() {
        return required;
    }

    /** Đang tải lên dở. Màn hình kiểm tra cái này để chưa cho bấm Nộp hồ sơ. */
    public boolean isUploading() {
        return uploading;
    }

    /** Mã giấy tờ đã tải lên, null nếu chưa có. */
    public Long id() {
        return doc == null ? null : doc.id;
    }

    /** Bấm vào dòng: chưa có file thì mở chọn file, có rồi thì hỏi có muốn thay không. */
    private void onTap() {
        if (uploading) return;
        if (doc == null) {
            pick.run();
            return;
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(doc.name)
                .setMessage("File đã được tải lên. Bạn muốn thay bằng file khác?")
                .setNegativeButton("Giữ nguyên", null)
                .setPositiveButton("Chọn file khác", (d, w) -> pick.run())
                .show();
    }

    /**
     * Màn hình gọi khi người dùng đã chọn xong file.
     * Đọc và nén file chạy ở luồng phụ (new Thread) vì ảnh chụp có thể nặng cả chục MB, làm ở luồng giao diện sẽ
     * đứng màn hình. Xong thì quay về luồng giao diện (runOnUiThread) để gọi API và cập nhật dòng chữ.
     * Ảnh được thu nhỏ còn cạnh dài 1600px và đổi sang JPEG; PDF giữ nguyên. Quá 5 MB thì từ chối ngay trên máy,
     * server cũng kiểm tra lại giới hạn này và kiểm tra nội dung file có đúng là PDF / ảnh không.
     */
    public void onPicked(Uri uri) {
        if (uri == null || uploading) return;
        uploading = true;
        setSub("Đang tải lên…", R.color.text_muted);
        new Thread(() -> {
            String name = nameOf(uri);
            String mime = activity.getContentResolver().getType(uri);
            byte[] data = null;
            String error = null;
            try {
                if (mime != null && mime.startsWith("image/")) {
                    // ảnh chụp từ điện thoại thường rất nặng: thu nhỏ còn cạnh dài 1600px rồi nén JPEG
                    data = Images.jpeg(activity, uri, 1600);
                    mime = "image/jpeg";
                    if (!name.toLowerCase(java.util.Locale.ROOT).matches(".*\\.jpe?g$")) name = name.replaceAll("\\.[A-Za-z0-9]+$", "") + ".jpg";
                } else {
                    data = read(uri);
                    if (mime == null) mime = "application/pdf";
                }
                if (data == null || data.length == 0) error = "Không đọc được file đã chọn";
                else if (data.length > MAX_BYTES) error = "File lớn hơn 5 MB, vui lòng chọn file nhỏ hơn";
            } catch (Exception e) {
                error = "Không đọc được file đã chọn";
            }
            final byte[] bytes = data;
            final String fileName = name, type = mime, problem = error;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (problem != null) {
                    fail(problem);
                    return;
                }
                MultipartBody.Part part = MultipartBody.Part.createFormData("file", fileName,
                        RequestBody.create(bytes, MediaType.parse(type)));
                Dto.Document old = doc;
                Api.call(activity, Api.get().uploadDocument(Images.text(kind), part), d -> {
                    uploading = false;
                    doc = d;
                    // thay file: xoá bản cũ trên máy chủ (chưa nộp kèm hồ sơ nào nên xoá được)
                    if (old != null) Api.fire(Api.get().deleteDocument(old.id));
                    Docs.markDone(row, d.name + " · " + sizeText(d.size) + " · đã tải lên");
                    row.setClickable(true);
                    row.setOnClickListener(v -> onTap());
                }, e -> fail(e.message));
            });
        }).start();
    }

    /**
     * Tải lỗi: trả dòng chữ về trạng thái trước đó (chưa có file, hoặc vẫn là file cũ đã tải) và báo lý do.
     */
    private void fail(String message) {
        uploading = false;
        if (doc == null) setSub(hint, R.color.text_muted);
        else setSub(doc.name + " · " + sizeText(doc.size) + " · đã tải lên", R.color.success);
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    /** Đổi dòng chữ nhỏ dưới tên giấy tờ. */
    private void setSub(String text, int color) {
        TextView tv = row.findViewById(R.id.tvSub);
        tv.setText(text);
        tv.setTextColor(Ui.color(activity, color));
    }

    /**
     * Đọc toàn bộ file vào mảng byte. File do trình chọn file trả về là content:// Uri chứ không phải đường dẫn,
     * nên phải đọc qua ContentResolver.
     */
    private byte[] read(Uri uri) throws Exception {
        try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) break;   // quá cỡ: dừng đọc, bên ngoài sẽ báo lỗi
            }
            return out.toByteArray();
        }
    }

    /** Hỏi tên file gốc ("sao-ke-thang-11.pdf") để hiện lên dòng giấy tờ và gửi cho server. */
    private String nameOf(Uri uri) {
        try (Cursor cur = activity.getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0 && cur.getString(i) != null) return cur.getString(i);
            }
        } catch (Exception ignored) {
            // không đọc được tên thì dùng tên mặc định
        }
        return "giay-to";
    }

    /** Dung lượng dễ đọc: "350 KB", "1,2 MB". */
    private static String sizeText(long size) {
        return size >= 1024 * 1024
                ? String.format(java.util.Locale.US, "%.1f MB", size / 1024f / 1024f).replace('.', ',')
                : Math.max(1, size / 1024) + " KB";
    }

    /** Kiểm tra trước khi sang bước tiếp: còn file đang tải hoặc thiếu giấy tờ bắt buộc thì báo và trả về false. */
    public static boolean ready(AppCompatActivity a, DocUpload... docs) {
        for (DocUpload d : docs) {
            if (d.uploading) {
                Toast.makeText(a, "File đang được tải lên, vui lòng chờ trong giây lát", Toast.LENGTH_LONG).show();
                return false;
            }
        }
        for (DocUpload d : docs) {
            if (d.required && d.doc == null) {
                TextView title = d.row.findViewById(R.id.tvTitle);
                Toast.makeText(a, "Vui lòng tải lên: " + title.getText(), Toast.LENGTH_LONG).show();
                d.setSub("Chưa có file · chạm để tải lên", R.color.danger);
                return false;
            }
        }
        return true;
    }

    /** Danh sách mã giấy tờ đã tải lên để gửi kèm hồ sơ. */
    public static java.util.ArrayList<Long> ids(DocUpload... docs) {
        java.util.ArrayList<Long> ids = new java.util.ArrayList<>();
        for (DocUpload d : docs) {
            if (d.doc != null) ids.add(d.doc.id);
        }
        return ids;
    }
}
