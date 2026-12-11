package vn.edu.uit.bankingapp.utils;

import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;

/** Ô nhập tiền tự thêm dấu chấm: 50000000 -> 50.000.000. */
public final class MoneyInput {

    private MoneyInput() {}

    /**
     * Gắn vào 1 ô nhập để nó tự thêm dấu chấm khi gõ. onChange (có thể null) được gọi sau mỗi lần thay đổi.
     * Cờ busy chặn vòng lặp vì việc tự sửa chữ cũng kích hoạt lại TextWatcher. Giới hạn 13 chữ số cho vừa kiểu
     * long.
     */
    public static void attach(EditText edt, Runnable onChange) {
        edt.addTextChangedListener(new TextWatcher() {
            private boolean busy;

            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (busy) return;
                busy = true;
                String d = Ui.digits(s);
                if (d.length() > 13) d = d.substring(0, 13);
                String f = d.isEmpty() ? "" : Format.money(Long.parseLong(d));
                if (!f.equals(s.toString())) {
                    s.replace(0, s.length(), f);
                }
                busy = false;
                if (onChange != null) onChange.run();
            }
        });
    }

    /** Số tiền đang nhập (đã bỏ dấu chấm), ô trống trả 0. */
    public static long value(EditText edt) {
        String d = Ui.digits(edt.getText());
        if (d.isEmpty()) return 0;
        if (d.length() > 13) d = d.substring(0, 13);
        return Long.parseLong(d);
    }

    /** Điền sẵn 1 số tiền vào ô. */
    public static void set(EditText edt, long value) {
        edt.setText(Format.money(value));
        edt.setSelection(edt.length());
    }

    /** 30000000 -> "30 triệu", 1000000000 -> "1 tỷ" */
    public static String shortText(long value) {
        if (value >= 1_000_000_000L && value % 1_000_000_000L == 0) return (value / 1_000_000_000L) + " tỷ";
        return (value / 1_000_000) + " triệu";
    }
}
