package vn.edu.uit.bankingapp.ui.support;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import retrofit2.Call;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Images;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 50: chat với nhân viên hỗ trợ (nhân viên trả lời trên web quản trị).
 * Khi đang mở màn hình thì cứ vài giây hỏi server tin nhắn mới; đóng màn hình thì có thông báo đẩy.
 */
public class ChatActivity extends AppCompatActivity {

    private static final String[] QUICK = {"Giao dịch chưa đến", "Quên mã PIN", "Tăng hạn mức", "Cảm ơn bạn"};
    private static final long POLL_MS = 4000;
    /** Tin nhắn gửi kèm giao dịch: "Nhờ kiểm tra giao dịch FT26...: ..." */
    private static final Pattern TX = Pattern.compile("^Nhờ kiểm tra giao dịch (\\S+):");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<Long> shown = new HashSet<>();
    private final Runnable poll = this::load;
    private ChatUi chat;
    private EditText edtMessage;
    private long lastId = 0;
    private String lastDay = "";
    private Call<Dto.ChatPage> pending;
    private static boolean visible;

    /** Màn chat đang hiện (thông báo đẩy về chat thì không cần hiện nữa). */
    public static boolean isVisible() {
        return visible;
    }

    private final ActivityResultLauncher<PickVisualMediaRequest> pickImage = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) sendImage(uri);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_chat);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));

        setHeader(null);
        ((TextView) findViewById(R.id.tvStatus)).setText("Phản hồi trong ít phút · 8:00–22:00");
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnCall).setOnClickListener(v -> Support.call(this));

        chat = new ChatUi(this, findViewById(R.id.messages), findViewById(R.id.scroll), "H");
        edtMessage = findViewById(R.id.edtMessage);
        edtMessage.setHint("Nhập tin nhắn…");

        ChipGroup quick = findViewById(R.id.quickReplies);
        for (String q : QUICK) {
            Chip chip = new Chip(this);
            chip.setText(q);
            chip.setChipBackgroundColor(Ui.tint(this, R.color.white));
            chip.setChipStrokeColor(Ui.tint(this, R.color.border));
            chip.setChipStrokeWidth(Ui.dp(this, 1));
            chip.setOnClickListener(v -> send(q));
            quick.addView(chip);
        }

        findViewById(R.id.btnSend).setOnClickListener(v -> send(edtMessage.getText().toString()));
        edtMessage.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEND) {
                send(edtMessage.getText().toString());
                return true;
            }
            return false;
        });
        findViewById(R.id.btnAttach).setOnClickListener(v -> pickTransaction());
        findViewById(R.id.btnImage).setOnClickListener(v -> pickImage.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()));
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        load();
    }

    @Override
    protected void onPause() {
        visible = false;
        handler.removeCallbacks(poll);
        if (pending != null) pending.cancel();
        super.onPause();
    }

    /** Tên nhân viên đang hỗ trợ (null = chưa có ai nhận). */
    private void setHeader(String staffName) {
        String name = staffName == null || staffName.isEmpty() ? null : staffName;
        ((TextView) findViewById(R.id.tvAvatar)).setText(name == null ? "H" : name.substring(0, 1).toUpperCase(Ui.VI));
        ((TextView) findViewById(R.id.tvName)).setText(name == null ? "Hỗ trợ khách hàng" : name + " · Nhân viên hỗ trợ");
    }

    /** Lấy tin nhắn mới hơn lastId rồi hẹn lần hỏi tiếp theo. */
    private void load() {
        handler.removeCallbacks(poll);
        if (pending != null) pending.cancel();
        pending = Api.get().chatMessages(lastId);
        Api.call(this, pending, page -> {
            if (page.items != null) for (Dto.ChatMessage m : page.items) show(m);
            ((TextView) findViewById(R.id.tvStatus)).setText("closed".equals(page.status)
                    ? "Đã kết thúc · nhắn tin để mở lại" : "Phản hồi trong ít phút · 8:00–22:00");
            handler.postDelayed(poll, POLL_MS);
        }, e -> handler.postDelayed(poll, POLL_MS * 2));
    }

    private void show(Dto.ChatMessage m) {
        if (!shown.add(m.id)) return;
        lastId = Math.max(lastId, m.id);
        String day = Format.dateTime(m.createdAt);
        day = day.length() > 8 ? day.substring(8) : day;   // "10:05 · 12/11/2026" -> "12/11/2026"
        if (!day.equals(lastDay)) {
            lastDay = day;
            chat.system(day);
        }
        if ("system".equals(m.sender)) {
            chat.system(m.body);
        } else if ("staff".equals(m.sender)) {
            setHeader(m.staffName);
            chat.bot(m.body);
        } else if (m.hasImage) {
            ImageView iv = chat.imageBox();
            Api.call(this, Api.get().chatImage(m.id), body -> {
                try {
                    Bitmap bmp = BitmapFactory.decodeStream(body.byteStream());
                    if (bmp != null) iv.setImageBitmap(bmp);
                } catch (Exception ignored) {
                    // ảnh lỗi thì để ô trống
                }
                chat.scrollEnd();
            }, e -> { });
        } else {
            Transaction t = findTransaction(m.body);
            if (t != null) chat.transaction(t);
            else chat.user(m.body);
        }
    }

    private Transaction findTransaction(String body) {
        Matcher mt = TX.matcher(body == null ? "" : body);
        if (!mt.find()) return null;
        for (Transaction t : AccountStore.recent()) if (mt.group(1).equals(t.code)) return t;
        return null;
    }

    private void send(String raw) {
        String text = raw.trim();
        if (text.isEmpty()) return;
        edtMessage.setText("");
        Api.call(this, Api.get().sendChat(new Dto.ChatReq(text)), this::show, e -> {
            if (edtMessage.length() == 0) edtMessage.setText(text);
            Toast.makeText(this, "Chưa gửi được: " + e.message, Toast.LENGTH_LONG).show();
        });
    }

    private void sendImage(Uri uri) {
        Toast.makeText(this, "Đang gửi ảnh…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            byte[] jpeg = Images.jpeg(this, uri, 1280);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (jpeg == null) {
                    Toast.makeText(this, "Không đọc được ảnh này", Toast.LENGTH_SHORT).show();
                    return;
                }
                Api.call(this, Api.get().sendChatImage(Images.part("image", jpeg)), m -> {
                    if (shown.add(m.id)) {
                        lastId = Math.max(lastId, m.id);
                        chat.image(uri);
                    }
                }, e -> Toast.makeText(this, "Chưa gửi được ảnh: " + e.message, Toast.LENGTH_LONG).show());
            });
        }).start();
    }

    /** Dấu +: chọn một giao dịch gần đây để nhờ nhân viên kiểm tra. */
    private void pickTransaction() {
        List<Transaction> list = AccountStore.recent();
        if (list.isEmpty()) {
            Toast.makeText(this, "Chưa có giao dịch nào", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Transaction t = list.get(i);
            items[i] = t.title() + "  " + Format.signedMoney(t.amount, t.isIn());
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Gửi giao dịch")
                .setItems(items, (d, which) -> {
                    Transaction t = list.get(which);
                    send("Nhờ kiểm tra giao dịch " + t.code + ": " + Format.signedMoney(t.amount, t.isIn()) + " VND · "
                            + t.title() + " · " + t.fullTime());
                })
                .show();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
