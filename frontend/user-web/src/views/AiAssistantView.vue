<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import AiAttachmentCard from '@/components/AiAttachmentCard.vue'
import AiComposer from '@/components/AiComposer.vue'
import AiErrorBar from '@/components/AiErrorBar.vue'
import AiProposalCard from '@/components/AiProposalCard.vue'
import PaymentSheet from '@/components/PaymentSheet.vue'
import { aiChat, aiChatCancel, aiConfirm } from '@/api/ai'
import { getBookingCreationStatus, isCreationAccepted } from '@/api/booking'
import { ApiError } from '@/utils/request'
import type { AiAttachment, AiProposal } from '@/types/ai'
import type { BookingCreatedVO } from '@/types/booking'

/**
 * AI 智能预约助手
 * - 纯文本节点输出，不使用 HTML 注入渲染；不做 Markdown 解析 hack
 * - BOOK 确认 200 复用 PaymentSheet；202 复用 creation-status 轮询（500ms / 15s）
 * - 思考中可点「停止」：AbortController 中止 chat + POST /ai/chat/cancel，保留用户气泡并显示「已取消」
 */
const router = useRouter()

const MAX_MESSAGE_LENGTH = 500
const POLL_INTERVAL_MS = 500
const POLL_TIMEOUT_MS = 15_000

interface ChatMessage {
  id: number
  role: 'user' | 'assistant'
  text: string
  proposal?: AiProposal | null
  attachments?: AiAttachment[] | null
}

/** 18 条快捷提问池：使用示例门店名与 7 工具能力；每次进入随机抽 3 条 */
const QUICK_QUESTION_POOL: readonly string[] = [
  '南昌有哪些 KTV 门店？',
  '示例·南昌星河广场店在哪里？',
  '示例·南昌云栖广场店有哪些包厢？',
  '示例·南昌星河广场店有哪些包厢房型？',
  '示例·南昌锦城广场店有哪些包厢？',
  '示例·南昌云栖广场店有什么套餐？',
  '示例·南昌枫林广场店有哪些套餐？',
  '示例·南昌星河广场店有哪些套餐和价格？',
  '示例·南昌云栖广场店明天晚上7点有包厢吗？4个人唱2小时',
  '示例·南昌星河广场店明天下午3点到5点有包厢吗？2个人',
  '示例·南昌青岚广场店明天晚上6点有空包厢吗？3个人唱2小时',
  '帮我查一下我的预约',
  '看看我最近的预订',
  '我现在有没有待支付的预约？',
  '帮我预约示例·南昌云栖广场店明天晚上8点的包厢，4个人唱2小时',
  '我想预约示例·南昌星河广场店明天下午2点的包厢，2个人唱2小时',
  '我想取消最近的预约',
  '帮我取消我的待支付预约',
]

function pickRandomQuestions(): string[] {
  const pool = [...QUICK_QUESTION_POOL]
  for (let i = pool.length - 1; i > 0; i -= 1) {
    const j = Math.floor(Math.random() * (i + 1))
    const tmp = pool[i]
    pool[i] = pool[j]
    pool[j] = tmp
  }
  return pool.slice(0, 3)
}

const messages = ref<ChatMessage[]>([])
const quickQuestions = ref<string[]>(pickRandomQuestions())
const input = ref('')
const thinking = ref(false)
const chatError = ref('')
const lastFailedMessage = ref<string | null>(null)
const sessionId = ref<string | null>(null)
const listRef = ref<HTMLElement | null>(null)
let messageSeq = 0

const nowMs = ref(Date.now())
let clockTimer: ReturnType<typeof setInterval> | null = null

const showPayment = ref(false)
const paymentPayload = ref<BookingCreatedVO | null>(null)
let paymentToken: string | null = null
const confirmingToken = ref<string | null>(null)
/** confirmToken -> 终态文案；存在即禁用卡片按钮 */
const cardStatus = ref<Record<string, string>>({})

let pollTimer: ReturnType<typeof setTimeout> | null = null
let pollTimerResolve: (() => void) | null = null
let pollCancelled = false

/** 当前进行中的 chat 轮次：用于停止取消与忽略迟到响应，防止旧轮次覆盖新轮次状态 */
let chatAbort: AbortController | null = null
let activeTurnId: string | null = null
let disposed = false
const cancelledTurnIds = new Set<string>()

function createTurnId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `turn-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`
}

const canSend = computed(() => !thinking.value && input.value.trim().length > 0)

async function scrollToBottom(): Promise<void> {
  await nextTick()
  const el = listRef.value
  if (el) {
    el.scrollTop = el.scrollHeight
  }
}

function stopClock(): void {
  if (clockTimer !== null) {
    clearInterval(clockTimer)
    clockTimer = null
  }
}

function cancelPolling(): void {
  pollCancelled = true
  if (pollTimer !== null) {
    clearTimeout(pollTimer)
    pollTimer = null
  }
  pollTimerResolve?.()
  pollTimerResolve = null
}

function waitNextPoll(ms: number): Promise<boolean> {
  return new Promise((resolve) => {
    pollTimerResolve = () => resolve(false)
    pollTimer = setTimeout(() => {
      pollTimer = null
      pollTimerResolve = null
      resolve(!pollCancelled)
    }, ms)
  })
}

type PollOutcome =
  | { kind: 'success'; booking: BookingCreatedVO }
  | { kind: 'failed'; code?: number | null; message?: string | null }
  | { kind: 'timeout' }
  | { kind: 'aborted' }

async function pollCreationStatus(reservationId: string): Promise<PollOutcome> {
  const deadline = Date.now() + POLL_TIMEOUT_MS
  while (!pollCancelled) {
    try {
      const result = await getBookingCreationStatus(reservationId)
      if (pollCancelled) {
        return { kind: 'aborted' }
      }
      if (result.status === 'SUCCESS' && result.booking) {
        return { kind: 'success', booking: result.booking }
      }
      if (result.status === 'FAILED') {
        return { kind: 'failed', code: result.code, message: result.message }
      }
    } catch (error) {
      if (pollCancelled) {
        return { kind: 'aborted' }
      }
      if (error instanceof ApiError) {
        if (error.httpStatus === 401 || error.code === 40101 || error.code === 40102) {
          return { kind: 'aborted' }
        }
        if (error.httpStatus === 403 || error.code === 40302) {
          return { kind: 'failed', code: error.code || 40302, message: error.message }
        }
      }
      // 网络/5xx：下一次 tick 重试，直到总超时
    }
    const remaining = deadline - Date.now()
    if (remaining <= 0) {
      break
    }
    const alive = await waitNextPoll(Math.min(POLL_INTERVAL_MS, remaining))
    if (!alive) {
      return { kind: 'aborted' }
    }
  }
  return pollCancelled ? { kind: 'aborted' } : { kind: 'timeout' }
}

function chatErrorText(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.httpStatus === 401 || error.code === 40101 || error.code === 40102) {
      return ''
    }
    if (error.code === 50301) {
      return 'AI 不可用，请稍后再试'
    }
    if (error.code === 42901) {
      return '请求过于频繁，请稍后再试'
    }
    return error.message || '请求失败，请稍后再试'
  }
  return '网络异常，请检查网络后重试'
}

async function submitMessage(text: string, appendUser: boolean): Promise<void> {
  if (thinking.value) {
    return
  }
  const trimmed = text.trim()
  if (!trimmed) {
    return
  }
  // 500 字静默限制（输入框 maxlength=500 已截断，这里兜底直接忽略超长提交）
  if (trimmed.length > MAX_MESSAGE_LENGTH) {
    return
  }

  const turnId = createTurnId()
  const controller = new AbortController()

  if (appendUser) {
    messageSeq += 1
    messages.value.push({ id: messageSeq, role: 'user', text: trimmed })
  }

  input.value = ''
  chatError.value = ''
  lastFailedMessage.value = null
  activeTurnId = turnId
  chatAbort = controller
  thinking.value = true
  void scrollToBottom()

  try {
    const response = await aiChat(
      { message: trimmed, sessionId: sessionId.value, turnId },
      controller.signal,
    )
    // 已点击停止或已离开页面：结果即使晚到也丢弃，不写入会话展示
    if (disposed || cancelledTurnIds.has(turnId)) {
      return
    }
    sessionId.value = response.sessionId
    messageSeq += 1
    messages.value.push({
      id: messageSeq,
      role: 'assistant',
      text: response.reply,
      proposal: response.proposal ?? null,
      attachments: Array.isArray(response.attachments)
        ? response.attachments.slice(0, 4)
        : null,
    })
  } catch (error) {
    // 主动取消（AbortController 经 request 层转成 network ApiError）或已点击停止：静默忽略
    if (disposed || cancelledTurnIds.has(turnId)) {
      return
    }
    if (error instanceof Error && error.name === 'CanceledError') {
      return
    }
    const message = chatErrorText(error)
    if (message) {
      chatError.value = message
      lastFailedMessage.value = trimmed
    }
  } finally {
    if (activeTurnId === turnId) {
      activeTurnId = null
      chatAbort = null
      thinking.value = false
    }
    if (!disposed) {
      void scrollToBottom()
    }
  }
}

function onSend(): void {
  if (!canSend.value) {
    return
  }
  void submitMessage(input.value, true)
}

function onStop(): void {
  if (!thinking.value || !activeTurnId) {
    return
  }
  const turnId = activeTurnId
  cancelledTurnIds.add(turnId)
  const controller = chatAbort
  chatAbort = null
  activeTurnId = null
  thinking.value = false
  chatError.value = ''
  lastFailedMessage.value = null

  // 1) 中止当前 axios 请求；2) 通知后端标记 turnId 取消（幂等、失败不弹错）
  controller?.abort()
  void aiChatCancel({ turnId, sessionId: sessionId.value }).catch(() => {
    // 本地已中止且迟到结果已拦截；取消接口异常不打扰用户
  })

  // 3) 保留用户气泡，在其下固定显示 AI 气泡「已取消」
  messageSeq += 1
  messages.value.push({
    id: messageSeq,
    role: 'assistant',
    text: '已取消',
    proposal: null,
    attachments: null,
  })
  void scrollToBottom()
}

function retryLast(): void {
  if (lastFailedMessage.value && !thinking.value) {
    void submitMessage(lastFailedMessage.value, false)
  }
}

function askQuick(question: string): void {
  if (thinking.value) {
    return
  }
  void submitMessage(question, true)
}

function isExpired(proposal: AiProposal): boolean {
  const expires = Date.parse(proposal.expiresAt)
  return !Number.isFinite(expires) || expires <= nowMs.value
}

function setCardStatus(token: string, text: string): void {
  cardStatus.value = { ...cardStatus.value, [token]: text }
}

function openPayment(booking: BookingCreatedVO, token: string): void {
  paymentPayload.value = booking
  paymentToken = token
  setCardStatus(token, '已确认，请完成支付')
  showPayment.value = true
}

function applyConfirmFailure(
  code: number | null | undefined,
  message: string | null | undefined,
  token: string,
): void {
  const fallback = message?.trim() || ''
  switch (code) {
    case 40901:
      showToast('该时段刚被订走，请重新选择')
      setCardStatus(token, '已失效，请重新询问')
      break
    case 40902:
      showToast('预约状态已变化，请刷新后重试')
      setCardStatus(token, '状态已变化，请重新询问')
      break
    case 40903:
      showToast('确认已过期或已处理，请重新询问')
      setCardStatus(token, '已失效，请重新询问')
      break
    case 40302:
      showToast('无权操作该预约')
      setCardStatus(token, '无权操作')
      break
    case 42901:
      showToast('请求过于频繁，请稍后再试')
      break
    case 50301:
      showToast('AI 不可用，请稍后再试')
      break
    default:
      showToast(fallback || '确认失败，请稍后重试')
  }
}

function handleConfirmError(error: unknown, token: string): void {
  if (error instanceof ApiError) {
    if (error.httpStatus === 401 || error.code === 40101 || error.code === 40102) {
      return
    }
    applyConfirmFailure(error.code || error.httpStatus, error.message, token)
    return
  }
  showToast('网络异常，请稍后重试')
}

async function onConfirm(proposal: AiProposal): Promise<void> {
  const token = proposal.confirmToken
  if (confirmingToken.value !== null || cardStatus.value[token]) {
    return
  }
  if (isExpired(proposal)) {
    setCardStatus(token, '已失效，请重新询问')
    return
  }

  confirmingToken.value = token
  try {
    const result = await aiConfirm(token)
    if (proposal.type === 'CANCEL') {
      if (result === null) {
        showToast('已取消预约')
        setCardStatus(token, '已取消')
      } else {
        showToast('取消结果异常，请到「我的预约」核对')
        setCardStatus(token, '请核对预约状态')
      }
      return
    }

    if (result === null) {
      showToast('确认结果异常，请到「我的预约」核对')
      setCardStatus(token, '请核对预约状态')
      return
    }
    if (isCreationAccepted(result)) {
      const outcome = await pollCreationStatus(result.reservationId)
      if (outcome.kind === 'aborted') {
        return
      }
      if (outcome.kind === 'success') {
        openPayment(outcome.booking, token)
        return
      }
      if (outcome.kind === 'timeout') {
        showToast('预约处理中，请稍后到「我的预约」查看')
        setCardStatus(token, '预约处理中，请稍后到「我的预约」查看')
        return
      }
      applyConfirmFailure(outcome.code, outcome.message, token)
      return
    }
    openPayment(result, token)
  } catch (error) {
    handleConfirmError(error, token)
  } finally {
    confirmingToken.value = null
  }
}

function onPaid(): void {
  showPayment.value = false
  if (paymentToken) {
    setCardStatus(paymentToken, '已支付，请到「我的预约」查看')
  }
  paymentToken = null
}

function onPaymentCancelled(): void {
  if (paymentToken) {
    setCardStatus(paymentToken, '支付已关闭，请重新询问')
  }
  paymentToken = null
}

function goBack(): void {
  router.back()
}

onMounted(() => {
  nowMs.value = Date.now()
  quickQuestions.value = pickRandomQuestions()
  clockTimer = setInterval(() => {
    nowMs.value = Date.now()
  }, 1000)
})

onBeforeUnmount(() => {
  disposed = true
  stopClock()
  cancelPolling()
  if (activeTurnId) {
    cancelledTurnIds.add(activeTurnId)
  }
  chatAbort?.abort()
  chatAbort = null
  activeTurnId = null
})
</script>

<template>
  <div class="ai-page">
    <header class="ai-nav">
      <button type="button" class="ai-nav__back" aria-label="返回" @click="goBack">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M14.5 5 8 12l6.5 7" /></svg>
      </button>
      <h1 class="ai-nav__title">AI 助手</h1>
    </header>

    <main ref="listRef" class="ai-list">
      <section v-if="messages.length === 0 && !thinking && !chatError" class="ai-empty-state">
        <h2 class="ai-empty-state__title">有什么想唱的？</h2>
        <p class="ai-empty-state__sub">告诉我门店、时间和人数，我来帮你查包厢、选套餐、准备预约。</p>
        <div class="ai-quick" data-testid="quick-questions">
          <button
            v-for="q in quickQuestions"
            :key="q"
            type="button"
            class="ai-quick__chip"
            @click="askQuick(q)"
          >
            {{ q }}
          </button>
        </div>
      </section>

      <template v-for="msg in messages" :key="msg.id">
        <div v-if="msg.role === 'user'" class="msg msg--user">
          <div class="bubble bubble--user">{{ msg.text }}</div>
        </div>
        <div v-else class="msg msg--ai">
          <div class="ai-avatar" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 2.8c.7 4.7 2.2 6.2 6.9 6.9-4.7.7-6.2 2.2-6.9 6.9-.7-4.7-2.2-6.2-6.9-6.9 4.7-.7 6.2-2.2 6.9-6.9Z" /></svg>
          </div>
          <div class="ai-body">
            <div class="bubble bubble--ai">{{ msg.text }}</div>
            <div v-if="msg.attachments && msg.attachments.length" class="ai-attach">
              <AiAttachmentCard
                v-for="(att, idx) in msg.attachments.slice(0, 4)"
                :key="idx"
                :attachment="att"
              />
            </div>
            <AiProposalCard
              v-if="msg.proposal"
              :proposal="msg.proposal"
              :now-ms="nowMs"
              :confirming="confirmingToken === msg.proposal.confirmToken"
              :disabled="confirmingToken !== null || Boolean(cardStatus[msg.proposal.confirmToken])"
              :status-label="cardStatus[msg.proposal.confirmToken] || ''"
              @confirm="onConfirm"
            />
          </div>
        </div>
      </template>

      <div v-if="thinking" class="msg msg--ai" data-testid="thinking-bubble">
        <div class="ai-avatar" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 2.8c.7 4.7 2.2 6.2 6.9 6.9-4.7.7-6.2 2.2-6.9 6.9-.7-4.7-2.2-6.2-6.9-6.9 4.7-.7 6.2-2.2 6.9-6.9Z" /></svg>
        </div>
        <div class="ai-body">
          <div class="bubble bubble--ai bubble--thinking">
            <span class="dot" /><span class="dot" /><span class="dot" />
            <span>正在思考…</span>
          </div>
        </div>
      </div>

      <AiErrorBar v-if="chatError" :text="chatError" @retry="retryLast" />
    </main>

    <AiComposer v-model="input" :thinking="thinking" @send="onSend" @stop="onStop" />

    <PaymentSheet
      v-model:show="showPayment"
      :payload="paymentPayload"
      @paid="onPaid"
      @cancelled="onPaymentCancelled"
    />
  </div>
</template>

<style scoped>
.ai-page {
  --ai-bg: #f5f6f7;
  --ai-surface: #ffffff;
  --ai-brand: #4ec24b;
  --ai-brand-deep: #2f7a2c;
  --ai-brand-soft: #eaf7e4;
  --ai-text: #1f2329;
  --ai-text-2: #5f6670;
  --ai-text-3: #8a8f99;

  display: flex;
  flex-direction: column;
  height: 100vh;
  height: 100dvh;
  overflow: hidden;
  background: var(--ai-bg);
  color: var(--ai-text);
  font-size: 15px;
  line-height: 1.5;
  font-variant-numeric: tabular-nums;
}

.ai-nav {
  flex: 0 0 44px;
  height: 44px;
  display: flex;
  align-items: center;
  padding: 0 6px;
  position: relative;
  background: var(--ai-surface);
}

.ai-nav__back {
  width: 38px;
  height: 38px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--ai-text);
  border: 0;
  background: transparent;
  padding: 0;
  cursor: pointer;
}

.ai-nav__back svg {
  width: 22px;
  height: 22px;
}

.ai-nav__title {
  position: absolute;
  left: 50%;
  transform: translateX(-50%);
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  line-height: 24px;
  color: var(--ai-text);
  letter-spacing: 0.1px;
}

.ai-list {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 12px 12px;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
}

.ai-empty-state {
  padding: 40px 4px 12px;
}

.ai-empty-state__title {
  margin: 0;
  font-size: 22px;
  line-height: 30px;
  font-weight: 600;
  color: var(--ai-text);
}

.ai-empty-state__sub {
  margin: 8px 0 0;
  font-size: 14px;
  line-height: 21px;
  color: var(--ai-text-2);
}

.ai-quick {
  margin-top: 20px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
}

.ai-quick__chip {
  max-width: 100%;
  min-height: 36px;
  padding: 7px 13px;
  border: 1px solid #dfeadd;
  border-radius: 18px;
  background: var(--ai-surface);
  color: #2f7a2c;
  font-size: 13px;
  line-height: 20px;
  font-family: inherit;
  text-align: left;
  box-sizing: border-box;
  cursor: pointer;
}

.ai-quick__chip:active {
  background: #eaf7e4;
}

.msg {
  margin-bottom: 12px;
}

.msg--user {
  display: flex;
  justify-content: flex-end;
}

.msg--ai {
  display: block;
}

.ai-avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--ai-brand-soft);
  color: var(--ai-brand-deep);
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 6px;
}

.ai-avatar svg {
  width: 16px;
  height: 16px;
}

.ai-body {
  width: 82%;
  max-width: 82%;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
}

.bubble {
  font-size: 15px;
  line-height: 24px;
  padding: 10px 14px;
  word-break: break-word;
  white-space: pre-wrap;
  box-sizing: border-box;
}

.bubble--user {
  max-width: 82%;
  background: #4ec24b;
  color: #fff;
  font-weight: 500;
  border-radius: 18px 18px 4px 18px;
}

.bubble--ai {
  max-width: 100%;
  background: var(--ai-surface);
  color: var(--ai-text);
  border-radius: 4px 18px 18px 18px;
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.04);
}

.bubble--thinking {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--ai-text-3);
  font-size: 13px;
  line-height: 18px;
  padding: 9px 14px;
}

.dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #9bbf8f;
  animation: ai-blink 1.2s ease-in-out infinite;
  flex: 0 0 auto;
}

.dot:nth-child(2) {
  animation-delay: 0.18s;
}

.dot:nth-child(3) {
  animation-delay: 0.36s;
}

@keyframes ai-blink {
  0%,
  80%,
  100% {
    opacity: 0.28;
  }
  40% {
    opacity: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .dot {
    animation: none !important;
  }
}

.ai-attach {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 8px;
}
</style>
