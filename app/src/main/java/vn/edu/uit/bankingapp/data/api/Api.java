package vn.edu.uit.bankingapp.data.api;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Cách gọi API thống nhất cho cả app:
 * Api.call(this, Api.get().tenApi(...), ketQua -> { thành công }, loi -> { thất bại });
 * - Request chạy ở luồng nền, 2 hàm xử lý kết quả luôn chạy trên luồng giao diện nên được đụng vào view thoải mái.
 * - Tham số đầu là màn đang gọi (Activity hoặc Fragment). Nếu người dùng đã thoát màn trước khi server trả lời thì
 * kết quả bị bỏ qua, tránh crash vì cập nhật view đã huỷ.
 * - loi luôn là ApiError: có code (mã lỗi của backend, so bằng e.is("...")) và message (câu tiếng Việt hiện được
 * ngay cho người dùng).
 */
public final class Api {

    /** Hàm xử lý khi thành công, data là body JSON đã đổi sang lớp trong Dto. */
    public interface Ok<T> {
        void run(T data);
    }

    /** Hàm xử lý khi thất bại (server báo lỗi hoặc mất mạng). */
    public interface Fail {
        void run(ApiError e);
    }

    /** Màn gọi còn sống không, kiểm tra ngay trước khi trả kết quả. */
    private interface Alive {
        boolean check();
    }

    private Api() {}

    /** Viết tắt của ApiClient.api(). */
    public static ApiService get() {
        return ApiClient.api();
    }

    /** Gọi từ Activity. */
    public static <T> void call(Activity a, Call<T> call, Ok<T> ok, Fail fail) {
        enqueue(call, () -> !a.isFinishing() && !a.isDestroyed(), ok, fail);
    }

    /**
     * Gọi từ Fragment (4 tab của MainActivity). Fragment bị gỡ khỏi màn hình hoặc view đã huỷ thì bỏ kết quả.
     */
    public static <T> void call(Fragment f, Call<T> call, Ok<T> ok, Fail fail) {
        enqueue(call, () -> f.isAdded() && f.getView() != null, ok, fail);
    }

    /** Không gắn với màn hình nào: luôn nhận kết quả (dùng cho tác vụ nền của app). */
    public static <T> void call(Call<T> call, Ok<T> ok, Fail fail) {
        enqueue(call, () -> true, ok, fail);
    }

    /** Bắn đi rồi thôi, không cần kết quả (vd báo đăng xuất). */
    public static <T> void fire(Call<T> call) {
        enqueue(call, () -> false, null, null);
    }

    /** Viết tắt cho trường hợp lỗi chỉ cần hiện Toast: Api.call(this, ..., ok, Api.toast(this)). */
    public static Fail toast(Context c) {
        Context app = c.getApplicationContext();
        return e -> Toast.makeText(app, e.message, Toast.LENGTH_LONG).show();
    }

    /**
     * Phần chung của các hàm call. onResponse: server có trả lời (2xx là thành công, còn lại đọc lỗi bằng parse).
     * onFailure: không tới được server (mất mạng, quá thời gian chờ).
     */
    private static <T> void enqueue(Call<T> call, Alive alive, Ok<T> ok, Fail fail) {
        call.enqueue(new Callback<T>() {
            @Override
            public void onResponse(@NonNull Call<T> c, @NonNull Response<T> r) {
                if (!alive.check()) return;
                if (r.isSuccessful()) {
                    if (ok != null) ok.run(r.body());
                } else if (fail != null) {
                    fail.run(parse(r));
                }
            }

            @Override
            public void onFailure(@NonNull Call<T> c, @NonNull Throwable t) {
                if (c.isCanceled()) return;   // màn hình tự huỷ request cũ
                if (alive.check() && fail != null) fail.run(ApiError.network());
            }
        });
    }

    /**
     * Đọc lỗi backend trả về dạng {"error": {"code", "message", ...}}. Nếu phản hồi không phải JSON (ví dụ Nginx
     * trả 502 khi backend đang khởi động lại) thì tự đặt câu thông báo.
     */
    static ApiError parse(Response<?> r) {
        try {
            if (r.errorBody() != null) {
                Dto.ErrorBody b = ApiClient.gson().fromJson(r.errorBody().charStream(), Dto.ErrorBody.class);
                if (b != null && b.error != null) {
                    return new ApiError(r.code(), b.error.code, b.error.message, b.error.attemptsLeft, b.error.wait);
                }
            }
        } catch (Exception ignored) {
            // phản hồi không phải JSON (vd nginx 502)
        }
        String msg = r.code() >= 500 ? "Hệ thống đang bảo trì, vui lòng thử lại sau ít phút."
                : "Yêu cầu không hợp lệ (mã " + r.code() + ")";
        return new ApiError(r.code(), "HTTP_" + r.code(), msg, null, null);
    }
}
