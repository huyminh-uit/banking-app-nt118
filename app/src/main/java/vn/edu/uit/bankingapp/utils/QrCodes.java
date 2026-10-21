package vn.edu.uit.bankingapp.utils;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.EnumMap;
import java.util.Map;

import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.model.TransferRequest;

/**
 * Tạo và đọc mã QR nhận tiền của app.
 * Nội dung dạng: bankingapp://pay?acc=1029384756&name=...&amount=45000&note=...
 * (Mã riêng của app, không phải VietQR thật nên không quét được bằng app ngân hàng khác.)
 */
public final class QrCodes {

    private static final String SCHEME = "bankingapp";
    private static final String HOST = "pay";

    private QrCodes() {}

    public static String payload(String accountDigits, String name, long amount, String note) {
        Uri.Builder b = new Uri.Builder().scheme(SCHEME).authority(HOST)
                .appendQueryParameter("acc", accountDigits)
                .appendQueryParameter("name", name);
        if (amount > 0) b.appendQueryParameter("amount", String.valueOf(amount));
        if (note != null && !note.isEmpty()) b.appendQueryParameter("note", note);
        return b.build().toString();
    }

    /** Đọc nội dung QR; không phải mã của app thì trả về null. */
    @Nullable
    public static TransferRequest parse(String raw) {
        Uri u = Uri.parse(raw);
        if (!SCHEME.equals(u.getScheme()) || !HOST.equals(u.getHost())) return null;

        TransferRequest r = new TransferRequest();
        r.bankCode = Banks.INTERNAL_CODE;
        r.accountNo = Ui.digits(u.getQueryParameter("acc"));
        if (r.accountNo.isEmpty()) return null;

        String name = u.getQueryParameter("name");
        r.receiverName = name == null ? "" : name;
        try {
            String amount = u.getQueryParameter("amount");
            r.amount = amount == null ? 0 : Long.parseLong(amount);
        } catch (NumberFormatException e) {
            r.amount = 0;
        }
        String note = u.getQueryParameter("note");
        r.note = note == null ? "" : note;
        return r;
    }

    /** Vẽ mã QR thành ảnh vuông size x size pixel. */
    @Nullable
    public static Bitmap bitmap(String text, int size, int darkColor) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.MARGIN, 1);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H); // chịu được logo đè giữa
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    pixels[y * size + x] = m.get(x, y) ? darkColor : Color.WHITE;
                }
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
        } catch (WriterException e) {
            return null;
        }
    }
}
