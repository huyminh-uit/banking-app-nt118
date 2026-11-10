package vn.edu.uit.bankingapp.data.api;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;
import vn.edu.uit.bankingapp.data.model.Transaction;

/** Các API của backend (xem backend/README.md). */
public interface ApiService {

    // ---------- Authentication ----------
    @POST("auth/login")
    Call<Dto.Session> login(@Body Dto.LoginReq body);

    @POST("auth/otp")
    Call<Dto.OtpSent> sendOtp(@Body Dto.OtpReq body);

    @POST("auth/otp/verify")
    Call<Dto.OtpVerified> verifyOtp(@Body Dto.OtpVerifyReq body);

    @POST("auth/register")
    Call<Dto.Session> register(@Body Dto.RegisterReq body);

    @POST("auth/refresh")
    Call<Dto.Session> refresh(@Body Dto.RefreshReq body);

    /** Truyền token trực tiếp vì token trên máy bị xoá ngay sau khi gọi. */
    @POST("auth/logout")
    Call<Dto.Ok> logout(@Header("Authorization") String bearer);

    @POST("auth/password/reset")
    Call<Dto.Ok> resetPassword(@Body Dto.ResetPasswordReq body);

    // ---------- User Profile ----------
    @GET("me")
    Call<Dto.Profile> me();

    @POST("me/otp")
    Call<Dto.OtpSent> sendMyOtp(@Body Dto.OtpReq body);

    @PUT("me/email")
    Call<Dto.Profile> changeEmail(@Body Dto.VerifyTokenReq body);

    @PUT("me/phone")
    Call<Dto.Profile> changePhone(@Body Dto.VerifyTokenReq body);

    @POST("me/password/check")
    Call<Dto.Ok> checkPassword(@Body Dto.PasswordCheckReq body);

    @PUT("me/password")
    Call<Dto.ChangePasswordRes> changePassword(@Body Dto.ChangePasswordReq body);

    @POST("me/pin/verify")
    Call<Dto.PinToken> verifyPin(@Body Dto.PinReq body);

    @PUT("me/pin")
    Call<Dto.Ok> changePin(@Body Dto.ChangePinReq body);

    @GET("me/limits")
    Call<Dto.Limits> limits();

    @PUT("me/limits")
    Call<Dto.Limits> setLimits(@Body Dto.LimitsReq body);

    @GET("me/sessions")
    Call<List<Dto.SessionInfo>> sessions();

    @DELETE("me/sessions/{id}")
    Call<Dto.Ok> revokeSession(@Path("id") String id);

    @POST("me/ekyc")
    Call<Dto.Profile> submitEkyc(@Body Dto.EkycReq body);

    // ---------- Home ----------
    @GET("home")
    Call<Dto.Home> home();

    @GET("accounts/lookup")
    Call<Dto.Lookup> lookup(@Query("bankCode") String bankCode, @Query("accountNo") String accountNo);

    @POST("transfers")
    Call<Dto.TxResult> transfer(@Body Dto.TransferReq body);

    @GET("transactions")
    Call<Dto.TxPage> transactions(@Query("limit") int limit, @Query("before") Long before);

    @GET("transactions/summary")
    Call<Dto.Summary> summary(@Query("month") String month);

    @GET("transactions/{id}")
    Call<Transaction> transaction(@Path("id") long id);

    @PATCH("transactions/{id}")
    Call<Transaction> setCategory(@Path("id") long id, @Body Dto.CategoryReq body);

    @GET("recipients")
    Call<List<Dto.Recipient>> recipients();

    @GET("recipients/recent")
    Call<List<Dto.Recipient>> recentRecipients();

    @POST("recipients")
    Call<Dto.Recipient> saveRecipient(@Body Dto.Recipient body);

    @DELETE("recipients/{id}")
    Call<Dto.Ok> deleteRecipient(@Path("id") long id);

    @GET("notifications")
    Call<Dto.NotificationPage> notifications(@Query("limit") int limit);

    @GET("notifications/since/{id}")
    Call<List<Dto.Notification>> notificationsSince(@Path("id") long id);

    @POST("notifications/{id}/read")
    Call<Dto.Ok> readNotification(@Path("id") long id);

    @POST("notifications/read-all")
    Call<Dto.Ok> readAllNotifications();

    // ---------- Thanh toán ----------
    @GET("payments/bills")
    Call<List<Dto.Bill>> myBills(@Query("service") String service);

    @GET("payments/bills/lookup")
    Call<Dto.Bill> lookupBill(@Query("service") String service, @Query("customerCode") String customerCode);

    @POST("payments/bills/{id}/pay")
    Call<Dto.BillPayRes> payBill(@Path("id") long id, @Body Dto.PinTokenReq body);

    @GET("payments/topup/recent")
    Call<List<Dto.RecentPhone>> recentTopups();

    @POST("payments/topup")
    Call<Dto.TopupRes> topup(@Body Dto.TopupReq body);

    // ---------- Tiết kiệm ----------
    @GET("savings")
    Call<List<Dto.Savings>> savings();

    @POST("savings")
    Call<Dto.SavingsRes> openSavings(@Body Dto.SavingsReq body);

    @POST("savings/{code}/close")
    Call<Dto.SavingsRes> closeSavings(@Path("code") String code, @Body Dto.PinTokenReq body);

    // ---------- Phân tích chi tiêu ----------
    @GET("insights")
    Call<Dto.Insights> insights();

    @POST("insights/ask")
    Call<Dto.Answer> ask(@Body Dto.Question body);
}
