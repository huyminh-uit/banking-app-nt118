package vn.edu.uit.bankingapp.data.model;

import java.io.Serializable;

/** Thông tin một lệnh chuyển tiền, truyền qua các màn 20 → 22 → 24. */
public class TransferRequest implements Serializable {
    public String bankCode = "";
    public String accountNo = "";     // chỉ chữ số, vd "1122334455"
    public String receiverName = "";
    public long amount = 0;
    public String note = "";
    public boolean faceVerified = false;
}
