package vn.edu.uit.bankingapp.data;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.ApiError;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Liên kết ví điện tử (màn 84–90). Chỉ hiện chữ cái đầu trên ô màu, không dùng logo thật.
 * Liên kết, hạn mức, giao dịch qua ví lưu trên server (API /wallets).
 */
public final class Wallets {

    /** Một ví hỗ trợ liên kết. */
    public static class Wallet {
        public final String key, name, letters;
        public final int color;

        /** letters là chữ hiện trên ô màu thay cho logo. */
        Wallet(String key, String name, String letters, int color) {
            this.key = key;
            this.name = name;
            this.letters = letters;
            this.color = color;
        }
    }

    public static final Wallet[] ALL = {
            new Wallet("momo", "Ví MoMo", "M", 0xFFE0409E),
            new Wallet("zalopay", "ZaloPay", "Z", 0xFF2E86F5),
            new Wallet("vnpay", "Ví VNPAY", "VN", 0xFFC2557A),
            new Wallet("shopeepay", "ShopeePay", "S", 0xFFEE7A97),
            new Wallet("cake", "Cake", "C", 0xFFE64DB4),
            new Wallet("viettel", "Viettel Money", "VT", 0xFF129C97)
    };

    /** Các mức hạn mức thanh toán qua ví mỗi ngày. */
    public static final long[] LIMITS = {2_000_000L, 5_000_000L, 10_000_000L, 20_000_000L};

    /** Giao dịch qua ví (nạp tiền vào ví / rút tiền từ ví về), lấy từ sổ giao dịch trên server. */
    public static class Tx implements java.io.Serializable {
        public final String walletKey, merchant, shortMerchant, time, day, content, code;
        public final long amount, balanceAfter;
        public final boolean in;

        /**
         * Chuyển 1 dòng trong sổ giao dịch của server thành dạng dễ hiển thị. Tiền vào tài khoản = rút từ ví về;
         * tiền ra = nạp vào ví. Mã ví nằm ở trường counterpartyBank.
         */
        Tx(Transaction t) {
            walletKey = t.counterpartyBank == null ? "" : t.counterpartyBank;
            in = t.isIn();
            merchant = in ? "Rút tiền từ ví về tài khoản" : "Nạp tiền từ tài khoản vào ví";
            shortMerchant = in ? "Rút về tài khoản" : "Nạp tiền vào ví";
            java.time.ZonedDateTime z = t.time();
            time = String.format(Ui.VI, "%02d:%02d", z.getHour(), z.getMinute());
            day = String.format(Ui.VI, "%02d/%02d/%04d", z.getDayOfMonth(), z.getMonthValue(), z.getYear());
            content = t.note;
            code = t.code;
            amount = t.amount;
            balanceAfter = t.balanceAfter;
        }
    }

    /** Kết quả thao tác gọi server: ok = thành công (lỗi thì đã hiện Toast). */
    public interface Result {
        void done(boolean ok);
    }

    // Dữ liệu lấy từ GET /wallets
    private static final Map<String, Dto.WalletLink> LINKS = new LinkedHashMap<>();
    private static final List<Tx> HISTORY = new ArrayList<>();

    private Wallets() {}

    /** Tìm ví theo key, key lạ thì trả ví đầu tiên để không bị null. */
    public static Wallet get(String key) {
        for (Wallet w : ALL) if (w.key.equals(key)) return w;
        return ALL[0];
    }

    /** Tải lại ví đã liên kết + giao dịch qua ví từ server. */
    public static void refresh(Activity a, Runnable done) {
        Api.call(a, Api.get().wallets(), r -> {
            LINKS.clear();
            if (r.links != null) for (Dto.WalletLink l : r.links) LINKS.put(l.wallet, l);
            HISTORY.clear();
            if (r.transactions != null) for (Transaction t : r.transactions) HISTORY.add(new Tx(t));
            done.run();
        }, e -> {
            Toast.makeText(a, e.message, Toast.LENGTH_SHORT).show();
            done.run();
        });
    }

    /** Ví này đã liên kết chưa. */
    public static boolean isLinked(Context c, String key) {
        return LINKS.containsKey(key);
    }

    /** Ngày liên kết dd/MM/yyyy. */
    public static String since(Context c, String key) {
        Dto.WalletLink l = LINKS.get(key);
        if (l == null || l.linkedAt == null) return "";
        try {
            java.time.ZonedDateTime z = java.time.Instant.parse(l.linkedAt).atZone(Transaction.VN);
            return String.format(Ui.VI, "%02d/%02d/%04d", z.getDayOfMonth(), z.getMonthValue(), z.getYear());
        } catch (Exception e) {
            return "";
        }
    }

    /** Hạn mức ngày của ví. Chưa liên kết thì trả mức mặc định 5 triệu để hiện sẵn ở màn liên kết. */
    public static long limit(Context c, String key) {
        Dto.WalletLink l = LINKS.get(key);
        return l == null ? LIMITS[1] : l.dailyLimit;
    }

    /** Cho phép ví trừ tiền (tắt = tạm khoá). */
    public static boolean isEnabled(Context c, String key) {
        Dto.WalletLink l = LINKS.get(key);
        return l != null && l.enabled;
    }

    /** Các ví đã liên kết, theo thứ tự trong ALL. */
    public static List<Wallet> linked(Context c) {
        List<Wallet> list = new ArrayList<>();
        for (Wallet w : ALL) if (LINKS.containsKey(w.key)) list.add(w);
        return list;
    }

    /** Giao dịch qua các ví, mới nhất trước. */
    public static List<Tx> transactions(Context c) {
        return new ArrayList<>(HISTORY);
    }

    /**
     * Tổng tiền đã nạp vào ví trong một ngày (dd/MM/yyyy), tự cộng từ lịch sử đang giữ trên máy. Chỉ dùng để hiện
     * ở màn lịch sử; muốn biết hôm nay còn hạn mức bao nhiêu thì dùng usedToday (số server tính).
     */
    public static long usedOn(String walletKey, String day) {
        long sum = 0;
        for (Tx t : HISTORY) if (!t.in && t.walletKey.equals(walletKey) && t.day.equals(day)) sum += t.amount;
        return sum;
    }

    /** Số tiền đã nạp vào ví hôm nay do server tính. Đây là con số server dùng khi chặn vượt hạn mức. */
    public static long usedToday(String walletKey) {
        Dto.WalletLink l = LINKS.get(walletKey);
        return l == null ? 0 : l.usedToday;
    }

    /** Lỗi chung: hiện Toast và báo false cho màn gọi. */
    private static void fail(Activity a, ApiError e, Result r) {
        Toast.makeText(a, e.message, Toast.LENGTH_LONG).show();
        r.done(false);
    }

    /** Liên kết ví (xác thực bằng OTP email: verifyToken purpose "confirm"). */
    public static void link(Activity a, String key, long limit, String verifyToken, Result r) {
        Dto.LinkWalletReq body = new Dto.LinkWalletReq(key, limit, null);
        body.verifyToken = verifyToken;
        Api.call(a, Api.get().linkWallet(body), res -> {
            LINKS.put(key, res.link);
            r.done(true);
        }, e -> fail(a, e, r));
    }

    /**
     * Đổi hạn mức ngày của ví (PATCH /wallets/{ví}, gửi dailyLimit kèm pinToken). Server không nhận đổi hạn mức nếu
     * thiếu pinToken, nên nơi gọi phải cho nhập PIN (PinSheet) trước rồi truyền token vào đây.
     */
    public static void setLimit(Activity a, String key, long value, String pinToken, Result r) {
        Dto.WalletUpdateReq body = new Dto.WalletUpdateReq();
        body.dailyLimit = value;
        body.pinToken = pinToken;
        Api.call(a, Api.get().updateWallet(key, body), res -> {
            LINKS.put(key, res.link);
            r.done(true);
        }, e -> fail(a, e, r));
    }

    /** Tạm khoá / mở lại việc trừ tiền qua ví, không cần huỷ liên kết. */
    public static void setEnabled(Activity a, String key, boolean value, Result r) {
        Dto.WalletUpdateReq body = new Dto.WalletUpdateReq();
        body.enabled = value;
        Api.call(a, Api.get().updateWallet(key, body), res -> {
            LINKS.put(key, res.link);
            r.done(true);
        }, e -> fail(a, e, r));
    }

    /** Huỷ liên kết ví. */
    public static void unlink(Activity a, String key, Result r) {
        Api.call(a, Api.get().unlinkWallet(key), res -> {
            LINKS.remove(key);
            r.done(true);
        }, e -> fail(a, e, r));
    }

    /**
     * Nạp tiền vào ví (topup = true) hoặc rút tiền từ ví về tài khoản. Cần pinToken. Xong thì cập nhật luôn 3 thứ
     * trên máy cho khớp server mà không phải tải lại: số dư, lịch sử qua ví, số đã dùng hôm nay.
     */
    public static void move(Activity a, String key, boolean topup, long amount, String pinToken, Api.Ok<Dto.TxResult> ok, Api.Fail fail) {
        Dto.AmountPinReq body = new Dto.AmountPinReq(amount, pinToken);
        Api.call(a, topup ? Api.get().walletTopup(key, body) : Api.get().walletWithdraw(key, body), res -> {
            AccountStore.setBalance(res.balance);
            HISTORY.add(0, new Tx(res.transaction));
            Dto.WalletLink l = LINKS.get(key);
            if (l != null && topup) l.usedToday += amount;
            ok.run(res);
        }, fail);
    }

    /** Xoá dữ liệu khi đăng xuất. */
    public static void clear() {
        LINKS.clear();
        HISTORY.clear();
    }
}
