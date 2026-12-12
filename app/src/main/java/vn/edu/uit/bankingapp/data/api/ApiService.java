package vn.edu.uit.bankingapp.data.api;

import java.util.List;
import java.util.Map;

import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.HTTP;
import retrofit2.http.Multipart;
import retrofit2.http.Part;
import retrofit2.http.PartMap;
import retrofit2.http.Header;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;
import vn.edu.uit.bankingapp.data.model.Transaction;

/**
 * Danh sách toàn bộ API của backend mà app gọi, khai báo theo kiểu Retrofit. Đây là "bản đồ" giữa app và server:
 * muốn biết 1 màn gọi API nào thì tìm tên hàm ở đây.
 * Cách đọc 1 dòng: annotation là phương thức + đường dẫn (nối sau API_BASE_URL, ví dụ .../api/v1/auth/login), kiểu
 * trong Call<...> là dữ liệu server trả về, tham số @Body là dữ liệu gửi lên. Các lớp dữ liệu nằm trong Dto.
 * Không gọi thẳng các hàm này mà gọi qua Api.call(this, Api.get().tenHam(...), ok, loi) để kết quả về đúng luồng
 * giao diện và lỗi được đổi thành ApiError.
 * Thêm API mới: khai báo 1 hàm ở đây, thêm lớp Req / Res vào Dto nếu cần, tên trường phải trùng JSON của server
 * (xem backend/README.md).
 */
public interface ApiService {

    // ---------- Đăng nhập, đăng ký, OTP ----------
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

    // ---------- Hồ sơ, PIN, hạn mức, thiết bị, eKYC ----------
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

    /** Gửi hồ sơ eKYC: ảnh CCCD 2 mặt + chân dung, chờ nhân viên duyệt. */
    @Multipart
    @POST("me/ekyc")
    Call<Dto.EkycStatus> submitEkyc(@PartMap Map<String, RequestBody> fields, @Part MultipartBody.Part front,
                                    @Part MultipartBody.Part back, @Part MultipartBody.Part selfie);

    @GET("me/ekyc")
    Call<Dto.EkycStatus> ekycStatus();

    @POST("me/devices")
    Call<Dto.Ok> registerDevice(@Body Dto.DeviceReq body);

    @HTTP(method = "DELETE", path = "me/devices", hasBody = true)
    Call<Dto.Ok> unregisterDevice(@Body Dto.DeviceReq body);

    // ---------- Trang chủ, chuyển tiền, lịch sử, danh bạ, thông báo ----------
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

    @GET("payments/autopay")
    Call<List<Dto.Autopay>> autopay();

    @PUT("payments/autopay")
    Call<Dto.Autopay> setAutopay(@Body Dto.AutopayReq body);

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

    // ---------- Khuôn mặt (so khớp với ảnh eKYC ở server) ----------
    @Multipart
    @POST("face/verify")
    Call<Dto.FaceToken> verifyFace(@Part MultipartBody.Part image);

    @Multipart
    @POST("auth/face-login")
    Call<Dto.Session> faceLogin(@Part("refreshToken") RequestBody refreshToken, @Part MultipartBody.Part image);

    // ---------- Thẻ ----------
    @GET("cards")
    Call<Dto.CardList> cards();

    @POST("cards")
    Call<Dto.CardRes> openCard(@Body Dto.OpenCardReq body);

    @POST("cards/{id}/reveal")
    Call<Dto.CardNumber> revealCard(@Path("id") long id, @Body Dto.PinTokenReq body);

    @PATCH("cards/{id}")
    Call<Dto.CardRes> updateCard(@Path("id") long id, @Body Dto.CardSettingsReq body);

    @POST("cards/{id}/lock")
    Call<Dto.CardRes> lockCard(@Path("id") long id, @Body Dto.Ok empty);

    @POST("cards/{id}/unlock")
    Call<Dto.CardRes> unlockCard(@Path("id") long id, @Body Dto.PinTokenReq body);

    @POST("cards/{id}/report-lost")
    Call<Dto.CardRes> reportLost(@Path("id") long id, @Body Dto.PinTokenReq body);

    @POST("cards/{id}/reissue")
    Call<Dto.CardRes> reissueCard(@Path("id") long id, @Body Dto.PinTokenReq body);

    @PUT("cards/{id}/pin")
    Call<Dto.Ok> setCardPin(@Path("id") long id, @Body Dto.CardPinReq body);

    @GET("cards/{id}/credit")
    Call<Dto.CreditSummary> cardCredit(@Path("id") long id);

    @POST("cards/{id}/repay")
    Call<Dto.RepayRes> repayCard(@Path("id") long id, @Body Dto.AmountPinReq body);

    @POST("cards/credit-applications")
    Call<Dto.CreditRes> applyCredit(@Body Dto.CreditReq body);

    // ---------- Vay ----------
    // ---------- Giấy tờ hồ sơ vay / thẻ tín dụng ----------
    @Multipart
    @POST("documents")
    Call<Dto.Document> uploadDocument(@Part("kind") RequestBody kind, @Part MultipartBody.Part file);

    @DELETE("documents/{id}")
    Call<Dto.Ok> deleteDocument(@Path("id") long id);

    // ---------- Trợ lý AI ----------
    @POST("assistant/chat")
    Call<Dto.AssistantRes> assistantChat(@Body Dto.AssistantReq body);

    @POST("assistant/feedback")
    Call<Dto.Ok> assistantFeedback(@Body Dto.AssistantFeedback body);

    // ---------- Ưu đãi ----------
    @GET("promotions")
    Call<List<Dto.Promotion>> promotions();

    @GET("loans")
    Call<Dto.LoanList> loans();

    @GET("loans/products")
    Call<Dto.LoanProductList> loanProducts();

    @GET("loans/{code}")
    Call<Dto.Loan> loan(@Path("code") String code);

    @POST("loans")
    Call<Dto.Loan> applyLoan(@Body Dto.LoanReq body);

    @POST("loans/{code}/pay")
    Call<Dto.Loan> payLoan(@Path("code") String code, @Body Dto.PinTokenReq body);

    @POST("loans/{code}/settle")
    Call<Dto.Loan> settleLoan(@Path("code") String code, @Body Dto.PinTokenReq body);

    @PATCH("loans/{code}")
    Call<Dto.Loan> setAutoDebit(@Path("code") String code, @Body Dto.AutoDebitReq body);

    @POST("loans/{code}/cancel")
    Call<Dto.Loan> cancelLoan(@Path("code") String code, @Body Dto.Ok empty);

    // ---------- Ví điện tử ----------
    @GET("wallets")
    Call<Dto.WalletInfo> wallets();

    @POST("wallets")
    Call<Dto.WalletLinkRes> linkWallet(@Body Dto.LinkWalletReq body);

    @PATCH("wallets/{wallet}")
    Call<Dto.WalletLinkRes> updateWallet(@Path("wallet") String wallet, @Body Dto.WalletUpdateReq body);

    @DELETE("wallets/{wallet}")
    Call<Dto.Ok> unlinkWallet(@Path("wallet") String wallet);

    @POST("wallets/{wallet}/topup")
    Call<Dto.TxResult> walletTopup(@Path("wallet") String wallet, @Body Dto.AmountPinReq body);

    @POST("wallets/{wallet}/withdraw")
    Call<Dto.TxResult> walletWithdraw(@Path("wallet") String wallet, @Body Dto.AmountPinReq body);

    // ---------- Tra soát giao dịch ----------
    @GET("cases")
    Call<Dto.CaseList> cases();

    @POST("cases")
    Call<Dto.Case> createCase(@Body Dto.CaseReq body);

    @GET("cases/{code}")
    Call<Dto.Case> caseDetail(@Path("code") String code);

    @POST("cases/{code}/reply")
    Call<Dto.Ok> replyCase(@Path("code") String code, @Body Dto.ChatReq body);

    // ---------- Chat với nhân viên ----------
    @GET("chat/messages")
    Call<Dto.ChatPage> chatMessages(@Query("after") long after);

    @POST("chat/messages")
    Call<Dto.ChatMessage> sendChat(@Body Dto.ChatReq body);

    /** Báo cho nhân viên biết khách muốn gặp người thật (gọi từ màn Trợ lý AI trước khi mở màn chat). */
    @POST("chat/handoff")
    Call<Dto.Ok> chatHandoff();

    @Multipart
    @POST("chat/images")
    Call<Dto.ChatMessage> sendChatImage(@Part MultipartBody.Part image);

    @GET("chat/messages/{id}/image")
    Call<ResponseBody> chatImage(@Path("id") long id);

    // ---------- Ngân hàng ----------
    @GET("banks")
    Call<List<Dto.Bank>> banks();
}
