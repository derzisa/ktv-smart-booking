package com.ktv.ai.context;

import com.ktv.ai.model.vo.attachment.AiAttachment;
import com.ktv.ai.model.vo.attachment.AiStoresAttachment;

import java.util.ArrayList;
import java.util.List;

/**
 * 单次 /api/ai/chat 请求内的暂存收集器，不落 Redis、不进模型。
 *
 * <p>请求内只读附件收集器：与 customerId、{@code ProposalCollector} 一起放进 ToolContext 传给工具；
 * 模型调用结束后由 {@code AiChatServiceImpl} 读取并作为 {@code AiChatResponse.attachments} 返回。
 *
 * <p><b>收敛规则（openapi v4.4.0）</b>：一次回复最多 2 张附件 = 可选 1 张 STORES 门店卡 + 1 张主结果卡。
 * <ul>
 *   <li>主结果卡候选：ROOMS / PACKAGES / BOOKINGS；同一轮产生多张时只保留最后一个主结果（覆盖）；</li>
 *   <li>有主结果卡：仅当 STORES 为 1 家目标门店时保留（供前端点击跳转门店页）；多店/歧义列表丢弃；</li>
 *   <li>无主结果卡：仅当 STORES 为门店列表且数量 ≥3 时保留；≤2 家的单点问答不出卡；</li>
 *   <li>失败/追问/寒暄轮不产附件；输出顺序固定为 [STORES, 主结果卡]。</li>
 * </ul>
 */
public class AttachmentCollector {

    /** 单轮最多保留的附件数：STORES + 1 张主结果卡 */
    public static final int MAX_ATTACHMENTS = 2;
    /** 无主结果卡时 STORES 列表卡保留的最小门店数 */
    public static final int MIN_STORES_WITHOUT_MAIN = 3;

    private AiStoresAttachment stores;
    private AiAttachment mainResult;

    /** 写入一个附件：STORES 覆盖保留最后一次；ROOMS/PACKAGES/BOOKINGS 作为主结果卡覆盖（只保留最后一个主结果）。 */
    public synchronized void put(AiAttachment attachment) {
        if (attachment == null || attachment.getType() == null) {
            return;
        }
        if (attachment instanceof AiStoresAttachment storesAttachment) {
            this.stores = storesAttachment;
            return;
        }
        // 仅 4 种附件：非 STORES 即主结果卡（ROOMS / PACKAGES / BOOKINGS）
        this.mainResult = attachment;
    }

    /**
     * 按收敛规则返回当前轮最终附件（≤2 个，顺序 [STORES?, 主结果卡?]）；无附件返回空列表。
     */
    public synchronized List<AiAttachment> list() {
        List<AiAttachment> result = new ArrayList<>(MAX_ATTACHMENTS);
        if (mainResult != null) {
            // 有主结果卡：仅当 STORES 为 1 家目标门店时保留
            if (stores != null && stores.getStores() != null && stores.getStores().size() == 1) {
                result.add(stores);
            }
            result.add(mainResult);
            return result;
        }
        // 无主结果卡：仅当为门店列表且数量 ≥3 时保留
        if (stores != null && stores.getStores() != null && stores.getStores().size() >= MIN_STORES_WITHOUT_MAIN) {
            result.add(stores);
        }
        return result;
    }
}
