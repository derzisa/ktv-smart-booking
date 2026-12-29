import { request } from '@/utils/request'
import type { BookingCreatedVO } from '@/types/booking'
import type {
  AiChatCancelRequest,
  AiChatRequest,
  AiChatResponse,
} from '@/types/ai'

/**
 * AI 智能预约助手接口（openapi v4.3.0）
 * 均在登录态下调用；chat 需工具多轮调用，超时放大到 65s（≥60s），不修改全局默认 10s。
 */
export const AI_CHAT_TIMEOUT_MS = 65_000

/**
 * POST /api/ai/chat
 * silent=true：失败由助手页给出可重试提示，避免请求层与页面重复弹错；401 仍由 request 层跳登录。
 * signal：页面点击「停止」时通过 AbortController 中止当前请求（可选，向后兼容）。
 */
export function aiChat(
  payload: AiChatRequest,
  signal?: AbortSignal,
): Promise<AiChatResponse> {
  return request.post<AiChatResponse>('/ai/chat', payload, {
    timeout: AI_CHAT_TIMEOUT_MS,
    silent: true,
    signal,
  })
}

/**
 * POST /api/ai/chat/cancel（v4.3.0）
 * 记录 turnId 取消标记（幂等）；silent=true，取消本身失败不弹全局错误 toast，由调用方兜底。
 */
export function aiChatCancel(payload: AiChatCancelRequest): Promise<unknown> {
  return request.post<unknown>('/ai/chat/cancel', payload, {
    silent: true,
  })
}

/** BOOK 确认成功返回 BookingCreatedVO；CANCEL 确认成功返回 null */
export type AiConfirmResult = BookingCreatedVO | null

/**
 * POST /api/ai/confirm
 * confirmToken 一次性消费；BOOK 200(BookingCreatedVO)、CANCEL 200(null)，错误码由助手页逐项提示。
 * silent=true 避免请求层统一 toast 覆盖页面按 40901/40902/40903/40302/42901/50301 的明确文案。
 */
export function aiConfirm(confirmToken: string): Promise<AiConfirmResult> {
  return request.post<AiConfirmResult>(
    '/ai/confirm',
    { confirmToken },
    { silent: true },
  )
}
