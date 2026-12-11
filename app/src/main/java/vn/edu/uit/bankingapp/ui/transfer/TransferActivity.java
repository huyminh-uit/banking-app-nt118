package vn.edu.uit.bankingapp.ui.transfer;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

import retrofit2.Call;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 20 (và 96): nhập thông tin chuyển tiền gồm ngân hàng nhận, số tài khoản, số tiền, nội dung.
 * Màn này KHÔNG chuyển tiền. Nó chỉ kiểm tra dữ liệu nhập, tra tên người nhận rồi gói lại thành TransferRequest
 * đưa sang ConfirmTransferActivity. Mọi kiểm tra ở đây (số dư, tối thiểu 10.000đ) chỉ để báo lỗi sớm cho người
 * dùng, server vẫn kiểm tra lại hết khi nhận lệnh.
 */
public class TransferActivity extends AppCompatActivity {

    public static final long FACE_LIMIT = 10_000_000;   // trên mức này phải xác thực khuôn mặt
    private static final long MIN_AMOUNT = 10_000;
    private static final String EXTRA_PREFILL = "prefill";

    /** Mở màn chuyển tiền, có thể điền sẵn (từ QR, danh bạ, "Chuyển lại"). */
    public static void open(Context c, @Nullable TransferRequest prefill) {
        Intent i = new Intent(c, TransferActivity.class);
        if (prefill != null) i.putExtra(EXTRA_PREFILL, prefill);
        c.startActivity(i);
    }

    /** Ngân hàng nhận đang chọn, mặc định là chính Banking App (chuyển nội bộ). */
    private Banks.Bank bank = Banks.INTERNAL;
    /** Tên chủ tài khoản nhận do server trả về. Còn null nghĩa là chưa tra được tên, nút Tiếp tục bị khoá. */
    private String receiverName = null;
    /**
     * Cờ chặn vòng lặp: code tự sửa chữ trong ô (thêm dấu cách, dấu chấm) cũng làm TextWatcher chạy lại, nên lúc
     * đang tự sửa thì bỏ qua.
     */
    private boolean formatting = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Lệnh tra tên đang chờ 0,4 giây và request tra tên đang bay. Gõ thêm số thì huỷ cả hai rồi hẹn lại. */
    private Runnable pendingLookup;
    private Call<Dto.Lookup> lookupCall;

    private TextView tvBankTile, tvBankName, tvBankTag, tvReceiver, tvFromBalance;
    private TextInputLayout tilAmount;
    private TextInputEditText edtAccount, edtAmount, edtNote;
    private MaterialButton btnContinue;

    // Chọn người từ danh bạ (màn 21) rồi nhận kết quả về
    private final ActivityResultLauncher<Intent> pickContact = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Dto.Recipient r = (Dto.Recipient)
                            result.getData().getSerializableExtra(ContactsActivity.EXTRA_RESULT);
                    if (r != null) fillRecipient(r.bankCode, r.accountNo);
                }
            });

    // Chuyển xong (màn 24) thì đóng luôn màn này
    private final ActivityResultLauncher<Intent> confirm = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) finish();
            });

    /**
     * Dựng màn hình theo từng khối: tài khoản nguồn, người nhận gần đây, ngân hàng, số tài khoản, số tiền, nội
     * dung. Cuối cùng điền sẵn nếu được mở từ QR / danh bạ / nút "Chuyển lại".
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_transfer);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Chuyển tiền");

        ImageButton btnHistory = findViewById(R.id.btnTopAction);
        btnHistory.setImageResource(R.drawable.ic_history);
        btnHistory.setContentDescription("Lịch sử chuyển tiền");
        btnHistory.setVisibility(View.VISIBLE);
        btnHistory.setOnClickListener(v -> SubScreenActivity.open(this, SubScreenActivity.SCREEN_HISTORY));

        tvBankTile = findViewById(R.id.tvBankTile);
        tvBankName = findViewById(R.id.tvBankName);
        tvBankTag = findViewById(R.id.tvBankTag);
        tvReceiver = findViewById(R.id.tvReceiver);
        tilAmount = findViewById(R.id.tilAmount);
        edtAccount = findViewById(R.id.edtAccount);
        edtAmount = findViewById(R.id.edtAmount);
        edtNote = findViewById(R.id.edtNote);
        btnContinue = findViewById(R.id.btnContinue);

        // ----- Từ tài khoản -----
        ((TextView) findViewById(R.id.tvFromAccount)).setText(AccountStore.accountDisplay());
        tvFromBalance = findViewById(R.id.tvFromBalance);
        showBalance();
        // Hiện số dư đang nhớ trên máy trước cho nhanh, rồi hỏi server lấy số mới nhất (có thể vừa nhận tiền)
        AccountStore.refresh(this, () -> {
            showBalance();
            validate();
        });
        findViewById(R.id.cardFrom).setOnClickListener(v -> toast("Bạn đang có 1 tài khoản thanh toán"));

        // ----- Người nhận gần đây (lấy từ lịch sử chuyển tiền, chưa có thì lấy danh bạ) -----
        findViewById(R.id.tvContacts).setOnClickListener(v -> openContacts());
        LinearLayout recentRow = findViewById(R.id.recentRow);
        addAddButton(recentRow);
        Api.call(this, Api.get().recentRecipients(), recent -> {
            if (!recent.isEmpty()) {
                showRecent(recentRow, recent);
            } else {
                Api.call(this, Api.get().recipients(), saved -> showRecent(recentRow, saved), e -> { });
            }
        }, e -> { });

        // ----- Ngân hàng -----
        findViewById(R.id.cardBank).setOnClickListener(v ->
                BankPickerSheet.show(this, bank.code, picked -> {
                    bank = picked;
                    bindBank();
                    lookup();
                }));

        // ----- Số tài khoản: tự cách 4 số, tự tra tên -----
        edtAccount.addTextChangedListener(new SimpleWatcher(s -> {
            if (formatting) return;
            formatting = true;
            String d = Ui.digits(s);
            if (d.length() > 19) d = d.substring(0, 19);
            s.replace(0, s.length(), Ui.groupAccount(d));
            edtAccount.setSelection(edtAccount.length());
            formatting = false;
            lookup();
        }));

        // ----- Số tiền: tự thêm dấu chấm -----
        edtAmount.addTextChangedListener(new SimpleWatcher(s -> {
            if (formatting) return;
            formatting = true;
            String d = Ui.digits(s);
            if (d.length() > 12) d = d.substring(0, 12);
            s.replace(0, s.length(), d.isEmpty() ? "" : Format.money(Long.parseLong(d)));
            edtAmount.setSelection(edtAmount.length());
            formatting = false;
            validate();
        }));

        ChipGroup chips = findViewById(R.id.chipAmounts);
        for (int i = 0; i < chips.getChildCount(); i++) {
            Chip chip = (Chip) chips.getChildAt(i);
            chip.setOnClickListener(v -> edtAmount.setText(chip.getText()));
        }

        // ----- Nội dung -----
        edtNote.setText(Ui.norm(AccountStore.ownerName()).toUpperCase(Ui.VI) + " chuyen tien");
        edtNote.addTextChangedListener(new SimpleWatcher(s -> validate()));

        btnContinue.setOnClickListener(v -> goConfirm());

        // ----- Điền sẵn nếu được mở từ QR / danh bạ / chuyển lại -----
        TransferRequest pre = (TransferRequest) getIntent().getSerializableExtra(EXTRA_PREFILL);
        if (pre != null) {
            bank = Banks.find(pre.bankCode);
            edtAccount.setText(pre.accountNo);
            if (pre.amount > 0) edtAmount.setText(String.valueOf(pre.amount));
            if (pre.note != null && !pre.note.isEmpty()) edtNote.setText(pre.note);
        }

        bindBank();
        lookup();
    }

    /** Dòng "Số dư: ..." dưới tài khoản nguồn. */
    private void showBalance() {
        tvFromBalance.setText("Số dư: " + Format.money(AccountStore.balance()) + " VND");
    }

    /** Hàng "người nhận gần đây": tối đa 3 người, sau cùng là nút Thêm (mở danh bạ). */
    private void showRecent(LinearLayout row, List<Dto.Recipient> list) {
        row.removeAllViews();
        for (int i = 0; i < list.size() && i < 3; i++) addRecent(row, list.get(i));
        addAddButton(row);
    }

    /** 1 ô tròn chữ cái đầu + tên gọi. Bấm vào thì điền luôn ngân hàng và số tài khoản của người đó. */
    private void addRecent(LinearLayout row, Dto.Recipient r) {
        View item = getLayoutInflater().inflate(R.layout.item_recent, row, false);
        TextView avatar = item.findViewById(R.id.tvAvatar);
        avatar.setText(Ui.initials(r.name));
        avatar.setBackgroundTintList(Ui.tint(this, Ui.avatarColor(r.name)));
        ((TextView) item.findViewById(R.id.tvLabel)).setText(shortName(r.name));
        item.setOnClickListener(v -> fillRecipient(r.bankCode, r.accountNo));
        row.addView(item);
    }

    /** Ô "+ Thêm" ở cuối hàng, mở danh bạ người nhận. */
    private void addAddButton(LinearLayout row) {
        View item = getLayoutInflater().inflate(R.layout.item_recent, row, false);
        TextView avatar = item.findViewById(R.id.tvAvatar);
        avatar.setText("+");
        avatar.setTextSize(24);
        avatar.setTextColor(Ui.color(this, R.color.primary));
        avatar.setBackgroundTintList(Ui.tint(this, R.color.primary_soft));
        ((TextView) item.findViewById(R.id.tvLabel)).setText("Thêm");
        item.setOnClickListener(v -> openContacts());
        row.addView(item);
    }

    /** "PHẠM BẢO DUY" -> "Duy" */
    private String shortName(String name) {
        String[] p = name.trim().split("\\s+");
        String last = p[p.length - 1].toLowerCase(Ui.VI);
        return Character.toUpperCase(last.charAt(0)) + last.substring(1);
    }

    /** Mở danh bạ ở chế độ chọn (màn 21), kết quả về pickContact. */
    private void openContacts() {
        pickContact.launch(ContactsActivity.pickIntent(this));
    }

    /**
     * Điền người nhận đã chọn. Gán số tài khoản vào ô sẽ tự kích hoạt tra tên qua TextWatcher, không cần gọi
     * lookup() ở đây.
     */
    private void fillRecipient(String bankCode, String accountDigits) {
        bank = Banks.find(bankCode);
        bindBank();
        edtAccount.setText(accountDigits);
        edtAmount.requestFocus();
    }

    /** Vẽ lại ô ngân hàng: biểu tượng, tên viết tắt và nhãn "nội bộ" nếu là Banking App. */
    private void bindBank() {
        BankPickerSheet.bindTile(this, tvBankTile, bank);
        tvBankName.setText(bank.shortName);
        tvBankTag.setVisibility(bank.isInternal() ? View.VISIBLE : View.GONE);
    }

    /**
     * Tra tên chủ tài khoản (GET /accounts/lookup). Chạy lại mỗi khi đổi ngân hàng hoặc đổi số tài khoản.
     * - Chưa đủ 6 số thì chưa tra.
     * - Không tra ngay từng phím: hẹn 0,4 giây, người dùng gõ tiếp thì huỷ hẹn cũ, để khỏi bắn hàng chục request
     * khi gõ 1 số tài khoản.
     * - Kết quả về chậm mà người dùng đã sửa số khác thì bỏ, tránh hiện tên của số cũ cho số mới.
     * - Không cho chuyển cho chính mình.
     */
    private void lookup() {
        String d = Ui.digits(edtAccount.getText());
        receiverName = null;
        if (pendingLookup != null) handler.removeCallbacks(pendingLookup);
        if (lookupCall != null) lookupCall.cancel();

        if (d.length() < 6) {
            tvReceiver.setVisibility(View.GONE);
            validate();
            return;
        }
        if (bank.isInternal() && d.equals(AccountStore.accountNo())) {
            showReceiver("Đây là tài khoản của bạn", false);
            validate();
            return;
        }
        showReceiver("Đang tra cứu tên người nhận…", true);
        tvReceiver.setTextColor(Ui.color(this, R.color.text_secondary));
        validate();

        Banks.Bank b = bank;
        pendingLookup = () -> {
            lookupCall = Api.get().lookup(b.code, d);
            Api.call(this, lookupCall, r -> {
                // Người dùng đã sửa số khác trong lúc chờ thì bỏ kết quả cũ
                if (!d.equals(Ui.digits(edtAccount.getText())) || b != bank) return;
                if (r.isOwn) {
                    showReceiver("Đây là tài khoản của bạn", false);
                } else {
                    receiverName = r.name;
                    showReceiver("✓  " + r.name, true);
                }
                validate();
            }, e -> {
                if (!d.equals(Ui.digits(edtAccount.getText())) || b != bank) return;
                showReceiver(e.message, false);
                validate();
            });
        };
        handler.postDelayed(pendingLookup, 400);
    }

    /**
     * Dòng kết quả tra tên dưới ô số tài khoản: xanh là tìm thấy, đỏ là lỗi (không tồn tại, tài khoản của chính
     * mình...).
     */
    private void showReceiver(String text, boolean ok) {
        tvReceiver.setVisibility(View.VISIBLE);
        tvReceiver.setText(text);
        tvReceiver.setTextColor(Ui.color(this, ok ? R.color.success : R.color.danger));
    }

    /** Số tiền đang nhập, đã bỏ dấu chấm. Ô trống trả 0. */
    private long amount() {
        String d = Ui.digits(edtAmount.getText());
        return d.isEmpty() ? 0 : Long.parseLong(d);
    }

    /** Nội dung chuyển khoản đã cắt khoảng trắng 2 đầu. */
    private String note() {
        return edtNote.getText() == null ? "" : edtNote.getText().toString().trim();
    }

    /**
     * Kiểm tra lại toàn bộ form sau mỗi thay đổi và quyết định bật / tắt nút Tiếp tục. Điều kiện bật: đã tra được
     * tên người nhận, số tiền từ 10.000đ và không vượt số dư, có nội dung.
     * Trên 10 triệu không phải lỗi, chỉ nhắc trước là bước sau cần quét khuôn mặt.
     */
    private void validate() {
        if (btnContinue == null) return;
        long a = amount();

        String error = null, helper = null;
        if (a > AccountStore.balance()) {
            error = "Số dư không đủ (khả dụng " + Format.money(AccountStore.balance()) + " VND)";
        } else if (a > 0 && a < MIN_AMOUNT) {
            error = "Số tiền tối thiểu " + Format.money(MIN_AMOUNT) + " VND";
        } else if (a > FACE_LIMIT) {
            helper = "Trên 10 triệu: cần xác thực khuôn mặt ở bước sau";
        }
        tilAmount.setError(error);
        tilAmount.setHelperText(helper);

        btnContinue.setEnabled(receiverName != null && error == null
                && a >= MIN_AMOUNT && !note().isEmpty());
    }

    /** Huỷ lệnh tra tên đang hẹn và request đang bay để không trả kết quả về màn đã đóng. */
    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (lookupCall != null) lookupCall.cancel();
        super.onDestroy();
    }

    /**
     * Gói dữ liệu đã nhập sang màn xác nhận. Màn xác nhận trả RESULT_OK (chuyển xong hoặc đã sang màn kết quả) thì
     * màn này tự đóng theo.
     */
    private void goConfirm() {
        TransferRequest req = new TransferRequest();
        req.bankCode = bank.code;
        req.accountNo = Ui.digits(edtAccount.getText());
        req.receiverName = receiverName;
        req.amount = amount();
        req.note = note();
        confirm.launch(ConfirmTransferActivity.intent(this, req));
    }

    /** Toast ngắn. */
    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    /**
     * TextWatcher rút gọn, chỉ cần viết phần afterTextChanged. Nhiều màn khác cũng dùng lại lớp này: new
     * TransferActivity.SimpleWatcher(s -> ...).
     */
    public static class SimpleWatcher implements TextWatcher {
        public interface After { void run(Editable s); }
        private final After after;
        public SimpleWatcher(After after) { this.after = after; }
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void afterTextChanged(Editable s) { after.run(s); }
    }
}
