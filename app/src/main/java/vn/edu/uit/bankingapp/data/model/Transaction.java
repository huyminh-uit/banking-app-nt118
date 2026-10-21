package vn.edu.uit.bankingapp.data.model;

// Một giao dịch: ai, nội dung gì, lúc nào, bao nhiêu tiền, tiền vào hay ra
public class Transaction implements java.io.Serializable {

    public final String name;       // Tên người nhận / người gửi / đơn vị
    public final String note;       // Giờ + nội dung, ví dụ "14:32 · tra sua"
    public final String dateLabel;  // Nhóm ngày, ví dụ "HÔM NAY, 15/10"
    public final long amount;       // Số tiền (luôn dương)
    public final boolean isIn;      // true = tiền vào, false = tiền ra

    public Transaction(String name, String note, String dateLabel, long amount, boolean isIn) {
        this.name = name;
        this.note = note;
        this.dateLabel = dateLabel;
        this.amount = amount;
        this.isIn = isIn;
    }
}