package vn.edu.uit.bankingapp.data.api;

/** Lỗi khi gọi API: lỗi mạng hoặc lỗi backend trả về (có mã lỗi + câu thông báo tiếng Việt). */
public class ApiError {

    public static final String NETWORK = "NETWORK";

    public final int status;          // mã HTTP, 0 nếu lỗi mạng
    public final String code;
    public final String message;
    public final Integer attemptsLeft;
    public final Integer wait;

    ApiError(int status, String code, String message, Integer attemptsLeft, Integer wait) {
        this.status = status;
        this.code = code == null ? "UNKNOWN" : code;
        this.message = message;
        this.attemptsLeft = attemptsLeft;
        this.wait = wait;
    }

    /** Lỗi không tới được server (mất mạng, hết thời gian chờ). */
    static ApiError network() {
        return new ApiError(0, NETWORK,
                "Không kết nối được máy chủ. Kiểm tra kết nối mạng và thử lại.", null, null);
    }

    /** Lỗi mạng hay lỗi do server trả về. Phân biệt để biết request đã tới server chưa. */
    public boolean isNetwork() {
        return status == 0;
    }

    /** So mã lỗi, ví dụ e.is("PIN_WRONG"). */
    public boolean is(String c) {
        return code.equals(c);
    }
}
