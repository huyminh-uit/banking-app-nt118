package vn.edu.uit.bankingapp.ui.transfer;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 83: bảng chọn ngân hàng nhận, trượt lên từ dưới. */
public class BankPickerSheet {

    public interface OnPicked {
        void onPicked(Banks.Bank bank);
    }

    private final Context context;
    private final BottomSheetDialog dialog;
    private final LinearLayout bankList;
    private final String selectedCode;
    private final OnPicked callback;

    /** Mở bảng. selectedCode là ngân hàng đang chọn để đánh dấu tích. */
    public static void show(Context context, String selectedCode, OnPicked callback) {
        new BankPickerSheet(context, selectedCode, callback).dialog.show();
    }

    /** Dựng bảng trượt mở hết cỡ và gắn ô tìm kiếm. */
    private BankPickerSheet(Context context, String selectedCode, OnPicked callback) {
        this.context = context;
        this.selectedCode = selectedCode;
        this.callback = callback;

        View view = LayoutInflater.from(context).inflate(R.layout.sheet_bank_picker, null);
        dialog = new BottomSheetDialog(context);
        dialog.setContentView(view);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);
        // Bỏ nền trắng vuông mặc định để thấy góc bo của bg_sheet_top
        View parent = (View) view.getParent();
        if (parent != null) parent.setBackgroundColor(android.graphics.Color.TRANSPARENT);

        bankList = view.findViewById(R.id.bankList);
        view.findViewById(R.id.btnClose).setOnClickListener(v -> dialog.dismiss());

        EditText edtSearch = view.findViewById(R.id.edtBankSearch);
        edtSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { render(s.toString()); }
        });

        render("");
    }

    /** Chưa gõ gì thì hiện 2 nhóm: gần đây và tất cả. Có từ khoá thì hiện 1 danh sách kết quả phẳng. */
    private void render(String raw) {
        String q = Ui.norm(raw);
        bankList.removeAllViews();

        if (q.isEmpty()) {
            addHeader("GẦN ĐÂY");
            for (Banks.Bank b : Banks.RECENT) addRow(b);
            addHeader("TẤT CẢ NGÂN HÀNG · NAPAS 247");
            for (Banks.Bank b : Banks.OTHERS) addRow(b);
            return;
        }

        int found = 0;
        if (matches(Banks.INTERNAL, q)) { addRow(Banks.INTERNAL); found++; }
        for (Banks.Bank b : Banks.OTHERS) {
            if (matches(b, q)) { addRow(b); found++; }
        }
        if (found == 0) addHeader("Không tìm thấy ngân hàng phù hợp");
    }

    /** Tìm theo mã, tên viết tắt hoặc tên đầy đủ, không phân biệt dấu ("ngoai thuong" vẫn ra Vietcombank). */
    private boolean matches(Banks.Bank b, String q) {
        return Ui.norm(b.code + " " + b.shortName + " " + b.fullName).contains(q);
    }

    /** Tiêu đề nhóm chữ nhỏ in đậm. */
    private void addHeader(String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setLetterSpacing(0.06f);
        tv.setTextColor(Ui.color(context, R.color.text_muted));
        tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setPadding(Ui.dp(context, 20), Ui.dp(context, 16), Ui.dp(context, 20), Ui.dp(context, 4));
        bankList.addView(tv);
    }

    /** 1 dòng ngân hàng. Bấm vào thì báo về màn gọi và đóng bảng. */
    private void addRow(Banks.Bank b) {
        View row = LayoutInflater.from(context).inflate(R.layout.item_bank, bankList, false);
        bindTile(context, row.findViewById(R.id.tvTile), b);
        ((TextView) row.findViewById(R.id.tvName)).setText(b.shortName);

        TextView sub = row.findViewById(R.id.tvSub);
        sub.setText(b.fullName);
        if (b.isInternal()) sub.setTextColor(Ui.color(context, R.color.success));

        row.findViewById(R.id.ivCheck).setVisibility(b.code.equals(selectedCode) ? View.VISIBLE : View.GONE);
        row.setOnClickListener(v -> {
            callback.onPicked(b);
            dialog.dismiss();
        });
        bankList.addView(row);
    }

    /** Tô ô vuông của ngân hàng (dùng chung cho màn Chuyển tiền). */
    static void bindTile(Context c, TextView tile, Banks.Bank b) {
        tile.setText(b.tileText());
        tile.setBackgroundTintList(Ui.tint(c, b.soft));
        tile.setTextColor(Ui.color(c, b.color));
        tile.setTextSize(b.isInternal() ? 16 : 11);
    }
}
