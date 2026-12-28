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

function amountLabel(booking: BookingVO): string {
  return booking.paymentStatus === 'PAID' ? '实付金额' : '应付金额'
}

function timeText(iso: string): string {
  return dayjs(iso).format('YYYY-MM-DD HH:mm')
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
  <div class="ktv-page orders">
    <van-nav-bar
      title="订单"
      left-arrow
      @click-left="goBack"
    />

    <div class="tabs">
      <button
        v-for="tab in TABS"
        :key="tab.label"
        type="button"
        class="tabs__item"
        :class="{ 'tabs__item--active': activeTab === tab.key }"
        @click="changeTab(tab.key)"
      >
        {{ tab.label }}
      </button>
    </div>

    <PageState
      :loading="loading"
      :error="errorMessage"
      :empty="isEmpty"
      empty-text="暂无订单"
      @retry="reload"
    >
      <ul class="cards">
        <li
          v-for="item in bookings"
          :key="item.bookingId"
          class="card"
        >
          <div class="card__head">
            <span class="card__store">
              <van-icon name="shop-o" />
              【{{ item.storeName }}】
            </span>
            <span class="card__status">{{ STATUS_TEXT[item.bookingStatus] }}</span>
          </div>

          <div class="card__body">
            <div class="card__thumb">
              <span>KTV</span>
            </div>
            <div class="card__info">
              <p class="card__room">
                {{ item.roomName }}　【{{ item.roomTypeName || '包厢' }}】
              </p>
              <p class="card__meta">
                下单时间：{{ timeText(item.createdAt) }}
              </p>
              <p class="card__amount">
                {{ amountLabel(item) }}：<span>{{ formatAmount(item.packagePrice) }}</span>
              </p>
            </div>
          </div>

          <div class="timeline">
            <div class="timeline__side">
              <span class="timeline__dot timeline__dot--start">起</span>
              <span class="timeline__date">{{ timeText(item.startTime) }}</span>
            </div>
            <div class="timeline__mid">
              <span class="timeline__duration">{{ durationText(item) }}</span>
              <span class="timeline__line" />
            </div>
            <div class="timeline__side timeline__side--right">
              <span class="timeline__dot timeline__dot--end">止</span>
              <span class="timeline__date">{{ timeText(item.endTime) }}</span>
            </div>
          </div>

          <div class="card__actions">
            <button
              v-if="canCancel(item)"
              type="button"
              class="btn btn--ghost"
              @click="onCancel(item)"
            >
              取消预约
            </button>
            <button
              v-if="item.bookingStatus === 'PENDING_PAYMENT'"
              type="button"
              class="btn btn--ghost"
              @click="onPay(item)"
            >
              去支付
            </button>
            <button
              type="button"
              class="btn btn--ghost"
              @click="goDetail(item)"
            >
              查看详情
            </button>
            <button
              type="button"
              class="btn btn--ph"
              @click="showToast('暂未开放')"
            >
              评价
            </button>
          </div>
        </li>
      </ul>

      <div
        v-if="hasMore"
        class="load-more"
      >
        <button
          type="button"
          @click="loadMore"
        >
          加载更多
        </button>
      </div>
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
.orders {
  padding-bottom: 24px;
  background: var(--page-bg);
}

.tabs {
  display: flex;
  gap: 18px;
  padding: 12px 16px 8px;
  background: #fff;
  overflow-x: auto;
}

.tabs__item {
  position: relative;
  flex: 0 0 auto;
  padding: 4px 0 8px;
  border: none;
  background: transparent;
  font-size: 14px;
  color: #6b7280;
}

.tabs__item--active {
  color: var(--text-main);
  font-weight: 600;
}

.tabs__item--active::after {
  content: '';
  position: absolute;
  left: 50%;
  bottom: 0;
  width: 20px;
  height: 3px;
  border-radius: 2px;
  background: var(--brand-green-deep);
  transform: translateX(-50%);
}

.cards {
  margin: 12px 16px 0;
  padding: 0;
  list-style: none;
}

.card {
  margin-bottom: 12px;
  padding: 14px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.card__store {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-main);
}

.card__status {
  flex: 0 0 auto;
  font-size: 12px;
  color: var(--brand-green-deep);
}

.card__body {
  display: flex;
  gap: 10px;
  margin-top: 12px;
}

.card__thumb {
  width: 72px;
  height: 72px;
  flex: 0 0 72px;
  border-radius: 10px;
  background: linear-gradient(150deg, #2f7a2c 0%, var(--brand-green) 100%);
  color: #fff;
  font-size: 12px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.card__info {
  flex: 1 1 0;
  min-width: 0;
}

.card__room {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-main);
}

.card__meta {
  margin: 6px 0 0;
  font-size: 12px;
  color: #8a8f99;
}

.card__amount {
  margin: 4px 0 0;
  font-size: 12px;
  color: #8a8f99;
}

.card__amount span {
  color: var(--price-orange);
  font-size: 14px;
  font-weight: 600;
}

.timeline {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  padding: 10px;
  border-radius: 10px;
  background: var(--page-bg);
}

.timeline__side {
  display: flex;
  align-items: center;
  gap: 6px;
}

.timeline__side--right {
  margin-left: auto;
}

.timeline__dot {
  width: 20px;
  height: 20px;
  border-radius: 50%;
  font-size: 10px;
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.timeline__dot--start {
  background: var(--brand-green);
}

.timeline__dot--end {
  background: var(--price-orange);
}

.timeline__date {
  font-size: 11px;
  color: #4b5563;
}

.timeline__mid {
  flex: 1 1 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.timeline__duration {
  font-size: 11px;
  color: var(--brand-green-deep);
}

.timeline__line {
  width: 100%;
  height: 1px;
  background: #dfe3e1;
}

.card__actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
}

.btn {
  min-height: 32px;
  padding: 0 14px;
  border-radius: 8px;
  font-size: 13px;
}

.btn--ghost {
  border: 1px solid #eceff1;
  background: #fff;
  color: #4b5563;
}

.btn--ph {
  border: none;
  background: var(--page-bg);
  color: #b0b5bd;
}

.load-more {
  padding: 4px 16px 24px;
  text-align: center;
}

.load-more button {
  padding: 8px 20px;
  border: 1px solid #eceff1;
  border-radius: 999px;
  background: #fff;
  color: #4b5563;
  font-size: 13px;
}
</style>
