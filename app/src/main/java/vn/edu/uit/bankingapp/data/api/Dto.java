package vn.edu.uit.bankingapp.data.api;

import java.io.Serializable;
import java.util.List;

import vn.edu.uit.bankingapp.data.model.Transaction;

/** Dữ liệu gửi lên / nhận về từ API (tên trường trùng với JSON). */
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
        public String verifyToken, currentPassword, newPassword;

        public ChangePasswordReq(String verifyToken, String currentPassword, String newPassword) {
            this.verifyToken = verifyToken;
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

        public PinTokenReq(String pinToken) {
            this.pinToken = pinToken;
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

    public static class EkycReq {
        public String idNumber, fullName, dob, gender, issuedDate, address;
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
        public Transaction transaction;
        public Bill bill;
        public long balance;
    }

    public static class RecentPhone {
        public String phone, carrier;
    }

    public static class TopupReq {
        public String phone, pinToken;
        public long amount;

        public TopupReq(String phone, long amount, String pinToken) {
            this.phone = phone;
            this.amount = amount;
            this.pinToken = pinToken;
        }
    }

    public static class TopupRes {
        public Transaction transaction;
        public long balance, faceValue, price, discount;
        public String phone, carrier;
    }

    // ---------- Tiết kiệm ----------
    public static class Savings implements Serializable {
        public String code, status, openedAt, maturityAt, closedAt;
        public int months;
        public double rate;
        public long amount, expectedInterest, payoutNow;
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
}
