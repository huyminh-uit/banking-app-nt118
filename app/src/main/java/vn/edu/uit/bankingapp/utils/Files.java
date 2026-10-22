package vn.edu.uit.bankingapp.utils;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.util.Locale;

/** Đọc tên và dung lượng tệp người dùng chọn để tải lên. */
public final class Files {

    private Files() {}

    /** "sao-ke-T7-T9.pdf · 1,2 MB" */
    public static String describe(Context c, Uri uri) {
        String name = "tep-da-chon";
        long size = -1;
        try (Cursor cur = c.getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int n = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int s = cur.getColumnIndex(OpenableColumns.SIZE);
                if (n >= 0) name = cur.getString(n);
                if (s >= 0 && !cur.isNull(s)) size = cur.getLong(s);
            }
        } catch (Exception ignored) {
            // không đọc được thì dùng tên mặc định
        }
        if (size < 0) return name;
        String sz = size >= 1024 * 1024
                ? String.format(Locale.US, "%.1f MB", size / 1024f / 1024f).replace('.', ',')
                : Math.max(1, size / 1024) + " KB";
        return name + " · " + sz;
    }
}
