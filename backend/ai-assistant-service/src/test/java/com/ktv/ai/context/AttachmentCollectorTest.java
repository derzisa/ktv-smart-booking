package com.ktv.ai.context;

import com.ktv.ai.model.vo.attachment.AiBookingsAttachment;
import com.ktv.ai.model.vo.attachment.AiPackagesAttachment;
import com.ktv.ai.model.vo.attachment.AiRoomsAttachment;
import com.ktv.ai.model.vo.attachment.AiStoreItem;
import com.ktv.ai.model.vo.attachment.AiStoresAttachment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 附件收敛收集器：一次回复最多 2 张（可选 1 张 STORES + 1 张主结果卡）；
 * 有主结果卡时 STORES 仅 1 家保留；无主结果卡时 STORES 仅 ≥3 家保留；多主结果只保留最后一个。
 */
@DisplayName("AttachmentCollector 收敛规则")
class AttachmentCollectorTest {

    private static AiStoresAttachment stores(int count) {
        List<AiStoreItem> items = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            items.add(new AiStoreItem(1000L + i, "门店" + i, "杭州市", "西湖区", "路" + i,
                    "0571-000000" + i, null, null, "OPEN"));
        }
        return AiStoresAttachment.of(items, count, false, null);
    }

    private static AiRoomsAttachment roomsList() {
        return AiRoomsAttachment.list(1001L, "门店1", null, null, List.of());
    }

    private static AiPackagesAttachment packages() {
        return AiPackagesAttachment.of("门店1", 0, List.of());
    }

    private static AiBookingsAttachment bookings() {
        return AiBookingsAttachment.of(0, List.of());
    }

    @Test
    @DisplayName("1 家 STORES + 主结果卡 → 保留 [STORES, 主结果卡]（顺序固定，最多 2 张）")
    void singleStoreWithMainKeepsBoth() {
        AttachmentCollector holder = new AttachmentCollector();
        holder.put(stores(1));
        holder.put(roomsList());

        assertEquals(List.of("STORES", "ROOMS"), types(holder));
    }

    @Test
    @DisplayName("多店 STORES（≥2 家）+ 主结果卡 → 丢弃 STORES，只留主结果卡")
    void multiStoreWithMainDropsStores() {
        AttachmentCollector holder = new AttachmentCollector();
        holder.put(stores(23));
        holder.put(roomsList());

        assertEquals(List.of("ROOMS"), types(holder));
    }

    @Test
    @DisplayName("无主结果卡：STORES ≥3 家保留（23 家/6 家）；≤2 家不出卡（空列表）")
    void storesWithoutMainOnlyWhenAtLeastThree() {
        AttachmentCollector many = new AttachmentCollector();
        many.put(stores(23));
        assertEquals(List.of("STORES"), types(many));

        AttachmentCollector six = new AttachmentCollector();
        six.put(stores(6));
        assertEquals(List.of("STORES"), types(six));

        AttachmentCollector two = new AttachmentCollector();
        two.put(stores(2));
        assertTrue(two.list().isEmpty());

        AttachmentCollector one = new AttachmentCollector();
        one.put(stores(1));
        assertTrue(one.list().isEmpty());
    }

    @Test
    @DisplayName("同一轮多张主结果卡：只保留最后一个（ROOMS→PACKAGES→BOOKINGS 依次覆盖）")
    void lastMainResultWins() {
        AttachmentCollector holder = new AttachmentCollector();
        holder.put(stores(1));
        holder.put(roomsList());
        holder.put(packages());
        assertEquals(List.of("STORES", "PACKAGES"), types(holder));

        holder.put(bookings());
        assertEquals(List.of("STORES", "BOOKINGS"), types(holder));

        // 主结果卡被替换为多店 STORES 场景时 STORES 也会被丢弃
        holder.put(stores(23));
        assertEquals(List.of("BOOKINGS"), types(holder));
    }

    @Test
    @DisplayName("STORES 覆盖保留最后一次；null 忽略")
    void storesOverrideNullIgnored() {
        AttachmentCollector holder = new AttachmentCollector();
        holder.put(stores(23));
        holder.put(stores(1));
        holder.put(null);
        assertTrue(holder.list().isEmpty(), "仅 1 家 STORES 且无主结果卡不出卡");

        holder.put(roomsList());
        assertEquals(List.of("STORES", "ROOMS"), types(holder));
    }

    private static List<String> types(AttachmentCollector holder) {
        return holder.list().stream().map(a -> a.getType()).toList();
    }
}
