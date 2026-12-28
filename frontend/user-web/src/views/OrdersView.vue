<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import dayjs from 'dayjs'
import PageState from '@/components/PageState.vue'
import PaymentSheet from '@/components/PaymentSheet.vue'
import { cancelBooking, pageMyBookings } from '@/api/booking'
import { getErrorMessage } from '@/utils/request'
import { formatAmount } from '@/utils/format'
import type { BookingCreatedVO, BookingStatus, BookingVO } from '@/types/booking'

/**
 * 订单列表（原型 06-订单 + §4.6）
 * - tab：全部 / 待使用 / 使用中 / 已完成 / 已取消（EXPIRED 并入已取消）
 * - 接口：GET /api/bookings；`GET /api/orders` 尚未合并（M4-10 在途）→ 只用预约接口，不造假数据
 * - 三态：加载中 / 空 / 失败重试；接口 404 时不白屏也不弹错轰炸
 */
const router = useRouter()
const route = useRoute()

type TabKey = '' | 'CONFIRMED' | 'IN_USE' | 'COMPLETED' | 'CANCELLED'

const TABS: { key: TabKey; label: string }[] = [
  { key: '', label: '全部' },
  { key: 'CONFIRMED', label: '待使用' },
  { key: 'IN_USE', label: '使用中' },
  { key: 'COMPLETED', label: '已完成' },
  { key: 'CANCELLED', label: '已取消' },
]

const STATUS_TEXT: Record<BookingStatus, string> = {
  PENDING_PAYMENT: '待支付',
  CONFIRMED: '待使用',
  IN_USE: '使用中',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  EXPIRED: '已超时',
}

const activeTab = ref<TabKey>('')
const bookings = ref<BookingVO[]>([])
const loading = ref(false)
const errorMessage = ref('')
const page = ref(1)
const total = ref(0)

const showPayment = ref(false)
const paymentPayload = ref<BookingCreatedVO | null>(null)

const PAGE_SIZE = 10
const isEmpty = computed(
  () => !loading.value && errorMessage.value === '' && bookings.value.length === 0,
)
const hasMore = computed(() => bookings.value.length < total.value)

function normalizeTab(value: unknown): TabKey {
  const keys = TABS.map((item) => item.key)
  return keys.includes(value as TabKey) ? (value as TabKey) : ''
}

async function fetchPage(next: number): Promise<void> {
  if (activeTab.value === 'CANCELLED') {
    // 已取消 = CANCELLED + EXPIRED，列表接口只接受单个状态，这里合并后本地分页
    if (next === 1) {
      const [cancelled, expired] = await Promise.all([
        pageMyBookings({ page: 1, size: 50, status: 'CANCELLED' }, { silent: true }),
        pageMyBookings({ page: 1, size: 50, status: 'EXPIRED' }, { silent: true }),
      ])
      const merged = [...cancelled.records, ...expired.records].sort((a, b) =>
        b.createdAt.localeCompare(a.createdAt),
      )
      bookings.value = merged.slice(0, PAGE_SIZE)
      total.value = merged.length
    } else {
      bookings.value = bookings.value.slice(0, bookings.value.length + PAGE_SIZE)
    }
    page.value = next
    return
  }

  const result = await pageMyBookings(
    {
      page: next,
      size: PAGE_SIZE,
      status: activeTab.value === '' ? undefined : activeTab.value,
    },
    { silent: true },
  )
  bookings.value = next === 1 ? result.records : [...bookings.value, ...result.records]
  total.value = result.total
  page.value = next
}

async function reload(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    await fetchPage(1)
  } catch (error) {
    bookings.value = []
    total.value = 0
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

async function loadMore(): Promise<void> {
  if (!hasMore.value) {
    return
  }
  try {
    await fetchPage(page.value + 1)
  } catch (error) {
    showToast(getErrorMessage(error))
  }
}

function changeTab(key: TabKey): void {
  if (activeTab.value === key) {
    return
  }
  activeTab.value = key
  bookings.value = []
  total.value = 0
  void reload()
}

async function onCancel(booking: BookingVO): Promise<void> {
  try {
    await showConfirmDialog({
      title: '取消预约',
      message: '确定取消这条预约？取消后时段会被释放。',
      confirmButtonText: '取消预约',
      cancelButtonText: '再想想',
    })
  } catch {
    return
  }
  try {
    await cancelBooking(booking.bookingId)
    showToast('已取消')
    await reload()
  } catch (error) {
    showToast(getErrorMessage(error))
  }
}

function canCancel(booking: BookingVO): boolean {
  return booking.bookingStatus === 'PENDING_PAYMENT' || booking.bookingStatus === 'CONFIRMED'
}

function goDetail(booking: BookingVO): void {
  void router.push(`/bookings/${booking.bookingId}`)
}

function onPay(booking: BookingVO): void {
  if (!booking.orderId || !booking.expiresAt) {
    showToast('该预约没有关联订单，无法支付')
    return
  }
  paymentPayload.value = {
    bookingId: booking.bookingId,
    bookingNo: booking.bookingNo,
    orderId: booking.orderId,
    orderNo: booking.orderNo ?? '',
    bookingStatus: 'PENDING_PAYMENT',
    paymentStatus: 'PENDING_PAYMENT',
    startTime: booking.startTime,
    endTime: booking.endTime,
    expiresAt: booking.expiresAt,
    payableAmount: booking.packagePrice,
  }
  showPayment.value = true
}

function onPaid(): void {
  showPayment.value = false
  void reload()
}

/** 支付窗左键取消（含 40902 已关闭）：刷新列表 */
function onPaymentCancelled(): void {
  void reload()
}


function timeText(iso: string): string {
  return dayjs(iso).format('YYYY-MM-DD HH:mm')
}


const STATUS_TAG: Record<BookingStatus, string> = {
  PENDING_PAYMENT: 'tag--warn',
  CONFIRMED: 'tag--ok',
  IN_USE: 'tag--ok',
  COMPLETED: 'tag--muted',
  CANCELLED: 'tag--muted',
  EXPIRED: 'tag--muted',
}

function hm(iso: string): string {
  return dayjs(iso).format('HH:mm')
}

function md(iso: string): string {
  return dayjs(iso).format('M/D')
}

function isCrossDay(start: string, end: string): boolean {
  return dayjs(start).format('YYYY-MM-DD') !== dayjs(end).format('YYYY-MM-DD')
}

function durationText(booking: BookingVO): string {
  const minutes = booking.durationMinutes
  if (!minutes) {
    return ''
  }
  return minutes % 60 === 0 ? `共${minutes / 60}小时` : `共${minutes}分钟`
}

function goBack(): void {
  router.back()
}

watch(
  () => route.query.status,
  (value) => {
    const next = normalizeTab(value)
    if (next !== activeTab.value) {
      activeTab.value = next
      bookings.value = []
      total.value = 0
      void reload()
    }
  },
)

onMounted(() => {
  activeTab.value = normalizeTab(route.query.status)
  void reload()
})
</script>

<template>
  <div class="ktv-page orders-page">
    <header class="k-topbar">
      <button
        type="button"
        class="k-iconbtn"
        aria-label="返回"
        @click="goBack"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.5 5 8 12l6.5 7" /></svg>
      </button>
      <span class="k-topbar__title">我的预约</span>
      <span class="k-spacer" />
    </header>

    <div class="orders-tabs" role="tablist" aria-label="预约状态">
      <button
        v-for="tab in TABS"
        :key="tab.label"
        type="button"
        role="tab"
        :aria-selected="activeTab === tab.key"
        class="orders-tab"
        :class="{ 'is-active': activeTab === tab.key }"
        @click="changeTab(tab.key)"
      >
        {{ tab.label }}
      </button>
    </div>

    <PageState
      :loading="loading"
      :error="errorMessage"
      :empty="isEmpty"
      empty-text="暂无相关预约"
      @retry="reload"
    >
      <ul class="cards">
        <li
          v-for="item in bookings"
          :key="item.bookingId"
          class="order-card"
          role="button"
          tabindex="0"
          @click="goDetail(item)"
          @keyup.enter="goDetail(item)"
        >
          <div class="order-card__top">
            <span class="order-card__store">{{ item.storeName }}</span>
            <span class="tag" :class="STATUS_TAG[item.bookingStatus]">{{ STATUS_TEXT[item.bookingStatus] }}</span>
          </div>
          <div class="order-card__room">
            {{ item.roomName }}<small>{{ item.roomTypeName }} · {{ item.setMealName }}</small>
          </div>

          <div class="order-time">
            <div class="order-time__side">
              <em>开始</em>
              <b>{{ hm(item.startTime) }}</b>
              <small>{{ md(item.startTime) }}</small>
            </div>
            <div class="order-time__mid">
              <span>{{ durationText(item) }}</span>
              <i />
            </div>
            <div class="order-time__side order-time__side--right">
              <em>结束</em>
              <b>{{ hm(item.endTime) }}</b>
              <small>{{ isCrossDay(item.startTime, item.endTime) ? '次日' : md(item.endTime) }}</small>
            </div>
          </div>

          <div class="order-card__foot">
            <span>下单 {{ timeText(item.createdAt) }}</span>
            <span class="order-card__amount">{{ item.paymentStatus === 'PAID' ? '实付' : '应付' }} <b>{{ formatAmount(item.packagePrice) }}</b></span>
          </div>

          <div class="order-card__acts">
            <button
              v-if="canCancel(item)"
              type="button"
              class="k-btn--sm-danger"
              @click.stop="onCancel(item)"
            >
              取消预约
            </button>
            <button
              v-if="item.bookingStatus === 'PENDING_PAYMENT'"
              type="button"
              class="k-btn k-btn--primary k-btn--sm"
              @click.stop="onPay(item)"
            >
              去支付
            </button>
            <button
              type="button"
              class="k-btn k-btn--ghost k-btn--sm"
              @click.stop="goDetail(item)"
            >
              查看详情
            </button>
          </div>
        </li>
      </ul>

      <button
        v-if="hasMore"
        type="button"
        class="load-more"
        @click="loadMore"
      >
        加载更多
      </button>
    </PageState>

    <PaymentSheet
      v-model:show="showPayment"
      :payload="paymentPayload"
      @paid="onPaid"
      @cancelled="onPaymentCancelled"
    />
  </div>
</template>

<style scoped>
.orders-page {
  padding-bottom: 24px;
}

.orders-tabs {
  position: sticky;
  top: 0;
  z-index: 9;
  display: flex;
  gap: 18px;
  padding: 4px 16px 0;
  background: var(--bg);
  overflow-x: auto;
  scrollbar-width: none;
  border-bottom: 1px solid var(--line);
}

.orders-tabs::-webkit-scrollbar {
  display: none;
}

.orders-tab {
  flex: 0 0 auto;
  position: relative;
  height: 46px;
  padding: 0 2px;
  border: 0;
  background: transparent;
  font-size: 14px;
  font-weight: 600;
  font-family: inherit;
  color: var(--t3);
}

.orders-tab.is-active {
  color: var(--t1);
  font-weight: 800;
}

.orders-tab.is-active::after {
  content: '';
  position: absolute;
  left: 50%;
  bottom: 0;
  width: 22px;
  height: 3px;
  border-radius: 2px;
  background: var(--primary);
  transform: translateX(-50%);
}

.cards {
  margin: 0;
  padding: 12px 16px 8px;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.order-card {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 20px;
  padding: 14px 14px 12px;
  cursor: pointer;
}

.order-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.order-card__store {
  font-size: 14px;
  font-weight: 700;
  color: var(--t2);
  min-width: 0;
  word-break: break-word;
}

.order-card__room {
  margin-top: 9px;
  font-size: 16px;
  font-weight: 800;
  color: var(--t1);
  line-height: 1.3;
}

.order-card__room small {
  font-size: 12px;
  font-weight: 500;
  color: var(--t3);
  margin-left: 6px;
}

.order-time {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
  padding: 11px 12px;
  border-radius: 14px;
  background: var(--surface-2);
  border: 1px dashed var(--line-2);
}

.order-time__side {
  display: flex;
  flex-direction: column;
  gap: 1px;
  flex: 0 0 auto;
}

.order-time__side em {
  font-style: normal;
  font-size: 12px;
  font-weight: 600;
  color: var(--t3);
}

.order-time__side b {
  font-family: var(--num);
  font-size: 20px;
  font-weight: 700;
  color: var(--t1);
  line-height: 1.15;
}

.order-time__side small {
  font-size: 12px;
  color: var(--t3);
  font-family: var(--num);
  font-weight: 600;
}

.order-time__side--right {
  align-items: flex-end;
}

.order-time__mid {
  flex: 1 1 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  color: var(--t3);
  font-size: 12px;
  min-width: 0;
  text-align: center;
}

.order-time__mid i {
  display: block;
  width: 100%;
  height: 1px;
  background: var(--line-2);
  position: relative;
}

.order-time__mid i::after {
  content: '';
  position: absolute;
  right: 0;
  top: -3px;
  border-left: 5px solid var(--line-2);
  border-top: 3.5px solid transparent;
  border-bottom: 3.5px solid transparent;
}

.order-card__foot {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-top: 11px;
  font-size: 12px;
  color: var(--t3);
  font-family: var(--num);
}

.order-card__amount {
  white-space: nowrap;
}

.order-card__amount b {
  font-size: 17px;
  color: var(--accent-ink);
  font-weight: 700;
  margin-left: 3px;
}

.order-card__acts {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 11px;
  padding-top: 11px;
  border-top: 1px solid var(--line);
}

.load-more {
  width: calc(100% - 32px);
  height: 44px;
  margin: 2px 16px 26px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: #fff;
  font-size: 14px;
  font-weight: 600;
  color: var(--t2);
  font-family: inherit;
}
</style>
