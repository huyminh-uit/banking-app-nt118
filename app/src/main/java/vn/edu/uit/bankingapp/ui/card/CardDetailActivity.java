package vn.edu.uit.bankingapp.ui.card;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.ui.NoticeDialog;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 70: chi tiết thẻ, khoá/mở thẻ và các quyền thanh toán, đổi PIN thẻ, báo mất thẻ. */
public class CardDetailActivity extends AppCompatActivity {

    public static void open(Context c, String key) {
        c.startActivity(new Intent(c, CardDetailActivity.class).putExtra(CardProductActivity.EXTRA_KEY, key));
    }

    private static final long SHOW_NUMBER_MS = 30_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Cards.Type type;
    private CardFaceView face;
    private TextView tvNumber;
    private ImageButton btnEye;
    private boolean full = false;
    private boolean reverting = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_card_detail);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Chi tiết thẻ");

        String key = getIntent().getStringExtra(CardProductActivity.EXTRA_KEY);
        type = Cards.get(key == null ? Cards.NAPAS : key);
        face = findViewById(R.id.cardFace);
        face.setType(type);
        tvNumber = findViewById(R.id.tvNumber);
        btnEye = findViewById(R.id.btnEye);
        btnEye.setOnClickListener(v -> toggleNumber());

        bindRows();
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Lấy trạng thái mới nhất (nhân viên ngân hàng có thể vừa khoá / mở khoá thẻ)
        Cards.refresh(this, () -> {
            if (isFinishing()) return;
            if (Cards.card(type.key) == null) {
                finish();
                return;
            }
            bindRows();
            render();
        });
    }

    private void bindRows() {
        LinearLayout rows = findViewById(R.id.rows);
        rows.removeAllViews();
        Dto.Card card = Cards.card(type.key);
        Ui.addRow(getLayoutInflater(), rows, "Chủ thẻ", Ui.norm(AccountStore.ownerName()).toUpperCase(Ui.VI));
        Ui.addRow(getLayoutInflater(), rows, "Hiệu lực đến", Cards.expiry(type.key));
        Ui.addRow(getLayoutInflater(), rows, "Tài khoản liên kết", AccountStore.accountDisplay());
        if (type.credit && card != null) {
            Ui.addRow(getLayoutInflater(), rows, "Hạn mức tín dụng", Format.money(card.creditLimit) + " VND");
            Ui.addRow(getLayoutInflater(), rows, "Còn được chi tiêu", Format.money(card.creditAvailable) + " VND");
        } else {
            Ui.addRow(getLayoutInflater(), rows, "Hạn mức thanh toán", Format.money(Cards.DEBIT_DAILY_LIMIT) + " VND/ngày");
        }
        Ui.addRow(getLayoutInflater(), rows, "Loại thẻ", card != null && !card.physical ? "Thẻ phi vật lý" : "Thẻ vật lý");
    }

    /** Vẽ lại phần phụ thuộc trạng thái thẻ (khoá, báo mất). */
    private void render() {
        boolean lost = Cards.setting(this, type.key, Cards.SET_LOST);
        boolean locked = Cards.setting(this, type.key, Cards.SET_LOCKED);
        face.setLocked(locked || lost);
        face.setShowFull(full);
        tvNumber.setText(type.number(full));
        btnEye.setImageResource(full ? R.drawable.ic_eye_off : R.drawable.ic_eye);

        LinearLayout settings = findViewById(R.id.settings);
        settings.removeAllViews();
        addSwitch(settings, "Khoá thẻ tạm thời", "Mở lại bất cứ lúc nào", Cards.SET_LOCKED, lost);
        addSwitch(settings, "Thanh toán online", null, Cards.SET_ONLINE, lost || locked);
        addSwitch(settings, "Rút tiền tại ATM", null, Cards.SET_ATM, lost || locked);
        addSwitch(settings, "Thanh toán không chạm", null, Cards.SET_CONTACTLESS, lost || locked);

        LinearLayout menu = findViewById(R.id.menu);
        menu.removeAllViews();
        addMenu(menu, R.drawable.ic_lock, R.color.primary, R.color.primary_soft, "Đổi mã PIN thẻ",
                R.color.text_primary, lost ? null : this::changePin);
        addMenu(menu, R.drawable.ic_alert, R.color.danger, R.color.danger_soft,
                lost ? "Đã báo mất thẻ" : "Báo mất thẻ", R.color.danger, lost ? null : this::reportLost);
        if (lost) {
            addMenu(menu, R.drawable.ic_refresh, R.color.primary, R.color.primary_soft, "Cấp lại thẻ mới",
                    R.color.text_primary, this::reissue);
        }
    }

    private void addSwitch(LinearLayout parent, String title, String sub, String setting, boolean disabled) {
        View row = getLayoutInflater().inflate(R.layout.item_setting_switch, parent, false);
        row.findViewById(R.id.iconBox).setVisibility(View.GONE);
        TextView tvTitle = row.findViewById(R.id.tvTitle);
        tvTitle.setText(title);
        ((LinearLayout.LayoutParams) ((View) tvTitle.getParent()).getLayoutParams()).setMarginStart(0);
        if (sub != null) {
            TextView tvSub = row.findViewById(R.id.tvSub);
            tvSub.setText(sub);
            tvSub.setVisibility(View.VISIBLE);
        }
        MaterialSwitch sw = row.findViewById(R.id.sw);
        sw.setChecked(Cards.setting(this, type.key, setting));
        sw.setEnabled(!disabled);
        row.setAlpha(disabled ? 0.5f : 1f);
        sw.setOnCheckedChangeListener((b, on) -> onToggle(sw, setting, title, on));
        if (!disabled) row.setOnClickListener(v -> sw.toggle());
        parent.addView(row);
    }

    private void onToggle(MaterialSwitch sw, String setting, String title, boolean on) {
        if (reverting) return;
        // Mở khoá thẻ cần nhập PIN
        if (setting.equals(Cards.SET_LOCKED) && !on) {
            setSilently(sw, true);
            if (Cards.lockedByBank(type.key)) {
                toast("Thẻ bị ngân hàng tạm khoá, vui lòng gọi 1900 1234");
                return;
            }
            PinSheet.show(this, "Mở khoá " + type.fullName, new PinSheet.Listener() {
                @Override
                public void onSuccess(String pinToken) {
                    Cards.update(CardDetailActivity.this, type.key, Cards.SET_LOCKED, false, pinToken, ok -> {
                        if (ok) toast("Đã mở khoá thẻ");
                        render();
                    });
                }

                @Override
                public void onLocked(String message) {
                    toast("Nhập sai PIN quá 3 lần, thử lại sau");
                }
            });
            return;
        }
        Cards.update(this, type.key, setting, on, null, ok -> {
            if (!ok) {
                render();
                return;
            }
            if (setting.equals(Cards.SET_LOCKED)) {
                toast("Đã khoá thẻ tạm thời");
                render();
            } else {
                toast((on ? "Đã bật: " : "Đã tắt: ") + title);
            }
        });
    }

    private void setSilently(MaterialSwitch sw, boolean checked) {
        reverting = true;
        sw.setChecked(checked);
        reverting = false;
    }

    private void addMenu(LinearLayout parent, int icon, int color, int soft, String title, int textColor,
                         Runnable action) {
        View row = getLayoutInflater().inflate(R.layout.item_menu_row, parent, false);
        row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, soft));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(this, color));
        TextView tv = row.findViewById(R.id.tvTitle);
        tv.setText(title);
        tv.setTextColor(Ui.color(this, textColor));
        if (action != null) row.setOnClickListener(v -> action.run());
        else row.setAlpha(0.5f);
        parent.addView(row);
    }

    /** Hiện đủ số thẻ sau khi nhập PIN, tự ẩn sau 30 giây. */
    private void toggleNumber() {
        if (full) {
            full = false;
            Cards.hideNumber(type.key);
            render();
            return;
        }
        PinSheet.show(this, "Xem số thẻ " + type.fullName, new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                Cards.reveal(CardDetailActivity.this, type.key, pinToken, ok -> {
                    if (!ok) return;
                    full = true;
                    render();
                    handler.removeCallbacksAndMessages(null);
                    handler.postDelayed(() -> {
                        full = false;
                        Cards.hideNumber(type.key);
                        render();
                    }, SHOW_NUMBER_MS);
                });
            }

            @Override
            public void onLocked(String message) {
                toast("Nhập sai PIN quá 3 lần, thử lại sau");
            }
        });
    }

    /** Đổi mã PIN thẻ (4 số, dùng ở ATM): xác thực PIN app trước. */
    private void changePin() {
        PinSheet.show(this, "Xác thực để đổi mã PIN thẻ", new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                askNewPin(null, pinToken);
            }

            @Override
            public void onLocked(String message) {
                toast("Nhập sai PIN quá 3 lần, thử lại sau");
            }
        });
    }

    /** first == null: nhập PIN mới; khác null: nhập lại để xác nhận. */
    private void askNewPin(String first, String pinToken) {
        View view = getLayoutInflater().inflate(R.layout.dialog_input, null);
        TextInputLayout til = view.findViewById(R.id.til);
        TextInputEditText edt = view.findViewById(R.id.edt);
        edt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        edt.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        edt.setHint(first == null ? "4 số" : "Nhập lại 4 số");

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(first == null ? "Mã PIN thẻ mới" : "Nhập lại mã PIN thẻ")
                .setMessage("Mã PIN thẻ dùng khi rút tiền tại ATM và thanh toán quẹt thẻ.")
                .setView(view)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton(first == null ? "Tiếp tục" : "Lưu", null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String pin = edt.getText() == null ? "" : edt.getText().toString();
            if (pin.length() != 4) {
                til.setError("Mã PIN gồm 4 số");
                return;
            }
            if (first == null && pin.matches("(\\d)\\1{3}|0123|1234|2345|3456|4567|5678|6789")) {
                til.setError("Mã PIN quá dễ đoán");
                return;
            }
            if (first != null && !first.equals(pin)) {
                til.setError("Mã PIN nhập lại không khớp");
                return;
            }
            dialog.dismiss();
            if (first == null) {
                askNewPin(pin, pinToken);
            } else {
                Cards.setCardPin(this, type.key, pin, pinToken, ok -> {
                    if (ok) toast("Đã đổi mã PIN thẻ");
                });
            }
        });
    }

    private void reportLost() {
        new NoticeDialog(this, R.drawable.ic_alert, R.color.danger, R.color.danger_soft, "Báo mất thẻ?",
                "Thẻ sẽ bị khoá vĩnh viễn và không mở lại được. Sau đó bạn có thể yêu cầu cấp lại thẻ mới ngay trên app.")
                .negative("Huỷ", null)
                .positive("Báo mất", true, () -> PinSheet.show(this, "Xác nhận báo mất " + type.fullName,
                        new PinSheet.Listener() {
                            @Override
                            public void onSuccess(String pinToken) {
                                Cards.update(CardDetailActivity.this, type.key, Cards.SET_LOST, true, pinToken, ok -> {
                                    if (ok) toast("Đã báo mất và khoá thẻ vĩnh viễn");
                                    render();
                                });
                            }

                            @Override
                            public void onLocked(String message) {
                                toast("Nhập sai PIN quá 3 lần, thử lại sau");
                            }
                        }))
                .show();
    }

    /** Cấp lại thẻ mới thay thẻ đã báo mất (số thẻ mới, cùng loại thẻ). */
    private void reissue() {
        new NoticeDialog(this, R.drawable.ic_card, R.color.primary, R.color.primary_soft, "Cấp lại thẻ mới?",
                Cards.isPhysical(this, type.key)
                        ? "Thẻ mới có số thẻ khác, dùng được ngay trên app. Thẻ vật lý giao trong 5–7 ngày làm việc."
                        : "Thẻ phi vật lý mới có số thẻ khác và dùng được ngay.")
                .negative("Huỷ", null)
                .positive("Cấp lại", true, () -> PinSheet.show(this, "Xác nhận cấp lại " + type.fullName,
                        new PinSheet.Listener() {
                            @Override
                            public void onSuccess(String pinToken) {
                                Cards.reissue(CardDetailActivity.this, type.key, pinToken, ok -> {
                                    if (ok) toast("Đã cấp thẻ mới");
                                    face.setType(type);
                                    bindRows();
                                    render();
                                });
                            }

                            @Override
                            public void onLocked(String message) {
                                toast("Nhập sai PIN quá 3 lần, thử lại sau");
                            }
                        }))
                .show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
