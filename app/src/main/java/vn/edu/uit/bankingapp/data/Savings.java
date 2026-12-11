package vn.edu.uit.bankingapp.data;

import android.content.Context;

import androidx.annotation.Nullable;

import java.io.Serializable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import vn.edu.uit.bankingapp.data.api.Dto;

/**
 * Sổ tiết kiệm của người dùng. Danh sách lấy từ API /savings rồi giữ lại để các màn dùng chung.
 * Mọi con số về lãi (lãi cả kỳ, tất toán hôm nay nhận bao nhiêu, đã trả lãi mấy tháng) đều do server tính sẵn và
 * gửi về, app chỉ hiển thị. Biểu lãi suất MONTHS / RATES ở đây chỉ để hiện ở màn mở sổ, phải giữ trùng với
 * backend.
 */
public final class Savings {

    // Biểu lãi suất tiết kiệm online, trùng với backend (GET /savings/rates)
    public static final int[] MONTHS = {1, 3, 6, 12};
    public static final double[] RATES = {3.0, 4.5, 5.2, 5.8};

    public static class Book implements Serializable {
        public final String code;
        public final int months;
        public final double rate;      // %/năm
        public final long amount;
        public final long openedAt;    // mili giây
        public final boolean monthly;  // nhận lãi hằng tháng
        public final boolean renew;    // tự tái tục
        private final long payoutNow;  // backend tính: tất toán hôm nay nhận bao nhiêu
        private final long expected;   // lãi cả kỳ
        public final int monthsPaid;   // sổ lĩnh lãi hằng tháng: số tháng đã trả lãi
        public final long interestPaid; // tổng lãi đã trả về tài khoản trong kỳ này
        public final int renewals;     // số lần đã tự tái tục

        /** Chuyển dữ liệu server thành Book. Thời gian mở sổ đổi sang mili giây để tính số ngày cho tiện. */
        Book(Dto.Savings s) {
            code = s.code;
            months = s.months;
            rate = s.rate;
            amount = s.amount;
            openedAt = parse(s.openedAt);
            monthly = s.monthlyInterest;
            renew = s.autoRenew;
            payoutNow = s.payoutNow;
            expected = s.expectedInterest;
            monthsPaid = s.monthsPaid;
            interestPaid = s.interestPaid;
            renewals = s.renewals;
        }

        /** Thời gian dạng ISO của server ("2026-06-15T03:00:00Z") → mili giây. */
        private static long parse(String iso) {
            try {
                return Instant.parse(iso).toEpochMilli();
            } catch (Exception e) {
                return System.currentTimeMillis();
            }
        }

        /** Tên hiện trong danh sách: "Tiết kiệm 6 tháng". */
        public String name() {
            return "Tiết kiệm " + months + " tháng";
        }

        /** Ngày đáo hạn = ngày mở + số tháng của kỳ hạn. */
        public long maturityAt() {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(openedAt);
            c.add(Calendar.MONTH, months);
            return c.getTimeInMillis();
        }

        /** Lãi cả kỳ nếu giữ đến hạn. */
        public long interest() {
            return expected;
        }

        /** Số ngày đã gửi (86.400.000 mili giây = 1 ngày). Dùng cho thanh tiến độ ở màn chi tiết sổ. */
        public int daysPassed() {
            return (int) Math.max(0, (System.currentTimeMillis() - openedAt) / 86_400_000L);
        }

        /** Tổng số ngày của kỳ hạn, tối thiểu 1 để không chia cho 0. */
        public int daysTotal() {
            return (int) Math.max(1, (maturityAt() - openedAt) / 86_400_000L);
        }

        /** Tất toán hôm nay: trước hạn chỉ hưởng lãi không kỳ hạn 0,1%/năm. */
        public long earlyPayout() {
            return payoutNow;
        }
    }

    private static List<Book> books = new ArrayList<>();

    private Savings() {}

    /** Cập nhật danh sách sau khi gọi API. */
    public static void set(List<Dto.Savings> list) {
        List<Book> out = new ArrayList<>();
        if (list != null) for (Dto.Savings s : list) out.add(new Book(s));
        books = out;
    }

    /** Các sổ đang mở. */
    public static List<Book> list(Context c) {
        return books;
    }

    /** Tìm sổ theo mã, null nếu sổ đã tất toán. */
    @Nullable
    public static Book find(Context c, String code) {
        for (Book b : books) if (b.code.equals(code)) return b;
        return null;
    }

    /** Tổng tiền gốc đang gửi ở tất cả các sổ. */
    public static long total(Context c) {
        long sum = 0;
        for (Book b : books) sum += b.amount;
        return sum;
    }
}
