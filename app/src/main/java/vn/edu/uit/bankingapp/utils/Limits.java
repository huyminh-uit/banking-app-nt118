package vn.edu.uit.bankingapp.utils;

/** Hạn mức chuyển tiền mặc định (màn 43). Giá trị thật của từng người lấy từ API /me/limits. */
public final class Limits {

    public static final long PER_TRANSACTION = 100_000_000L;
    public static final long MIN_DAILY = 10_000_000L;
    public static final long MAX_DAILY = 500_000_000L;
    public static final long NO_FACE = 10_000_000L;

    private Limits() {}
}
