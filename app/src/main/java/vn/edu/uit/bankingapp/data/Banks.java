package vn.edu.uit.bankingapp.data;

import java.util.Arrays;
import java.util.List;

import vn.edu.uit.bankingapp.R;

/** Ngân hàng nhận chuyển nhanh 24/7 (mã trùng bảng banks ở backend; màu dùng cho ô logo chữ). */
public final class Banks {

    public static class Bank {
        public final String code, shortName, fullName;
        public final int color, soft;

        Bank(String code, String shortName, String fullName, int color, int soft) {
            this.code = code;
            this.shortName = shortName;
            this.fullName = fullName;
            this.color = color;
            this.soft = soft;
        }

        public boolean isInternal() {
            return code.equals(INTERNAL_CODE);
        }

        /** Chữ hiện trong ô vuông: "B" cho app mình, mã ngân hàng cho bên ngoài. */
        public String tileText() {
            return isInternal() ? "B" : code;
        }
    }

    public static final String INTERNAL_CODE = "BAPP";

    public static final Bank INTERNAL = new Bank(INTERNAL_CODE, "Banking App",
            "Chuyển nội bộ · miễn phí, nhận ngay", R.color.white, R.color.primary);

    public static final List<Bank> OTHERS = Arrays.asList(
            new Bank("VCB", "Vietcombank", "Ngân hàng TMCP Ngoại thương Việt Nam", R.color.info, R.color.info_soft),
            new Bank("BIDV", "BIDV", "Ngân hàng TMCP Đầu tư và Phát triển Việt Nam", R.color.teal, R.color.teal_soft),
            new Bank("CTG", "VietinBank", "Ngân hàng TMCP Công Thương Việt Nam", R.color.info, R.color.info_soft),
            new Bank("TCB", "Techcombank", "Ngân hàng TMCP Kỹ Thương Việt Nam", R.color.danger, R.color.danger_soft),
            new Bank("MB", "MB Bank", "Ngân hàng TMCP Quân đội", R.color.primary, R.color.primary_soft),
            new Bank("ACB", "ACB", "Ngân hàng TMCP Á Châu", R.color.info, R.color.info_soft),
            new Bank("VPB", "VPBank", "Ngân hàng TMCP Việt Nam Thịnh Vượng", R.color.success, R.color.success_soft),
            new Bank("TPB", "TPBank", "Ngân hàng TMCP Tiên Phong", R.color.ai, R.color.ai_soft)
    );

    /** Mục "Gần đây" trong bảng chọn ngân hàng. */
    public static final List<Bank> RECENT = Arrays.asList(INTERNAL, OTHERS.get(0));

    private Banks() {}

    public static Bank find(String code) {
        if (code == null || code.equals(INTERNAL_CODE)) return INTERNAL;
        for (Bank b : OTHERS) if (b.code.equals(code)) return b;
        return INTERNAL;
    }
}
