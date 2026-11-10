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
 * Gọi API bất đồng bộ, kết quả trả về trên luồng giao diện.
 * Màn hình đã đóng thì bỏ qua kết quả (tránh crash khi cập nhật view đã huỷ).
 */
public final class Api {

    public interface Ok<T> {
        void run(T data);
    }

    public interface Fail {
        void run(ApiError e);
    }

    private interface Alive {
        boolean check();
    }

    private Api() {}

    public static ApiService get() {
        return ApiClient.api();
    }

    public static <T> void call(Activity a, Call<T> call, Ok<T> ok, Fail fail) {
        enqueue(call, () -> !a.isFinishing() && !a.isDestroyed(), ok, fail);
    }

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

    /** Lỗi thì hiện Toast câu thông báo của backend. */
    public static Fail toast(Context c) {
        Context app = c.getApplicationContext();
        return e -> Toast.makeText(app, e.message, Toast.LENGTH_LONG).show();
    }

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
