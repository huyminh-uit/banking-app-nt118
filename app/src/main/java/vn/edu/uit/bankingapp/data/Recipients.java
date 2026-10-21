package vn.edu.uit.bankingapp.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Người nhận đã lưu + tra cứu tên chủ tài khoản (dữ liệu mẫu). */
public final class Recipients {

    public static class Recipient implements Serializable {
        public final String name, accountNo, bankCode; // accountNo chỉ chữ số

        public Recipient(String name, String accountNo, String bankCode) {
            this.name = name;
            this.accountNo = accountNo;
            this.bankCode = bankCode;
        }
    }

    // Tài khoản "có thật" trong hệ thống mẫu: mã NH + số TK -> tên chủ TK
    private static final Map<String, String> DIRECTORY = new HashMap<>();

    static {
        DIRECTORY.put("BAPP:5566778890", "PHẠM BẢO DUY");
        DIRECTORY.put("BAPP:1122334455", "THÁI HOÀNG NHI");
        DIRECTORY.put("BAPP:1029384756", "VƯƠNG HUY MINH");
        DIRECTORY.put("VCB:1023456789", "TRẦN THỊ MAI");
        DIRECTORY.put("MB:0909123456", "LÊ QUỐC BẢO");
        DIRECTORY.put("TCB:1903668899", "NGUYỄN MINH KHOA");
    }

    private static final String PREFS = "recipients";
    private static final String KEY_SAVED = "saved";

    private Recipients() {}

    /** Tra tên chủ tài khoản, không có thì trả về null. */
    public static String lookup(String bankCode, String accountDigits) {
        return DIRECTORY.get(bankCode + ":" + accountDigits);
    }

    /** 2 người có sẵn + những người đã bấm "Lưu người nhận". */
    public static List<Recipient> saved(Context c) {
        List<Recipient> list = new ArrayList<>();
        list.add(new Recipient("PHẠM BẢO DUY", "5566778890", Banks.INTERNAL_CODE));
        list.add(new Recipient("THÁI HOÀNG NHI", "1122334455", Banks.INTERNAL_CODE));

        for (String s : prefs(c).getStringSet(KEY_SAVED, new HashSet<>())) {
            String[] p = s.split("\\|");
            if (p.length == 3 && !isSaved(list, p[1], p[2])) list.add(new Recipient(p[0], p[1], p[2]));
        }
        return list;
    }

    public static boolean isSaved(Context c, String accountNo, String bankCode) {
        return isSaved(saved(c), accountNo, bankCode);
    }

    public static void save(Context c, Recipient r) {
        Set<String> set = new HashSet<>(prefs(c).getStringSet(KEY_SAVED, new HashSet<>()));
        set.add(r.name + "|" + r.accountNo + "|" + r.bankCode);
        prefs(c).edit().putStringSet(KEY_SAVED, set).apply();
    }

    private static boolean isSaved(List<Recipient> list, String accountNo, String bankCode) {
        for (Recipient r : list) {
            if (r.accountNo.equals(accountNo) && r.bankCode.equals(bankCode)) return true;
        }
        return false;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
