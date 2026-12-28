<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast, type PickerOption } from 'vant'
import dayjs from 'dayjs'
import utc from 'dayjs/plugin/utc'
import timezone from 'dayjs/plugin/timezone'
import PageState from '@/components/PageState.vue'
import AvailabilityBar from '@/components/AvailabilityBar.vue'
import PaymentSheet from '@/components/PaymentSheet.vue'
import { browseRoomDetail, getStore } from '@/api/store'
import {
  createBooking,
  getBookingCreationStatus,
  getRoomRealtimeDetail,
  isCreationAccepted,
} from '@/api/booking'
import { ApiError, getErrorMessage } from '@/utils/request'
import { formatAmount, formatDuration } from '@/utils/format'
import type { BookingCreatedVO, RoomRealtimeDetailVO } from '@/types/booking'
import type { BrowseRoomVO, PackageVO, StoreVO } from '@/types/store'

dayjs.extend(utc)
dayjs.extend(timezone)

/**
 * 预定页（原型 04 + M4-12）
 *
 * 静态信息与套餐取 rooms/{id}/browse，房态/时间轴/推荐时间取 room-realtime/{roomId}，
 * 两接口按 roomId 在页面层合并：
 * - displayStart/displayEnd 只喂时间轴，刻度每小时一个
 * - 开始时间默认值直接用 suggestedStartTime（原样到分钟，19:33 就是 19:33）
 * - 选中的开始时刻以**完整 ISO**保存，提交时原样发送，不做 date + HH:mm 拼接
 * - 结束 = 开始 + 套餐时长，只读
 */
const props = defineProps<{ storeId: string; roomId: string }>()

const TZ = 'Asia/Shanghai'
const router = useRouter()
const route = useRoute()

const store = ref<StoreVO | null>(null)
const room = ref<BrowseRoomVO | null>(null)
const packages = ref<PackageVO[]>([])
const loading = ref(false)
const errorMessage = ref('')

const realtime = ref<RoomRealtimeDetailVO | null>(null)
const realtimeLoading = ref(false)
const realtimeError = ref('')

const activeDate = ref('')
const activePackageId = ref('')
/** 选中的开始时刻：完整 ISO（含 +08:00），提交直接用 */
const selectedStartAt = ref('')
const pickerValue = ref<string[]>(['12', '00'])
const showTimePicker = ref(false)

const submitting = ref(false)
const showPayment = ref(false)
const paymentPayload = ref<BookingCreatedVO | null>(null)

const dates = computed(() => {
  const WEEK = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
  const today = new Date()
  return Array.from({ length: 5 }, (_, index) => {
    const day = new Date(today)
    day.setDate(today.getDate() + index)
    const month = String(day.getMonth() + 1).padStart(2, '0')
    const date = String(day.getDate()).padStart(2, '0')
    return {
      key: `${day.getFullYear()}-${month}-${date}`,
      label: index === 0 ? '今天' : (WEEK[day.getDay()] ?? ''),
      display: `${month}.${date}`,
    }
  })
})

const activePackage = computed<PackageVO | null>(
  () => packages.value.find((item) => item.id === activePackageId.value) ?? null,
)

const duration = computed(() => activePackage.value?.durationMinutes ?? 0)

const isToday = computed(() => activeDate.value === dates.value[0]?.key)

const startAt = computed(() =>
  selectedStartAt.value ? dayjs(selectedStartAt.value).tz(TZ) : null,
)

/** 开始时间必须落在所选日期内 → 只显示 HH:mm，不加任何日期前缀 */
const startLabel = computed(() => (startAt.value ? startAt.value.format('HH:mm') : '--:--'))

/** 结束时间 = 开始 + 时长，允许跨到次日凌晨，跨日时才加「次日」 */
const endLabel = computed(() => {
  if (!startAt.value || duration.value <= 0) {
    return '--:--'
  }
  const end = startAt.value.add(duration.value, 'minute')
  const cross = end.format('YYYY-MM-DD') !== startAt.value.format('YYYY-MM-DD')
  return `${cross ? '次日 ' : ''}${end.format('HH:mm')}`
})

/** 近 4 天都排满（自动跳日的终点） */
const exhausted = ref(false)
/** 同一加载周期只提示一次自动跳日 */
let autoJumpToastShown = false
/** 空态文案：4 天全满 vs 用户手动切到空日期 */
const emptyHint = ref('')

const showFeeDetail = ref(false)
const rechargeTiers = ['200', '300', '500']

/** 套餐折合的小时单价（由真实套餐价与时长换算，不是编的） */
const hourlyRate = computed(() => {
  if (!activePackage.value || duration.value <= 0) {
    return '—'
  }
  const rate = activePackage.value.priceAmount / 100 / (duration.value / 60)
  return Number.isInteger(rate) ? String(rate) : rate.toFixed(1)
})

const totalAmount = computed(() => activePackage.value?.priceAmount ?? 0)
const canSubmit = computed(
  () =>
    Boolean(selectedStartAt.value && activePackage.value) &&
    !exhausted.value &&
    !submitting.value &&
    !realtimeLoading.value,
)

const STATUS_TEXT: Record<RoomRealtimeDetailVO['currentStatus']['status'], string> = {
  FREE: '空闲中',
  BOOKED: '已预定',
  IN_USE: '使用中',
}

const statusText = computed(() => {
  const current = realtime.value?.currentStatus
  if (!current) {
    return ''
  }
  const base = STATUS_TEXT[current.status]
  if (current.status === 'FREE' || !current.endsAt) {
    return base
  }
  return `${base} ${dayjs(current.endsAt).tz(TZ).format('HH:mm')} 结束`
})

function packageLabel(minutes: number): string {
  if (minutes % 60 === 0) {
    return `${minutes / 60}小时套餐`
  }
  return `${formatDuration(minutes)}套餐`
}

/** 今天的最早可选小时 = 当前小时；其余日期 00–23 全开 */
function isHourSelectable(hour: number): boolean {
  if (!isToday.value) {
    return true
  }
  return hour >= dayjs().tz(TZ).hour()
}

function pickerFilter(type: string, options: PickerOption[]): PickerOption[] {
  if (type !== 'hour') {
    return options
  }
  return options.filter((option) => isHourSelectable(Number(option.value)))
}

/** 开始时刻：日期恒为所选日期（开始时间不跨日） */
function buildStart(hour: number, minute: number): dayjs.Dayjs {
  return dayjs
    .tz(activeDate.value, 'YYYY-MM-DD', TZ)
    .hour(hour)
    .minute(minute)
    .second(0)
    .millisecond(0)
}

/**
 * 本地只校验"是否压在已有预订上"，营业时间交给服务端（40905），
 * 前端不复制一份营业规则。
 */
function validateStart(at: dayjs.Dayjs): string {
  if (!realtime.value || duration.value <= 0) {
    return '请选择套餐与开始时间'
  }
  const now = dayjs().tz(TZ).second(0).millisecond(0)
  // 今天不能把开始时间定在过去
  if (at.format('YYYY-MM-DD') === now.format('YYYY-MM-DD') && at.isBefore(now)) {
    return '该时段不可选，请重新选择'
  }
  const end = at.add(duration.value, 'minute')
  // 与任何不可用区间相交都不行（含跨午夜后的非营业时段）
  const conflict = realtime.value.blockedIntervals.some((item) => {
    const blockStart = dayjs(item.startTime).tz(TZ)
    const blockEnd = dayjs(item.endTime).tz(TZ)
    return at.isBefore(blockEnd) && end.isAfter(blockStart)
  })
  return conflict ? '该时段不可选，请重新选择' : ''
}

async function loadRealtime(options: { auto?: boolean } = {}): Promise<void> {
  if (!activePackage.value || !activeDate.value) {
    return
  }
  realtimeLoading.value = true
  realtimeError.value = ''
  try {
    const data = await getRoomRealtimeDetail({
      roomId: props.roomId,
      date: activeDate.value,
      durationMinutes: activePackage.value.durationMinutes,
    })
    realtime.value = data

    // 开始时间必须落在所选日期内：后端若返回跨日推荐（次日凌晨），按「当日已满」处理
    const suggested =
      data.suggestedStartTime &&
      dayjs(data.suggestedStartTime).tz(TZ).format('YYYY-MM-DD') === activeDate.value
        ? data.suggestedStartTime
        : null

    if (suggested) {
      exhausted.value = false
      emptyHint.value = ''
      // 原样使用后端推荐时刻（分钟级），不做取整
      selectedStartAt.value = suggested
      return
    }

    // 当日无推荐：自动往后跳，最多到今天 + 4（今天算第 1 天）
    const index = dates.value.findIndex((item) => item.key === activeDate.value)
    const canAutoJump = options.auto !== false && index >= 0 && index < 3
    if (canAutoJump) {
      const next = dates.value[index + 1]
      if (next) {
        activeDate.value = next.key
        if (!autoJumpToastShown) {
          autoJumpToastShown = true
          const target = dayjs.tz(next.key, 'YYYY-MM-DD', TZ)
          showToast(`今日已满，已切换到 ${target.month() + 1} 月 ${target.date()} 日`)
        }
        await loadRealtime({ auto: true })
        return
      }
    }

    // 第 4 天仍为空，或用户手动切到空日期：停在这里
    selectedStartAt.value = ''
    exhausted.value = true
    emptyHint.value = index === 3 ? '近 4 天暂无可预约时段' : '该日暂无可预约时段，换一天试试'
  } catch (error) {
    realtime.value = null
    selectedStartAt.value = ''
    realtimeError.value = getErrorMessage(error)
  } finally {
    realtimeLoading.value = false
  }
}

async function loadBase(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    const [storeData, roomData] = await Promise.all([
      getStore(props.storeId),
      browseRoomDetail(props.roomId),
    ])
    store.value = storeData
    room.value = roomData
    // 套餐已按房型过滤好，只保留在售并按时长升序
    packages.value = [...roomData.setMeals]
      .filter((item) => item.status !== 'OFF_SALE')
      .sort((a, b) => a.durationMinutes - b.durationMinutes || a.priceAmount - b.priceAmount)
    if (packages.value.length > 0 && activePackageId.value === '') {
      activePackageId.value = packages.value[0]?.id ?? ''
    }
    await loadRealtime()
  } catch (error) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

function openTimePicker(): void {
  if (exhausted.value) {
    return
  }
  const fallback = dayjs().tz(TZ)
  const current = startAt.value ?? fallback
  pickerValue.value = [
    String(current.hour()).padStart(2, '0'),
    String(current.minute()).padStart(2, '0'),
  ]
  showTimePicker.value = true
}

function onTimeConfirm(payload: { selectedValues: string[] }): void {
  const [hh = '12', mm = '00'] = payload.selectedValues
  const at = buildStart(Number(hh), Number(mm))
  const message = validateStart(at)
  if (message) {
    // 不关选择器，让用户就地改
    showToast(message)
    return
  }
  // 开始时间落在所选日期内；日期就是所选日期，提交时原样带上
  selectedStartAt.value = at.format('YYYY-MM-DDTHH:mm:00+08:00')
  showTimePicker.value = false
}

function changeDate(date: string): void {
  if (activeDate.value === date) {
    return
  }
  activeDate.value = date
  // 用户手动切日期：不触发自动跳日
  void loadRealtime({ auto: false })
}

function changePackage(id: string): void {
  if (activePackageId.value === id) {
    return
  }
  activePackageId.value = id
  void loadRealtime()
}

/** 异步落库轮询间隔：500ms 能较快拿到落库结果，又不会高频打后端 */
const CREATION_POLL_INTERVAL_MS = 500
/** 最长轮询 15s（30 次）；到点仍未终态就交给「我的预约」兜底，避免无限转圈 */
const CREATION_POLL_TIMEOUT_MS = 15_000

let pollTimer: ReturnType<typeof setTimeout> | null = null
let pollTimerResolve: (() => void) | null = null
let pollCancelled = false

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

type CreationPollOutcome =
  | { kind: 'success'; booking: BookingCreatedVO }
  | { kind: 'failed'; code?: number | null; message?: string | null }
  | { kind: 'timeout' }
  | { kind: 'aborted' }

async function pollCreationStatus(reservationId: string): Promise<CreationPollOutcome> {
  const deadline = Date.now() + CREATION_POLL_TIMEOUT_MS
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
      // PENDING（或 SUCCESS 暂未带 booking）：继续轮询到终态或总超时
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
      // 网络抖动/5xx 不立刻判失败，下一 tick 继续重试，直到总超时
    }
    const remaining = deadline - Date.now()
    if (remaining <= 0) {
      break
    }
    const alive = await waitNextPoll(Math.min(CREATION_POLL_INTERVAL_MS, remaining))
    if (!alive) {
      return { kind: 'aborted' }
    }
  }
  return pollCancelled ? { kind: 'aborted' } : { kind: 'timeout' }
}

async function onSubmit(): Promise<void> {
  if (!activePackage.value || !startAt.value) {
    showToast('请选择套餐与开始时间')
    return
  }
  const message = validateStart(startAt.value)
  if (message) {
    showToast(message)
    return
  }

  submitting.value = true
  pollCancelled = false
  try {
    const created = await createBooking({
      roomId: props.roomId,
      setMealId: activePackage.value.id,
      // 完整 ISO，已含日期与偏移；不拼 date + HH:mm
      startTime: selectedStartAt.value,
    })
    // 200 sync：兼容旧行为直接弹支付；202 async：按 reservationId 轮询结果
    if (!isCreationAccepted(created)) {
      paymentPayload.value = created
      showPayment.value = true
      return
    }

    const outcome = await pollCreationStatus(created.reservationId)
    if (outcome.kind === 'aborted') {
      return
    }
    if (outcome.kind === 'success') {
      paymentPayload.value = outcome.booking
      showPayment.value = true
      return
    }
    if (outcome.kind === 'timeout') {
      showToast('预约处理中，请稍后到「我的预约」查看')
      return
    }
    if (outcome.code === 40302) {
      showToast(outcome.message?.trim() || '无权查看该预约')
      return
    }
    if (outcome.code === 40901) {
      showToast('该时段刚被订走，请重新选择')
    } else {
      showToast(outcome.message?.trim() || '预约创建失败，请稍后重试')
    }
    await loadRealtime()
  } catch (error) {
    if (error instanceof ApiError && error.code === 40901) {
      showToast('该时段刚被订走，请重新选择')
      await loadRealtime()
    } else if (error instanceof ApiError && error.code === 40905) {
      showToast('不在营业时间，请重新选择时段')
      await loadRealtime()
    } else {
      showToast(getErrorMessage(error))
    }
  } finally {
    if (!pollCancelled) {
      submitting.value = false
    }
  }
}

function onPaid(): void {
  showPayment.value = false
  void router.replace('/orders')
}

function onPaymentClosed(): void {
  void loadRealtime()
}

function goBack(): void {
  router.back()
}

onBeforeUnmount(cancelPolling)

onMounted(() => {
  const queryDate = typeof route.query.date === 'string' ? route.query.date : ''
  activeDate.value = dates.value.some((item) => item.key === queryDate)
    ? queryDate
    : (dates.value[0]?.key ?? '')
  void loadBase()
})
</script>

<template>
  <div class="ktv-page booking">
    <van-nav-bar
      title="预定"
      left-arrow
      @click-left="goBack"
    />

    <PageState
      :loading="loading && store === null"
      :error="errorMessage"
      @retry="loadBase"
    >
      <section class="head">
        <h1 class="head__store">
          {{ store?.name || '—' }}
        </h1>
        <p class="head__room">
          {{ room?.name || '—' }}
          <span class="head__type">【{{ room?.roomTypeName || '包厢' }}】</span>
          <span
            v-if="statusText"
            class="head__status"
            :class="{ 'head__status--free': realtime?.currentStatus.status === 'FREE' }"
          >
            {{ statusText }}
          </span>
        </p>
      </section>

      <section class="block ktv-card">
        <h2 class="block__title">
          预定日期
        </h2>
        <div class="date-row">
          <button
            v-for="item in dates"
            :key="item.key"
            type="button"
            class="date-item"
            :class="{ 'date-item--active': activeDate === item.key }"
            @click="changeDate(item.key)"
          >
            <span>{{ item.display }}</span>
            <span class="date-item__label">{{ item.label }}</span>
          </button>
        </div>
      </section>

      <section class="block ktv-card">
        <h2 class="block__title">
          套餐选择
        </h2>
        <div class="package-row">
          <button
            v-for="item in packages"
            :key="item.id"
            type="button"
            class="package-item"
            :class="{ 'package-item--active': activePackageId === item.id }"
            @click="changePackage(item.id)"
          >
            {{ packageLabel(item.durationMinutes) }}
          </button>
        </div>
        <p
          v-if="packages.length === 0"
          class="block__empty"
        >
          该门店暂无可选套餐
        </p>
      </section>

      <section class="block ktv-card">
        <h2 class="block__title">
          时间选择
        </h2>

        <PageState
          :loading="realtimeLoading"
          :error="realtimeError"
          @retry="loadRealtime"
        >
          <template v-if="realtime">
            <div class="time-row">
              <button
                type="button"
                class="time-box time-box--active"
                :disabled="exhausted"
                @click="openTimePicker"
              >
                {{ startLabel }}
                <van-icon
                  v-if="!exhausted"
                  name="edit"
                  class="time-box__edit"
                />
              </button>
              <span class="time-row__sep">到</span>
              <div class="time-box">
                {{ endLabel }}
              </div>
            </div>

            <p
              v-if="exhausted"
              class="block__hint block__hint--warn"
            >
              {{ emptyHint }}
            </p>

            <AvailabilityBar
              :display-start="realtime.displayStart"
              :display-end="realtime.displayEnd"
              :blocked="realtime.blockedIntervals"
            />

            <p
              v-if="activePackage && startAt"
              class="billing-rate"
            >
              {{ startLabel }}-{{ endLabel }} <span>¥{{ hourlyRate }}/小时</span>
            </p>
          </template>
        </PageState>
      </section>

      <section class="block ktv-card">
        <h2 class="block__title">
          费用明细
        </h2>
        <div class="fee-row">
          <span>{{ activePackage ? packageLabel(activePackage.durationMinutes) : '未选择套餐' }}</span>
          <span>{{ formatAmount(totalAmount) }}</span>
        </div>
        <div
          v-if="activePackage"
          class="fee-row fee-row--weak"
        >
          <span>时长</span>
          <span>{{ formatDuration(activePackage.durationMinutes) }}</span>
        </div>
      </section>

      <section class="block ktv-card total-block">
        <span class="total-block__label">订单总价</span>
        <span class="total-block__amount">{{ formatAmount(totalAmount) }}</span>
      </section>

      <section class="block ktv-card recharge">
        <div class="recharge__head">
          <span class="recharge__title">充值享优惠，最高减 688 元</span>
          <span class="recharge__more">去充值 <van-icon name="arrow" /></span>
        </div>
        <div class="recharge__cards">
          <button
            v-for="tier in rechargeTiers"
            :key="tier"
            type="button"
            class="recharge__card"
            @click="showToast('暂未开放')"
          >
            <span class="recharge__amount">¥{{ tier }}</span>
            <span class="recharge__desc">充值立减</span>
          </button>
        </div>
      </section>

      <div class="submit-bar">
        <div class="submit-bar__total">
          <span class="submit-bar__row">需付 <span class="submit-bar__amount">{{ formatAmount(totalAmount) }}</span></span>
          <button
            type="button"
            class="submit-bar__detail"
            @click="showFeeDetail = !showFeeDetail"
          >
            计费详情 <van-icon :name="showFeeDetail ? 'arrow-down' : 'arrow-up'" />
          </button>
        </div>
        <van-button
          class="ktv-btn-brand submit-bar__btn"
          :disabled="!canSubmit"
          :loading="submitting"
          @click="onSubmit"
        >
          预定
        </van-button>
      </div>
    </PageState>

    <van-popup
      v-model:show="showTimePicker"
      position="bottom"
      round
    >
      <van-time-picker
        v-model="pickerValue"
        title="选择开始时间"
        :columns-type="['hour', 'minute']"
        :filter="pickerFilter"
        @confirm="onTimeConfirm"
        @cancel="showTimePicker = false"
      />
    </van-popup>

    <PaymentSheet
      v-model:show="showPayment"
      :payload="paymentPayload"
      @paid="onPaid"
      @update:show="
        (value: boolean) => {
          showPayment = value
          if (!value) onPaymentClosed()
        }
      "
    />
  </div>
</template>

<style scoped>
.booking {
  padding-bottom: 96px;
}

.head {
  padding: 14px 16px 10px;
  background: #fff;
}

.head__store {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--text-main);
}

.head__room {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 6px 0 0;
  font-size: 14px;
  color: #4b5563;
}

.head__type {
  color: #4b5563;
}

.head__status {
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--price-orange-soft);
  color: var(--price-orange);
  font-size: 11px;
}

.head__status--free {
  background: var(--brand-green-soft);
  color: #2f7a2c;
}

.block {
  margin: 16px;
  padding: 16px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.block__title {
  margin: 0 0 12px;
  font-size: 16px;
  font-weight: 600;
  color: var(--text-main);
}

.block__empty,
.block__hint {
  margin: 10px 0 0;
  color: #8a8f99;
  font-size: 12px;
  line-height: 1.5;
}

.block__hint--warn {
  color: var(--price-orange);
}

.date-row,
.package-row {
  display: flex;
  gap: 6px;
  overflow-x: auto;
}

.date-item {
  flex: 0 0 auto;
  min-width: 56px;
  padding: 8px 6px;
  border: 1px solid #eceff1;
  border-radius: 10px;
  background: var(--page-bg);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  font-size: 13px;
  color: var(--text-main);
}

.date-item--active {
  border-color: transparent;
  background: var(--brand-green-soft);
  color: #1f5314;
  font-weight: 600;
}

.date-item__label {
  font-size: 11px;
  opacity: 0.8;
}

.package-item {
  flex: 0 0 auto;
  min-height: 44px;
  padding: 0 16px;
  border: 1px solid #eceff1;
  border-radius: 10px;
  background: var(--page-bg);
  color: var(--text-main);
  font-size: 14px;
  white-space: nowrap;
}

.package-item--active {
  border-color: transparent;
  background: var(--brand-green-soft);
  color: #1f5314;
  font-weight: 600;
}

.time-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.time-box {
  flex: 1 1 0;
  min-height: 48px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  border-radius: 10px;
  background: var(--page-bg);
  color: var(--text-main);
  font-size: 18px;
  font-weight: 600;
  border: 1px solid transparent;
}

.time-box--active {
  background: #fff;
  border-color: var(--brand-green-deep);
  color: var(--brand-green-deep);
  cursor: pointer;
}

.time-box--active:disabled {
  border-color: #e5e7eb;
  color: #b0b5bd;
  background: var(--page-bg);
}

.time-box__edit {
  font-size: 14px;
}

.time-row__sep {
  color: #8a8f99;
  font-size: 12px;
}

.fee-row {
  display: flex;
  justify-content: space-between;
  font-size: 14px;
  color: var(--text-main);
}

.fee-row + .fee-row {
  margin-top: 6px;
}

.fee-row--weak {
  color: #8a8f99;
  font-size: 12px;
}

.billing-rate {
  margin: 8px 0 0;
  font-size: 12px;
  color: #8a8f99;
}

.billing-rate span {
  color: var(--price-orange);
  font-weight: 600;
}

.total-block {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.total-block__label {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-main);
}

.total-block__amount {
  font-size: 22px;
  font-weight: 700;
  color: var(--price-orange);
}

.recharge__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.recharge__title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-main);
}

.recharge__more {
  font-size: 11px;
  color: var(--price-orange);
}

.recharge__cards {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin-top: 12px;
}

.recharge__card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 10px 0;
  border: 1px solid #f0f2f0;
  border-radius: 10px;
  background: #fafbfa;
  opacity: 0.6;
}

.recharge__amount {
  font-size: 16px;
  font-weight: 700;
  color: #e0a11a;
}

.recharge__desc {
  font-size: 10px;
  color: #8a8f99;
}

.submit-bar__row {
  display: block;
}

.submit-bar__detail {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  margin-top: 2px;
  padding: 0;
  border: none;
  background: transparent;
  color: #8a8f99;
  font-size: 11px;
}

.submit-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px calc(10px + env(safe-area-inset-bottom));
  background: #fff;
  box-shadow: 0 -2px 8px rgba(0, 0, 0, 0.04);
}

.submit-bar__total {
  flex: 1 1 0;
  font-size: 13px;
}

.submit-bar__amount {
  color: var(--price-orange);
  font-size: 20px;
  font-weight: 700;
}

.submit-bar__btn {
  width: 120px;
  min-height: 44px;
  border-radius: 22px;
}
</style>
