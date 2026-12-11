package vn.edu.uit.bankingapp.data.api;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Authenticator;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import vn.edu.uit.bankingapp.BuildConfig;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.ui.auth.LoginActivity;

/**
 * Nơi duy nhất tạo kết nối tới backend. Mọi màn hình gọi API đều đi qua Api.get() → ApiClient.api().
 * Ở đây lo 3 việc mà các màn không phải tự làm: gắn access token vào từng request, tự xin token mới khi token cũ
 * hết hạn (15 phút), và đưa người dùng về màn Đăng nhập khi phiên không cứu được nữa.
 * Địa chỉ server lấy từ BuildConfig.API_BASE_URL, khai báo trong gradle.properties.
 */
public final class ApiClient {

    private static ApiService service;
    private static Gson gson;
    private static Context app;

    private ApiClient() {}

    /** Gọi đúng 1 lần lúc app khởi động (BankingApp.onCreate), trước khi có bất kỳ màn nào gọi API. */
    public static void init(Context context) {
        app = context.getApplicationContext();
        TokenStore.init(app);
        gson = new GsonBuilder().create();

        OkHttpClient.Builder http = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                // Giới hạn cả request (kể cả bước tra DNS) để không bao giờ treo mãi ở "Đang đăng nhập…"
                .callTimeout(30, TimeUnit.SECONDS)
                // Gắn access token vào mọi request
                .addInterceptor(chain -> {
                    Request.Builder b = chain.request().newBuilder()
                            .header("Accept", "application/json");
                    String token = TokenStore.access();
                    if (token != null && chain.request().header("Authorization") == null) {
                        b.header("Authorization", "Bearer " + token);
                    }
                    return chain.proceed(b.build());
                })
                // Access token hết hạn (401) thì tự đổi bằng refresh token rồi gửi lại
                .authenticator(new TokenRefresher());

        if (BuildConfig.DEBUG) {
            HttpLoggingInterceptor log = new HttpLoggingInterceptor();
            log.setLevel(HttpLoggingInterceptor.Level.BASIC);
            http.addInterceptor(log);
        }

        service = new Retrofit.Builder()
                .baseUrl(BuildConfig.API_BASE_URL)
                .client(http.build())
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(ApiService.class);
    }

    /**
     * Danh sách API đã khai báo trong ApiService. Các màn không gọi thẳng hàm này mà gọi Api.get() cho ngắn.
     */
    public static ApiService api() {
        return service;
    }

    /** Dùng lại cho Api.parse() khi đọc JSON lỗi mà server trả về. */
    static Gson gson() {
        return gson;
    }

    /** "Samsung SM-A546E" — tên máy hiện trong danh sách thiết bị đăng nhập. */
    public static String deviceName() {
        String maker = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        String model = Build.MODEL == null ? "" : Build.MODEL;
        if (model.toLowerCase().startsWith(maker.toLowerCase())) return model;
        if (maker.isEmpty()) return model;
        return Character.toUpperCase(maker.charAt(0)) + maker.substring(1) + " " + model;
    }

    /**
     * Phiên đăng nhập không còn dùng được (refresh token hết hạn, hoặc tài khoản bị đăng xuất từ thiết bị khác):
     * xoá token, xoá dữ liệu tài khoản đang giữ trên máy rồi mở màn Đăng nhập và đóng hết các màn cũ.
     * Hàm này bị gọi từ luồng nền của OkHttp nên phải đẩy việc mở màn hình về luồng giao diện.
     */
    static void sessionExpired() {
        TokenStore.clear();
        AccountStore.clear();
        new Handler(Looper.getMainLooper()).post(() -> {
            Intent i = new Intent(app, LoginActivity.class)
                    .putExtra(LoginActivity.EXTRA_EXPIRED, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            app.startActivity(i);
        });
    }

    /**
     * OkHttp gọi lớp này mỗi khi server trả 401. Việc cần làm: đổi refresh token lấy cặp token mới rồi gửi lại
     * đúng request vừa hỏng, người dùng không hề biết.
     * Trả về null nghĩa là "chịu, không thử lại nữa", khi đó màn hình nhận lỗi 401 như bình thường.
     */
    private static class TokenRefresher implements Authenticator {
        /**
         * Để synchronized vì lúc mở app có thể 3–4 request cùng dính 401 một lúc (trang chủ, thông báo, thẻ...).
         * Nếu cả mấy request cùng đi đổi token thì request đổi sau sẽ dùng refresh token đã bị thu hồi (server
         * xoay vòng refresh token mỗi lần dùng) và người dùng bị đá ra ngoài oan. Cho xếp hàng: request đầu đổi
         * token, các request sau thấy token đã mới thì dùng luôn.
         */
        @Override
        public synchronized Request authenticate(Route route, Response response) throws IOException {
            String path = response.request().url().encodedPath();
            // Sai mật khẩu khi đăng nhập cũng trả 401: không phải hết phiên
            if (path.contains("/auth/login") || path.contains("/auth/face-login") || path.contains("/auth/refresh") || path.contains("/auth/register")
                    || path.contains("/auth/logout")) {
                return null;
            }
            // Request này đã được gửi lại 1 lần mà vẫn 401 thì dừng, tránh lặp vô hạn
            if (response.priorResponse() != null) return null;   // đã thử lại 1 lần rồi

            String sent = response.request().header("Authorization");
            String current = TokenStore.access();
            // Luồng khác vừa đổi token xong thì dùng luôn token mới
            if (current != null && sent != null && !sent.equals("Bearer " + current)) {
                return response.request().newBuilder().header("Authorization", "Bearer " + current).build();
            }

            // Tới đây thì token trên máy đúng là token vừa bị từ chối: phải đi đổi
            String refresh = TokenStore.refresh();
            if (refresh == null) {
                if (sent != null) sessionExpired();
                return null;
            }
            retrofit2.Response<Dto.Session> r;
            try {
                r = service.refresh(new Dto.RefreshReq(refresh)).execute();
            } catch (IOException e) {
                return null;   // mất mạng: để màn hình báo lỗi mạng, không đăng xuất
            }
            if (!r.isSuccessful() || r.body() == null) {
                sessionExpired();
                return null;
            }
            // Server trả cả refresh token mới (cái cũ không dùng lại được), phải lưu cả hai
            TokenStore.save(r.body().accessToken, r.body().refreshToken);
            return response.request().newBuilder()
                    .header("Authorization", "Bearer " + r.body().accessToken).build();
        }
    }
}
