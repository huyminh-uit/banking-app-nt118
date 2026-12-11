package vn.edu.uit.bankingapp.ui.transfer;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.ChipGroup;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.ui.account.SavingsDetailActivity;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 21: danh bạ người nhận. Có 2 cách mở:
 * - Từ màn Chuyển tiền (pickIntent): chọn 1 người rồi trả kết quả về màn đó.
 * - Từ Trang chủ (open): chọn 1 người thì mở màn Chuyển tiền đã điền sẵn.
 * Dữ liệu gồm 3 nguồn tải song song: người nhận đã lưu, người nhận gần đây (server rút từ lịch sử chuyển tiền), và
 * sổ tiết kiệm của mình. Cái nào về trước vẽ trước.
 */
public class ContactsActivity extends AppCompatActivity {

    public static final String EXTRA_RESULT = "recipient";
    private static final String EXTRA_PICK = "pick";

    private static final int FILTER_ALL = 0, FILTER_SAVED = 1, FILTER_RECENT = 2;

    /** Mở để chọn người nhận (trả kết quả về màn gọi). */
    public static Intent pickIntent(Context c) {
        return new Intent(c, ContactsActivity.class).putExtra(EXTRA_PICK, true);
    }

    /** Mở bình thường (từ Trang chủ): chọn xong thì sang màn Chuyển tiền. */
    public static void open(Context c) {
        c.startActivity(new Intent(c, ContactsActivity.class));
    }

    private boolean pickMode;
    private String query = "";
    private int filter = FILTER_ALL;
    private LinearLayout sections;

    private List<Dto.Recipient> saved = new ArrayList<>();
    private List<Dto.Recipient> recent = new ArrayList<>();
    private List<Dto.Savings> books = new ArrayList<>();
    private boolean loaded = false;

    /** Gắn ô tìm kiếm, 3 chip lọc (Tất cả / Đã lưu / Gần đây) và nút +. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_contacts);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Danh bạ người nhận");

        pickMode = getIntent().getBooleanExtra(EXTRA_PICK, false);
        sections = findViewById(R.id.sections);

        ImageButton btnAdd = findViewById(R.id.btnTopAction);
        btnAdd.setImageResource(R.drawable.ic_plus);
        btnAdd.setVisibility(View.VISIBLE);
        btnAdd.setOnClickListener(v -> {
            // Thêm người nhận mới = nhập số tài khoản ở màn Chuyển tiền rồi bật "Lưu người nhận"
            if (pickMode) {
                finish();
            } else {
                TransferActivity.open(this, null);
                finish();
            }
        });

        EditText edtSearch = findViewById(R.id.edtSearch);
        edtSearch.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> {
            query = Ui.norm(s.toString());
            render();
        }));

        ChipGroup chips = findViewById(R.id.chipFilter);
        chips.setOnCheckedStateChangeListener((group, ids) -> {
            if (ids.isEmpty()) return;
            int id = ids.get(0);
            filter = id == R.id.chipSaved ? FILTER_SAVED : id == R.id.chipRecent ? FILTER_RECENT : FILTER_ALL;
            render();
        });

        render();
        load();
    }

    /**
     * Tải 3 danh sách cùng lúc, mỗi cái về là vẽ lại. Chỉ lỗi của danh sách chính (đã lưu) mới báo cho người dùng.
     */
    private void load() {
        Api.call(this, Api.get().recipients(), list -> {
            saved = list;
            loaded = true;
            render();
        }, e -> {
            loaded = true;
            render();
            Toast.makeText(this, e.message, Toast.LENGTH_LONG).show();
        });
        Api.call(this, Api.get().recentRecipients(), list -> {
            recent = list;
            render();
        }, e -> { });
        Api.call(this, Api.get().savings(), list -> {
            books = list;
            render();
        }, e -> { });
    }

    /**
     * Vẽ lại theo chip lọc và từ khoá đang nhập. Cờ loaded để lúc đang tải không hiện nhầm câu "Chưa có người nhận
     * nào".
     */
    private void render() {
        sections.removeAllViews();
        int shown = 0;

        if (filter == FILTER_RECENT) {
            List<Dto.Recipient> r = filter(recent);
            if (!r.isEmpty()) {
                addSection("Gần đây", r, false);
                shown += r.size();
            }
        } else {
            List<Dto.Recipient> s = filter(saved);
            if (!s.isEmpty()) {
                addSection("Đã lưu (" + s.size() + ")", s, true);
                shown += s.size();
            }
        }

        // Sổ tiết kiệm của tôi (chỉ hiện ở "Tất cả")
        if (filter == FILTER_ALL && !books.isEmpty()) {
            LinearLayout list = null;
            for (Dto.Savings b : books) {
                String sub = "Sổ tiết kiệm " + b.months + " tháng · " + b.code;
                if (!query.isEmpty() && !Ui.norm(sub).contains(query)) continue;
                if (list == null) {
                    addHeader("Tài khoản của tôi");
                    list = addCard();
                }
                addRow(list, AccountStore.ownerName(), sub, R.color.peach, R.color.primary_dark,
                        v -> SavingsDetailActivity.open(this, b.code), null);
                shown++;
            }
        }

        if (shown == 0 && loaded) {
            TextView empty = new TextView(this);
            empty.setText(saved.isEmpty() && query.isEmpty()
                    ? "Chưa có người nhận nào. Chuyển tiền rồi bật \"Lưu người nhận\" để thêm vào danh bạ."
                    : "Không có người nhận phù hợp");
            empty.setTextColor(Ui.color(this, R.color.text_secondary));
            empty.setPadding(0, Ui.dp(this, 32), 0, 0);
            empty.setGravity(android.view.Gravity.CENTER);
            sections.addView(empty, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    /** Lọc theo từ khoá: khớp tên (không phân biệt dấu) hoặc số tài khoản (bỏ dấu cách). */
    private List<Dto.Recipient> filter(List<Dto.Recipient> list) {
        if (query.isEmpty()) return list;
        List<Dto.Recipient> out = new ArrayList<>();
        for (Dto.Recipient r : list) {
            if (Ui.norm(r.name).contains(query) || r.accountNo.contains(query.replace(" ", ""))) out.add(r);
        }
        return out;
    }

    /**
     * 1 nhóm gồm tiêu đề + khung chứa các dòng. deletable = true thì giữ lâu vào dòng để xoá khỏi danh bạ.
     */
    private void addSection(String title, List<Dto.Recipient> list, boolean deletable) {
        addHeader(title);
        LinearLayout card = addCard();
        for (Dto.Recipient r : list) {
            String sub = Ui.groupAccount(r.accountNo) + " · " + Banks.find(r.bankCode).shortName;
            addRow(card, r.name, sub, Ui.avatarColor(r.name), R.color.white, v -> choose(r),
                    deletable ? v -> {
                        confirmDelete(r);
                        return true;
                    } : null);
        }
    }

    /** Giữ lâu 1 người đã lưu để xoá khỏi danh bạ. */
    private void confirmDelete(Dto.Recipient r) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Xoá khỏi danh bạ?")
                .setMessage(r.name + "\n" + Ui.groupAccount(r.accountNo) + " · " + Banks.find(r.bankCode).shortName)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Xoá", (d, w) -> Api.call(this, Api.get().deleteRecipient(r.id), ok -> {
                    saved.remove(r);
                    render();
                    Toast.makeText(this, "Đã xoá " + r.name, Toast.LENGTH_SHORT).show();
                }, Api.toast(this)))
                .show();
    }

    /** Tiêu đề nhóm. */
    private void addHeader(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(Ui.color(this, R.color.text_secondary));
        tv.setPadding(0, Ui.dp(this, 16), 0, 0);
        sections.addView(tv);
    }

    /** Khung trắng bo góc chứa các dòng của 1 nhóm, trả về danh sách bên trong để thêm dòng. */
    private LinearLayout addCard() {
        View card = getLayoutInflater().inflate(R.layout.view_card_list, sections, false);
        sections.addView(card);
        return card.findViewById(R.id.list);
    }

    /** 1 dòng: ô tròn 2 chữ cái đầu, tên, dòng phụ. */
    private void addRow(LinearLayout list, String name, String sub, int avatarBg, int avatarText,
                        View.OnClickListener click, View.OnLongClickListener longClick) {
        View row = getLayoutInflater().inflate(R.layout.item_contact, list, false);
        TextView avatar = row.findViewById(R.id.tvAvatar);
        avatar.setText(Ui.initials(name));
        avatar.setBackgroundTintList(Ui.tint(this, avatarBg));
        avatar.setTextColor(Ui.color(this, avatarText));
        ((TextView) row.findViewById(R.id.tvName)).setText(name);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        row.setOnClickListener(click);
        if (longClick != null) row.setOnLongClickListener(longClick);
        list.addView(row);
    }

    /** Bấm chọn 1 người: trả kết quả về (chế độ chọn) hoặc mở màn Chuyển tiền. */
    private void choose(Dto.Recipient r) {
        if (pickMode) {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_RESULT, r));
        } else {
            TransferRequest pre = new TransferRequest();
            pre.bankCode = r.bankCode;
            pre.accountNo = r.accountNo;
            TransferActivity.open(this, pre);
        }
        finish();
    }
}
