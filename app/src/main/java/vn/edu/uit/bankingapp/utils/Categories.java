package vn.edu.uit.bankingapp.utils;

import vn.edu.uit.bankingapp.data.model.Transaction;

/** Phân loại giao dịch theo từ khoá (tạm thời, sau này thay bằng Gemini phân loại). */
public final class Categories {

    public static final String TRANSFER = "Chuyển tiền";
    public static final String BILL = "Hoá đơn";
    public static final String TOPUP = "Nạp ĐT";
    public static final String FOOD = "Ăn uống";
    public static final String SHOPPING = "Mua sắm";
    public static final String INCOME = "Thu nhập";
    public static final String OTHER = "Khác";

    /** Các danh mục hiện trong bộ lọc (màn 29). */
    public static final String[] FILTERABLE = {TRANSFER, BILL, TOPUP, FOOD, SHOPPING};

    private Categories() {}

    public static String of(Transaction t) {
        String s = Ui.norm(t.name + " " + t.note);
        if (s.contains("nap dt") || s.startsWith("nap ")) return TOPUP;
        if (s.contains("hoa don") || s.contains("evn") || s.contains("tien dien") || s.contains("tien nuoc")) return BILL;
        if (s.contains("tra sua") || s.contains("an trua") || s.contains("cafe") || s.contains("an sang")) return FOOD;
        if (s.contains("sieu thi") || s.contains("cua hang") || s.contains("shopee")) return SHOPPING;
        if (s.contains("luong")) return INCOME;
        if (isPerson(t)) return TRANSFER;
        return OTHER;
    }

    /** Tên người được viết hoa toàn bộ (vd THÁI HOÀNG NHI). */
    public static boolean isPerson(Transaction t) {
        return t.name.equals(t.name.toUpperCase(Ui.VI));
    }
}
