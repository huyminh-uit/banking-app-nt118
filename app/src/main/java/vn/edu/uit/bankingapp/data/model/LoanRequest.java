package vn.edu.uit.bankingapp.data.model;

import java.io.Serializable;

/** Thông tin khoản vay đang đăng ký, truyền qua các màn 73 → 74/80 → 75/81. */
public class LoanRequest implements Serializable {
    public int type;              // Loans.CONSUMER / Loans.BUSINESS (loại hồ sơ)
    public String productKey;     // mã sản phẩm trên server (consumer, business, sp3...)
    public String purpose = "";
    public long amount;
    public int months;
    public boolean equalPayment;  // true = trả đều hằng tháng, false = dư nợ giảm dần
    public int collateral;        // vay kinh doanh: 0 tín chấp, 1 sổ tiết kiệm, 2 bất động sản
    public double rate;           // %/năm

    // Hồ sơ vay tiêu dùng (màn 74)
    public String job = "";
    public long income;
    public String reference = "";

    // Hồ sơ kinh doanh (màn 80)
    public String bizName = "";
    public String bizField = "";
    public String taxCode = "";
    public long revenue;

    // Mã các giấy tờ đã tải lên máy chủ (sao kê lương, hợp đồng, giấy đăng ký kinh doanh...)
    public java.util.ArrayList<Long> documentIds = new java.util.ArrayList<>();
}
