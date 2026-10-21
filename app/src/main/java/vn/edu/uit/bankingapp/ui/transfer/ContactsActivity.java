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

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.MockData;
import vn.edu.uit.bankingapp.data.Recipients;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 21: danh bạ người nhận. Mở từ màn Chuyển tiền thì chọn xong trả kết quả về. */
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
        btnAdd.setOnClickListener(v -> Toast.makeText(this,
                "Chuyển tiền tới người mới rồi bật \"Lưu người nhận\" để thêm vào danh bạ",
                Toast.LENGTH_LONG).show());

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
    }

    private void render() {
        sections.removeAllViews();
        int shown = 0;

        if (filter == FILTER_RECENT) {
            List<Recipients.Recipient> recent = filter(recent());
            if (!recent.isEmpty()) {
                addSection("Gần đây", recent);
                shown += recent.size();
            }
        } else {
            List<Recipients.Recipient> saved = filter(Recipients.saved(this));
            if (!saved.isEmpty()) {
                addSection("Đã lưu (" + saved.size() + ")", saved);
                shown += saved.size();
            }
        }

        // Tài khoản của tôi (chỉ hiện ở "Tất cả")
        if (filter == FILTER_ALL && (query.isEmpty() || Ui.norm("vuong huy minh tk-0081 tiet kiem").contains(query))) {
            addHeader("Tài khoản của tôi");
            LinearLayout list = addCard();
            addRow(list, MockData.OWNER_NAME, "Sổ tiết kiệm 6 tháng · TK-0081", R.color.peach, R.color.primary_dark,
                    v -> Toast.makeText(this, "Nộp thêm vào sổ tiết kiệm: chưa hỗ trợ", Toast.LENGTH_SHORT).show());
            shown++;
        }

        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("Không có người nhận phù hợp");
            empty.setTextColor(Ui.color(this, R.color.text_secondary));
            empty.setPadding(0, Ui.dp(this, 32), 0, 0);
            empty.setGravity(android.view.Gravity.CENTER);
            sections.addView(empty, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    /** Người nhận gần đây = người đã nhận tiền trong lịch sử giao dịch. */
    private List<Recipients.Recipient> recent() {
        List<Recipients.Recipient> out = new ArrayList<>();
        for (Recipients.Recipient r : Recipients.saved(this)) {
            for (Transaction t : MockData.getTransactions()) {
                if (!t.isIn && t.name.equals(r.name)) {
                    out.add(r);
                    break;
                }
            }
        }
        return out;
    }

    private List<Recipients.Recipient> filter(List<Recipients.Recipient> list) {
        if (query.isEmpty()) return list;
        List<Recipients.Recipient> out = new ArrayList<>();
        for (Recipients.Recipient r : list) {
            if (Ui.norm(r.name).contains(query) || r.accountNo.contains(query.replace(" ", ""))) out.add(r);
        }
        return out;
    }

    private void addSection(String title, List<Recipients.Recipient> list) {
        addHeader(title);
        LinearLayout card = addCard();
        for (Recipients.Recipient r : list) {
            String sub = Ui.groupAccount(r.accountNo) + " · " + Banks.find(r.bankCode).shortName;
            addRow(card, r.name, sub, Ui.avatarColor(r.name), R.color.white, v -> choose(r));
        }
    }

    private void addHeader(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(Ui.color(this, R.color.text_secondary));
        tv.setPadding(0, Ui.dp(this, 16), 0, 0);
        sections.addView(tv);
    }

    private LinearLayout addCard() {
        View card = getLayoutInflater().inflate(R.layout.view_card_list, sections, false);
        sections.addView(card);
        return card.findViewById(R.id.list);
    }

    private void addRow(LinearLayout list, String name, String sub, int avatarBg, int avatarText,
                        View.OnClickListener click) {
        View row = getLayoutInflater().inflate(R.layout.item_contact, list, false);
        TextView avatar = row.findViewById(R.id.tvAvatar);
        avatar.setText(Ui.initials(name));
        avatar.setBackgroundTintList(Ui.tint(this, avatarBg));
        avatar.setTextColor(Ui.color(this, avatarText));
        ((TextView) row.findViewById(R.id.tvName)).setText(name);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        row.setOnClickListener(click);
        list.addView(row);
    }

    private void choose(Recipients.Recipient r) {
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
