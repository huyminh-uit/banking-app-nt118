package vn.edu.uit.bankingapp.utils;

import android.app.Activity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;

/**
 * Chọn nguồn tiền khi thanh toán hoá đơn / nạp điện thoại: tài khoản thanh toán hoặc thẻ tín dụng.
 * Khách chưa có thẻ tín dụng đang hoạt động thì không hỏi, dùng luôn tài khoản thanh toán.
 */
public final class PaySource {

    public interface Picked {
        /** cardId = null: trả từ tài khoản thanh toán. label: câu hiển thị ở hộp xác nhận. */
        void run(Long cardId, String label);
    }

    private PaySource() {}

    /**
     * Hỏi nguồn tiền rồi gọi next. Tải lại danh sách thẻ từ server ngay lúc hỏi để hạn mức còn lại của thẻ là số
     * mới nhất.
     * Chọn thẻ mà hạn mức còn lại không đủ thì báo luôn ở đây và dừng, không gọi next. Server vẫn kiểm tra lại lúc
     * trừ tiền.
     */
    public static void choose(Activity a, long amount, Picked next) {
        String account = "Tài khoản " + AccountStore.accountDisplay();
        Api.call(a, Api.get().cards(), res -> {
            Dto.Card credit = null;
            if (res != null && res.cards != null) {
                for (Dto.Card c : res.cards) {
                    if (c.credit && "active".equals(c.status)) credit = c;
                }
            }
            if (credit == null) {
                next.run(null, account);
                return;
            }
            Dto.Card card = credit;
            String cardLabel = "Thẻ tín dụng •" + card.last4;
            String[] items = {
                    account + "\nSố dư " + Format.money(AccountStore.balance()) + " VND",
                    cardLabel + "\nCòn được chi " + Format.money(card.creditAvailable) + " VND"
            };
            new MaterialAlertDialogBuilder(a)
                    .setTitle("Chọn nguồn tiền")
                    .setItems(items, (d, which) -> {
                        if (which == 0) {
                            next.run(null, account);
                        } else if (card.creditAvailable < amount) {
                            new MaterialAlertDialogBuilder(a)
                                    .setTitle("Hạn mức thẻ không đủ")
                                    .setMessage("Thẻ chỉ còn được chi " + Format.money(card.creditAvailable)
                                            + " VND. Hãy thanh toán bớt dư nợ thẻ hoặc chọn tài khoản thanh toán.")
                                    .setPositiveButton("Đã hiểu", null)
                                    .show();
                        } else {
                            next.run(card.id, cardLabel);
                        }
                    })
                    .setNegativeButton("Huỷ", null)
                    .show();
        }, e -> next.run(null, account));   // không tải được danh sách thẻ thì vẫn cho trả bằng tài khoản
    }
}
