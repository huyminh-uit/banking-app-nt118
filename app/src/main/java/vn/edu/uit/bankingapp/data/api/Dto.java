package vn.edu.uit.bankingapp.data.api;

import java.io.Serializable;
import java.util.List;

import vn.edu.uit.bankingapp.data.model.Transaction;

/**
 * Các lớp dữ liệu gửi lên / nhận về từ API. Gson tự đổi qua lại giữa JSON và các lớp này theo TÊN TRƯỜNG, nên tên
 * trường ở đây phải viết y hệt tên trong JSON của server; sai 1 chữ là trường đó nhận null / 0 mà không báo lỗi
 * gì.
 * Quy ước đặt tên: dữ liệu gửi lên thường là lớp kết thúc bằng Req (có constructor cho gọn), các lớp còn lại đa số
 * là dữ liệu server trả về.
 * Trường kiểu Long / Integer / Boolean (viết hoa) là trường có thể vắng mặt: để null thì Gson không gửi trường đó
 * lên.
 */
public final class Dto {

    private Dto() {}

    // ---------- Chung ----------
    public static class Ok {
        public boolean ok;
    }

    public static class ErrorBody {
        public Error error;
    }

    public static class Error {
        public String code;
        public String message;
        public Integer attemptsLeft;
        public Integer wait;
    }

    // ---------- Đăng nhập / phiên ----------
    public static class LoginReq {
        public String phone, password, deviceName;

        public LoginReq(String phone, String password, String deviceName) {
            this.phone = phone;
            this.password = password;
            this.deviceName = deviceName;
        }
    }

    public static class RefreshReq {
        public String refreshToken;

        public RefreshReq(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    public static class Session {
        public String accessToken, refreshToken, sessionId;
        public User user;
        public AccountInfo account;
    }

    public static class User {
        public long id;
        public String fullName, phone, email, ekycStatus;
    }

    public static class AccountInfo {
        public String accountNo, status;
        public long balance;
    }

    // ---------- OTP ----------
    public static class OtpReq {
        public String purpose, email, phone, newEmail, newPhone;

        public static OtpReq of(String purpose) {
            OtpReq r = new OtpReq();
            r.purpose = purpose;
            return r;
        }
    }

    public static class OtpSent {
        public String otpId, target;
        public int expiresIn, resendIn;
    }

    public static class OtpVerifyReq {
        public String otpId, code;

        public OtpVerifyReq(String otpId, String code) {
            this.otpId = otpId;
            this.code = code;
        }
    }

    public static class OtpVerified {
        public String verifyToken, purpose;
    }

    public static class RegisterReq {
        public String verifyToken, fullName, phone, email, password, pin, deviceName;
    }

    public static class ResetPasswordReq {
        public String verifyToken, newPassword;

        public ResetPasswordReq(String verifyToken, String newPassword) {
            this.verifyToken = verifyToken;
            this.newPassword = newPassword;
        }
    }

    public static class VerifyTokenReq {
        public String verifyToken;

        public VerifyTokenReq(String verifyToken) {
            this.verifyToken = verifyToken;
        }
    }

    // ---------- Hồ sơ ----------
    public static class Profile {
        public long id;
        public String fullName, phone, email, dob, gender, idNumberMasked, idIssued, address, ekycStatus, createdAt;
        public boolean hasPin;
        public AccountInfo account;
    }

    public static class PasswordCheckReq {
        public String password;

        public PasswordCheckReq(String password) {
            this.password = password;
        }
    }

    public static class ChangePasswordReq {
        public String verifyToken, faceToken, currentPassword, newPassword;

        public ChangePasswordReq(String verifyToken, String faceToken, String currentPassword, String newPassword) {
            this.verifyToken = verifyToken;
            this.faceToken = faceToken;
            this.currentPassword = currentPassword;
            this.newPassword = newPassword;
        }
    }

    public static class ChangePasswordRes {
        public boolean ok;
        public int otherDevicesLoggedOut;
    }

    public static class PinReq {
        public String pin;

        public PinReq(String pin) {
            this.pin = pin;
        }
    }

    public static class PinToken {
        public String pinToken;
    }

    public static class PinTokenReq {
        public String pinToken;
        /** Thanh toán bằng thẻ tín dụng thay vì tài khoản (null = trừ tài khoản thanh toán). */
        public Long cardId;

        public PinTokenReq(String pinToken) {
            this.pinToken = pinToken;
        }

        public PinTokenReq(String pinToken, Long cardId) {
            this.pinToken = pinToken;
            this.cardId = cardId;
        }
    }

    public static class ChangePinReq {
        public String currentPin, newPin;

        public ChangePinReq(String currentPin, String newPin) {
            this.currentPin = currentPin;
            this.newPin = newPin;
        }
    }

    public static class Limits {
        public long perTransaction, daily, effectiveDaily, usedToday, minDaily, maxDaily, faceThreshold;
        public String ekycStatus;
    }

    public static class LimitsReq {
        public long daily;
        public String pinToken;

        public LimitsReq(long daily, String pinToken) {
            this.daily = daily;
            this.pinToken = pinToken;
        }
    }

    public static class SessionInfo {
        public String id, deviceName, ip, createdAt, lastUsedAt;
        public boolean current;
    }

    public static class EkycStatus {
        public String ekycStatus;
        public EkycRequest request;
    }

    public static class EkycRequest {
        public long id;
        public String status, reason, createdAt, reviewedAt;
    }

    // ---------- Trang chủ / chuyển tiền ----------
    public static class Home {
        public User user;
        public AccountInfo account;
        public List<Transaction> recentTransactions;
        public int unreadNotifications;
    }

    public static class Lookup {
        public String bankCode, accountNo, name;
        public boolean isOwn;
    }

    public static class TransferReq {
        public String bankCode, accountNo, note, pinToken, idempotencyKey;
        public long amount;
        public boolean faceVerified;
        public String faceToken;      // bắt buộc khi trên 10 triệu, lấy từ POST /face/verify
    }

    public static class TxResult {
        public Transaction transaction;
        public long balance;
        public boolean duplicated;
    }

    public static class TxPage {
        public List<Transaction> items;
        public boolean hasMore;
        public Long nextBefore;
    }

    public static class Summary {
        public String month;
        public long totalIn, totalOut;
        public int countIn, countOut;
        public List<CategoryTotal> categories;
    }

    public static class CategoryTotal {
        public String category;
        public long total;
        public int count;
    }

    public static class CategoryReq {
        public String category;

        public CategoryReq(String category) {
            this.category = category;
        }
    }

    public static class Recipient implements Serializable {
        public Long id;
        public String name, accountNo, bankCode;

        public Recipient() {}

        public Recipient(String accountNo, String bankCode) {
            this.accountNo = accountNo;
            this.bankCode = bankCode;
        }
    }

    public static class Notification {
        public long id;
        public String type, title, body, icon, createdAt;
        public Long txId;
        public boolean read;
    }

    public static class NotificationPage {
        public List<Notification> items;
        public int unread;
    }

    // ---------- Thanh toán ----------
    public static class Bill {
        public long id, amount;
        public String service, serviceName, provider, customerCode, holderName, address, period,
                usageLabel, usage, dueDate, paidAt;
        public boolean paid;
    }

    public static class BillPayRes {
        public Transaction transaction;      // null khi trả bằng thẻ tín dụng
        public CardTx cardTransaction;
        public Bill bill;
        public long balance;
        public Cashback reward;              // null nếu không có ưu đãi hoàn tiền nào áp dụng
    }

    /** Đăng ký tự động thanh toán hoá đơn của 1 mã khách hàng. */
    public static class Autopay {
        public String service, serviceName, customerCode, lastResult, lastRunAt;
        public boolean enabled;
    }

    public static class AutopayReq {
        public String service, customerCode;
        public boolean enabled;

        public AutopayReq(String service, String customerCode, boolean enabled) {
            this.service = service;
            this.customerCode = customerCode;
            this.enabled = enabled;
        }
    }

    public static class RecentPhone {
        public String phone, carrier;
    }

    public static class TopupReq {
        public String phone, pinToken;
        public long amount;
        public Long cardId;

        public TopupReq(String phone, long amount, String pinToken, Long cardId) {
            this.phone = phone;
            this.amount = amount;
            this.pinToken = pinToken;
            this.cardId = cardId;
        }
    }

    public static class TopupRes {
        public Transaction transaction;      // null khi trả bằng thẻ tín dụng
        public CardTx cardTransaction;
        public long balance, faceValue, price, discount;
        public String phone, carrier;
        public Cashback reward;              // null nếu không có ưu đãi hoàn tiền nào áp dụng
    }

    // ---------- Tiết kiệm ----------
    public static class Savings implements Serializable {
        public String code, status, openedAt, maturityAt, closedAt;
        public int months;
        public double rate;
        public long amount, expectedInterest, payoutNow, interestPaid;
        public int monthsPaid, renewals;
        public boolean monthlyInterest, autoRenew;
    }

    public static class SavingsReq {
        public int months;
        public long amount;
        public boolean monthlyInterest, autoRenew;
        public String pinToken;
    }

    public static class SavingsRes {
        public Savings savings;
        public Transaction transaction;
        public long balance;
    }

    // ---------- Phân tích chi tiêu ----------
    public static class Insights {
        public int month, year, today, daysLeft;
        public long spent, income, budget, average3Months;
        public List<Insight> items;
    }

    public static class Insight {
        public String kind, title, desc;   // kind: trend | check | savings
    }

    public static class Question {
        public String question;

        public Question(String question) {
            this.question = question;
        }
    }

    public static class Answer {
        public String answer, source;
    }

    // ---------- Thẻ ----------
    public static class Card {
        public long id;
        public String product, name, numberMasked, last4, expiry, status, lockedBy, createdAt;
        public boolean credit, physical, online, atm, contactless, hasPin;
        public long creditLimit, creditUsed, creditAvailable;
    }

    /** Giao dịch thẻ tín dụng: purchase (chi tiêu) | payment (trả nợ) | interest (lãi) | fee (phí chậm trả). */
    public static class CardTx {
        public long id, amount, balanceAfter, creditAvailable;
        public String code, kind, merchant, note, createdAt, last4;
    }

    public static class CardStatement {
        public long id, opening, spending, payments, charges, balance, minDue, paid, remaining, minRemaining;
        public String periodFrom, periodTo, dueDate, status;   // due | partial | paid | overdue | closed
    }

    public static class CreditSummary {
        public long cardId, limit, used, available, unbilled;
        public String last4, nextClosing, nextDue;
        public double apr, minRate;
        public int closingDay, dueDay;
        public CardStatement statement;      // sao kê gần nhất, null nếu chưa có
        public List<CardStatement> statements;
        public List<CardTx> transactions;
    }

    public static class RepayRes {
        public Transaction transaction;
        public long balance;
        public CreditSummary credit;
    }

    public static class CreditApplication {
        public String code, status, reason, createdAt, reviewedAt;
        public long income, requestedLimit;
        public Long approvedLimit;
    }

    public static class CardList {
        public List<Card> cards;
        public CreditApplication creditApplication;
    }

    public static class CardRes {
        public Card card;
    }

    public static class OpenCardReq {
        public String product, pinToken;
        public boolean physical;

        public OpenCardReq(String product, boolean physical, String pinToken) {
            this.product = product;
            this.physical = physical;
            this.pinToken = pinToken;
        }
    }

    public static class CardSettingsReq {
        public Boolean online, atm, contactless;
    }

    public static class CardNumber {
        public String number, cvv, expiry;
    }

    public static class CardPinReq {
        public String cardPin, pinToken;

        public CardPinReq(String cardPin, String pinToken) {
            this.cardPin = cardPin;
            this.pinToken = pinToken;
        }
    }

    public static class CreditReq {
        public long income, requestedLimit;
        public String incomeSource, job;
        public List<Long> documentIds;
    }

    /** Giấy tờ đã tải lên máy chủ (sao kê lương, hợp đồng lao động...). */
    public static class Document implements Serializable {
        public long id, size;
        public String kind, kindName, name, mime, createdAt;
    }

    // ---------- Trợ lý AI ----------
    public static class AssistantTurn {
        public String role, text;   // role: "user" | "bot"

        public AssistantTurn(String role, String text) {
            this.role = role;
            this.text = text;
        }
    }

    public static class AssistantReq {
        public String message;
        public List<AssistantTurn> history;

        public AssistantReq(String message, List<AssistantTurn> history) {
            this.message = message;
            this.history = history;
        }
    }

    public static class AssistantAction {
        public String key, label;
    }

    public static class AssistantRes {
        public long id;
        public String answer, source;   // source: openrouter | gemini | rules
        public List<AssistantAction> actions;
    }

    public static class AssistantFeedback {
        public long id;
        public boolean helpful;

        public AssistantFeedback(long id, boolean helpful) {
            this.id = id;
            this.helpful = helpful;
        }
    }

    // ---------- Ưu đãi ----------
    public static class Promotion implements Serializable {
        public long id;
        public String code, title, summary, body, category, categoryName, startsOn, endsOn, status;
        public PromoReward reward;           // null: chương trình chỉ để thông báo, không hoàn tiền
    }

    /** GET /loans/products: danh mục sản phẩm vay đang nhận hồ sơ (ngân hàng quản lý trên web nội bộ). */
    public static class LoanProductList {
        public List<LoanProduct> products;
    }

    public static class LoanProduct {
        public String key, kind, name;       // kind: consumer | business
        public double rate;
        public int[] terms;
        public long min, max;
    }

    /** Mức hoàn tiền của 1 chương trình ưu đãi. */
    public static class PromoReward implements Serializable {
        public String applyTo, applyToName;  // loại thanh toán được hoàn (bill, electric, topup...) và tên hiển thị
        public double percent;
        public long maxPerTx;
        public int perCustomer;
    }

    /** Khoản tiền được hoàn ngay sau 1 lần thanh toán (server tự tính theo chương trình đang chạy). */
    public static class Cashback {
        public long amount;
        public String code, title, txCode;
    }

    public static class CreditRes {
        public CreditApplication application;
    }

    // ---------- Vay ----------
    public static class LoanRow implements Serializable {
        public int index;
        public String dueDate;
        public long principal, interest, total;
        public boolean paid;
    }

    public static class Loan implements Serializable {
        public String code, product, productName, method, purpose, status, reason, firstDue, createdAt, disbursedAt, closedAt, collateral;
        public long amount, paidPrincipal, paidInterest, remainingPrincipal, settleAmount;
        public int months, paidPeriods;
        public double rate;
        public boolean autoDebit, overdue;
        public long lateFee;        // lãi phạt của kỳ đang quá hạn
        public int overdueDays;
        public LoanRow next;
        public List<LoanRow> schedule;
    }

    public static class LoanList {
        public List<Loan> items;
    }

    public static class Business {
        public String name, field, taxCode;
        public long revenue;
    }

    public static class LoanReq {
        public String product, method, purpose, job, collateral, verifyToken;
        public long amount, income;
        public int months;
        public Business business;
        public List<Long> documentIds;
    }

    public static class AutoDebitReq {
        public boolean autoDebit;

        public AutoDebitReq(boolean autoDebit) {
            this.autoDebit = autoDebit;
        }
    }

    // ---------- Ví điện tử ----------
    public static class WalletLink {
        public String wallet, name, walletPhone, linkedAt;
        public long dailyLimit, usedToday;
        public boolean enabled;
    }

    public static class WalletInfo {
        public List<WalletLink> links;
        public List<Transaction> transactions;
        public List<Long> limits;
    }

    public static class WalletLinkRes {
        public WalletLink link;
    }

    public static class LinkWalletReq {
        public String wallet, pinToken, verifyToken;
        public long dailyLimit;

        public LinkWalletReq(String wallet, long dailyLimit, String pinToken) {
            this.wallet = wallet;
            this.dailyLimit = dailyLimit;
            this.pinToken = pinToken;
        }
    }

    public static class WalletUpdateReq {
        public Long dailyLimit;
        public Boolean enabled;
        public String pinToken;
    }

    public static class AmountPinReq {
        public long amount;
        public String pinToken;

        public AmountPinReq(long amount, String pinToken) {
            this.amount = amount;
            this.pinToken = pinToken;
        }
    }

    // ---------- Khuôn mặt ----------
    public static class FaceToken {
        public String faceToken;
        public boolean enrolled;
        public double score;
    }

    // ---------- Chat với nhân viên ----------
    public static class ChatMessage {
        public long id;
        public String sender, staffName, body, createdAt;
        public boolean hasImage;
    }

    public static class ChatPage {
        public List<ChatMessage> items;
        public String status;
    }

    public static class ChatReq {
        public String body;

        public ChatReq(String body) {
            this.body = body;
        }
    }

    // ---------- Tra soát giao dịch ----------
    public static class CaseEvent {
        public long id;
        public String actor, body, createdAt;
    }

    public static class Case {
        public String code, category, categoryName, description, status, statusName, resolution, dueAt, createdAt, resolvedAt, txCode;
        public long refundAmount, txAmount;
        public boolean open;
        public List<CaseEvent> events;
    }

    public static class CaseList {
        public List<Case> items;
    }

    public static class CaseReq {
        public long txId;
        public String category, description;

        public CaseReq(long txId, String category, String description) {
            this.txId = txId;
            this.category = category;
            this.description = description;
        }
    }

    // ---------- Thông báo đẩy ----------
    public static class DeviceReq {
        public String token;

        public DeviceReq(String token) {
            this.token = token;
        }
    }

    // ---------- Ngân hàng (VietQR) ----------
    public static class Bank {
        public String code, shortName, fullName, bin;
    }
}
