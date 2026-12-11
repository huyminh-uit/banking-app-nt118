package vn.edu.uit.bankingapp.utils;

import vn.edu.uit.bankingapp.data.model.Transaction;

/** Danh mục giao dịch. Backend tự gán theo nội dung, người dùng sửa lại được ở màn chi tiết. */
public final class Categories {

    public static final String TRANSFER = "Chuyển tiền";
    public static final String FOOD = "Ăn uống";
    public static final String SHOPPING = "Mua sắm";
    public static final String BILL = "Hoá đơn";
    public static final String TOPUP = "Nạp ĐT";
    public static final String MOVE = "Di chuyển";
    public static final String INCOME = "Thu nhập";
    public static final String SAVINGS = "Tiết kiệm";
    public static final String OTHER = "Khác";

    /** Tất cả danh mục (chọn khi sửa danh mục, phải trùng danh sách ở backend). */
    public static final String[] ALL = {TRANSFER, FOOD, SHOPPING, BILL, TOPUP, MOVE, INCOME, SAVINGS, OTHER};

    /** Các danh mục hiện trong bộ lọc (màn 29). */
    public static final String[] FILTERABLE = {TRANSFER, BILL, TOPUP, FOOD, SHOPPING, SAVINGS};

    private Categories() {}

    /** Danh mục của giao dịch, chưa có thì xếp vào "Khác". */
    public static String of(Transaction t) {
        return t.category == null || t.category.isEmpty() ? OTHER : t.category;
    }
}
