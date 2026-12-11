package vn.edu.uit.bankingapp.utils;

/** Đọc số tiền thành chữ tiếng Việt: 45000 -> "Bốn mươi lăm nghìn đồng". */
public final class MoneyWords {

    private static final String[] DIGITS = {
            "không", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín"};

    private MoneyWords() {}

    /** Đọc số tiền thành chữ, viết hoa chữ đầu và thêm "đồng". */
    public static String read(long amount) {
        String s = readNumber(amount);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1) + " đồng";
    }

    /**
     * Đọc 1 số bất kỳ. Tách phần tỷ ra đọc riêng (gọi lại chính hàm này, nên đọc được cả hàng nghìn tỷ), phần còn
     * lại chia 3 nhóm 3 chữ số: triệu, nghìn, đơn vị. Nhóm bằng 0 thì bỏ qua.
     * Biến started báo đã có nhóm lớn hơn đứng trước chưa. Nếu có thì nhóm sau phải đọc đủ 3 chữ số: 1.005.000 là
     * "một triệu KHÔNG TRĂM LINH năm nghìn" chứ không phải "một triệu năm nghìn".
     */
    private static String readNumber(long n) {
        if (n == 0) return "không";

        StringBuilder sb = new StringBuilder();
        long billions = n / 1_000_000_000L;
        long rest = n % 1_000_000_000L;
        if (billions > 0) sb.append(readNumber(billions)).append(" tỷ");

        int[] groups = {(int) (rest / 1_000_000), (int) (rest / 1000 % 1000), (int) (rest % 1000)};
        String[] units = {" triệu", " nghìn", ""};
        boolean started = billions > 0;
        for (int i = 0; i < groups.length; i++) {
            if (groups[i] == 0) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(readTriple(groups[i], started)).append(units[i]);
            started = true;
        }
        return sb.toString();
    }

    /** Đọc 3 chữ số. full = true khi phía trước đã có nhóm khác (phải đọc "không trăm", "lẻ"). */
    private static String readTriple(int n, boolean full) {
        int h = n / 100, t = n / 10 % 10, u = n % 10;
        StringBuilder sb = new StringBuilder();

        if (h > 0 || full) sb.append(DIGITS[h]).append(" trăm");

        if (t == 0) {
            if (u != 0 && sb.length() > 0) sb.append(" lẻ");
        } else if (t == 1) {
            sb.append(sb.length() > 0 ? " " : "").append("mười");
        } else {
            sb.append(sb.length() > 0 ? " " : "").append(DIGITS[t]).append(" mươi");
        }

        if (u != 0) {
            String word;
            if (u == 1 && t > 1) word = "mốt";
            else if (u == 5 && t > 0) word = "lăm";
            else word = DIGITS[u];
            sb.append(sb.length() > 0 ? " " : "").append(word);
        }
        return sb.toString();
    }
}
