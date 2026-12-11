package vn.edu.uit.bankingapp.data.model;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Một dòng giao dịch trả về từ API /transactions. */
public class Transaction implements Serializable {

    public static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Locale VI = Locale.forLanguageTag("vi-VN");
    private static final String[] WEEKDAYS = {"THỨ HAI", "THỨ BA", "THỨ TƯ", "THỨ NĂM", "THỨ SÁU", "THỨ BẢY", "CHỦ NHẬT"};

    public long id;
    public String code;
    public String direction;          // "in" | "out"
    public long amount;
    public long fee;
    public long balanceAfter;
    public String type;               // transfer | bill | topup | savings | bonus | deposit
    public String channel;            // internal | napas247 | system
    public String counterpartyName;
    public String counterpartyAccount;
    public String counterpartyBank;
    public String note;
    public String category;
    public boolean categoryByUser;
    public boolean faceVerified;
    public String status;
    public String createdAt;          // ISO-8601, giờ UTC

    /** Tiền vào tài khoản (true) hay tiền ra (false). */
    public boolean isIn() {
        return "in".equals(direction);
    }

    /** Chuyển tiền giữa người với người (có số tài khoản để chuyển lại). */
    public boolean isPerson() {
        return "transfer".equals(type);
    }

    /** Dòng tiêu đề: tên người / đơn vị. */
    public String title() {
        if (counterpartyName != null && !counterpartyName.isEmpty()) return counterpartyName;
        return isIn() ? "Tiền vào" : "Tiền ra";
    }

    /**
     * Thời điểm giao dịch theo giờ Việt Nam. Server gửi giờ UTC nên luôn phải đổi qua hàm này trước khi hiển thị.
     */
    public ZonedDateTime time() {
        try {
            return Instant.parse(createdAt).atZone(VN);
        } catch (Exception e) {
            return ZonedDateTime.now(VN);
        }
    }

    /** Thời điểm giao dịch dạng mili giây, để so sánh và sắp xếp. */
    public long millis() {
        return time().toInstant().toEpochMilli();
    }

    /** "14:32 · tra sua" */
    public String subtitle() {
        String t = time().format(DateTimeFormatter.ofPattern("HH:mm", VI));
        return note == null || note.isEmpty() ? t : t + " · " + note;
    }

    /** Nhóm ngày: "HÔM NAY, 10/11", "HÔM QUA, 09/11", "THỨ HAI, 03/11" */
    public String dateLabel() {
        LocalDate d = time().toLocalDate();
        LocalDate today = LocalDate.now(VN);
        String dm = d.format(DateTimeFormatter.ofPattern("dd/MM", VI));
        if (d.equals(today)) return "HÔM NAY, " + dm;
        if (d.equals(today.minusDays(1))) return "HÔM QUA, " + dm;
        String label = WEEKDAYS[d.getDayOfWeek().getValue() - 1] + ", " + dm;
        return d.getYear() == today.getYear() ? label : label + "/" + d.getYear();
    }

    /** "14:32 · 10/11/2026" */
    public String fullTime() {
        return time().format(DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy", VI));
    }
}
