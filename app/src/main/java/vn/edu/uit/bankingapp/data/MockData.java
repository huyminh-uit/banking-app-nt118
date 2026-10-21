package vn.edu.uit.bankingapp.data;

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.data.model.Transaction;

// Dữ liệu mẫu để dựng giao diện. Khi có backend sẽ thay bằng dữ liệu gọi API.
public class MockData {

    public static final long BALANCE = 12_450_000L;
    public static final String ACCOUNT_NUMBER = "1029 3847 56";
    public static final String OWNER_NAME = "VƯƠNG HUY MINH";

    public static List<Transaction> getTransactions() {
        List<Transaction> list = new ArrayList<>();
        // Hôm nay
        list.add(new Transaction("THÁI HOÀNG NHI", "14:32 · tra sua", "HÔM NAY, 15/10", 45_000, false));
        list.add(new Transaction("PHẠM BẢO DUY", "08:15 · tra tien sach", "HÔM NAY, 15/10", 150_000, true));
        // Hôm qua
        list.add(new Transaction("Hoá đơn điện EVN", "19:02 · Thanh toán hoá đơn", "THỨ TƯ, 14/10", 412_000, false));
        list.add(new Transaction("Nạp ĐT Viettel", "12:40 · 0901 234 567", "THỨ TƯ, 14/10", 100_000, false));
        list.add(new Transaction("THÁI HOÀNG NHI", "09:10 · tra tien an trua", "THỨ TƯ, 14/10", 65_000, true));
        // Các ngày trước
        list.add(new Transaction("Cửa hàng tiện lợi Sao Mai", "18:20 · Thanh toán QR", "THỨ BA, 13/10", 85_000, false));
        list.add(new Transaction("Siêu thị gần nhà", "17:45 · Thanh toán thẻ", "THỨ HAI, 12/10", 1_203_000, false));
        list.add(new Transaction("Lương tháng 10", "08:00 · Công ty TNHH Minh Phát", "THỨ HAI, 12/10", 3_035_000, true));
        return list;
    }
}