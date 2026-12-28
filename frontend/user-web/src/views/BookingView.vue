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


const selectedEndIso = computed(() => {
  if (!startAt.value || duration.value <= 0) {
    return ''
  }
  return startAt.value.add(duration.value, 'minute').format('YYYY-MM-DDTHH:mm:ss+08:00')
})

const capacityLabel = computed(() => {
  const r = room.value
  if (!r) return ''
  const min = r.minCapacity
  const max = r.maxCapacity ?? r.capacity
  if (min && max) return `${min}-${max}人`
  return max ? `${max}人` : ''
})

function pkgHourlyRate(pkg: PackageVO): string {
  if (pkg.durationMinutes <= 0) return '—'
  const rate = pkg.priceAmount / 100 / (pkg.durationMinutes / 60)
  return Number.isInteger(rate) ? String(rate) : rate.toFixed(1)
}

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
  <div class="ktv-page booking-page">
    <header class="k-topbar">
      <button
        type="button"
        class="k-iconbtn"
        aria-label="返回"
        @click="goBack"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.5 5 8 12l6.5 7" /></svg>
      </button>
      <span class="k-topbar__title">预订</span>
      <span class="k-spacer" />
    </header>

    <PageState
      :loading="loading && store === null"
      :error="errorMessage"
      @retry="loadBase"
    >
      <section class="booking-head">
        <div class="booking-head__store">{{ store?.name || '—' }}</div>
        <div class="booking-head__room">
          <b>{{ room?.name || '—' }}</b>
          <span>{{ room?.roomTypeName || '包厢' }}</span>
          <span v-if="capacityLabel" class="tag tag--onink">{{ capacityLabel }}</span>
        </div>
        <div class="booking-head__meta">
          <span v-if="statusText" class="tag tag--onink tag--dot">{{ statusText }}</span>
        </div>
        <div class="booking-head__eq" aria-hidden="true"><i /><i /><i /><i /><i /></div>
      </section>

      <section class="k-card bk-block">
        <h2>日期</h2>
        <div class="date-chips">
          <button
            v-for="item in dates"
            :key="item.key"
            type="button"
            class="date-chip"
            :class="{ 'is-active': activeDate === item.key }"
            @click="changeDate(item.key)"
          >
            <em>{{ item.label }}</em>
            <b>{{ item.display }}</b>
          </button>
        </div>
      </section>

      <section class="k-card bk-block">
        <h2>套餐</h2>
        <div v-if="packages.length" class="pkg-row">
          <button
            v-for="item in packages"
            :key="item.id"
            type="button"
            class="pkg-card"
            :class="{ 'is-active': activePackageId === item.id }"
            @click="changePackage(item.id)"
          >
            <b>{{ item.name || packageLabel(item.durationMinutes) }}</b>
            <em>{{ formatDuration(item.durationMinutes) }}</em>
            <strong>{{ formatAmount(item.priceAmount) }}</strong>
            <i>折合 ¥{{ pkgHourlyRate(item) }}/小时</i>
          </button>
        </div>
        <p v-else class="bk-empty-text">
          该门店暂无可选套餐
        </p>
      </section>

      <section class="k-card bk-block">
        <h2>时间 <small>点开始时间可改选</small></h2>

        <PageState
          :loading="realtimeLoading"
          :error="realtimeError"
          @retry="loadRealtime"
        >
          <template v-if="realtime">
            <div class="time-row">
              <button
                type="button"
                class="time-box time-box--start"
                :class="{ 'is-disabled': exhausted }"
                :disabled="exhausted"
                @click="openTimePicker"
              >
                <em>开始</em>
                <b>{{ startLabel }}</b>
                <svg v-if="!exhausted" class="time-box__edit" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9" /><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z" /></svg>
              </button>
              <span class="time-sep">至</span>
              <div class="time-box">
                <em>结束</em>
                <b>{{ endLabel }}</b>
              </div>
            </div>

            <div v-if="exhausted" class="bk-empty">
              <span class="bk-empty__ico" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><rect x="3.5" y="5" width="17" height="15.5" rx="2.5" /><path d="M8 3v4M16 3v4M3.5 10.5h17" /></svg>
              </span>
              <div>
                <b>暂无可约时段</b>
                <p>{{ emptyHint }}</p>
              </div>
            </div>

            <AvailabilityBar
              :display-start="realtime.displayStart"
              :display-end="realtime.displayEnd"
              :blocked="realtime.blockedIntervals"
              :selected-start="exhausted ? '' : selectedStartAt"
              :selected-end="exhausted ? '' : selectedEndIso"
            />

            <div v-if="activePackage && startAt" class="rate-line">
              <span>已选 {{ startLabel }}–{{ endLabel }}</span>
              <b>¥{{ hourlyRate }}/小时</b>
            </div>
          </template>
        </PageState>
      </section>

      <section class="k-card bk-block">
        <h2>费用明细</h2>
        <div class="fee-row">
          <span>{{ activePackage ? activePackage.name : '未选择套餐' }}</span>
          <span>{{ formatAmount(totalAmount) }}</span>
        </div>
        <div v-if="activePackage" class="fee-row fee-row--weak">
          <span>时长</span>
          <span>{{ formatDuration(activePackage.durationMinutes) }}</span>
        </div>
        <div class="fee-total">
          <span>订单总价</span>
          <b>{{ formatAmount(totalAmount) }}</b>
        </div>
      </section>

      <div class="booking-pad" />
    </PageState>

    <footer class="booking-bar">
      <div class="booking-bar__total">
        <em>合计</em>
        <b>{{ formatAmount(totalAmount) }}</b>
      </div>
      <button
        type="button"
        class="k-btn k-btn--primary booking-submit"
        :disabled="!canSubmit"
        @click="onSubmit"
      >
        <span v-if="submitting" class="spinner" />
        {{ submitting ? '处理中…' : '确认预订' }}
      </button>
    </footer>

    <van-popup
      v-model:show="showTimePicker"
      position="bottom"
      round
      class="picker-popup"
    >
      <div class="time-picker-shell">
        <van-time-picker
          v-model="pickerValue"
          title="选择开始时间（可分任意分钟）"
          :columns-type="['hour', 'minute']"
          :filter="pickerFilter"
          @confirm="onTimeConfirm"
          @cancel="showTimePicker = false"
        />
      </div>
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
.booking-page {
  padding-bottom: calc(86px + env(safe-area-inset-bottom));
}

.booking-head {
  margin: 4px 16px 0;
  padding: 16px;
  background: var(--ink);
  color: #fff;
  border-radius: 22px;
  position: relative;
  overflow: hidden;
}

.booking-head__store {
  font-size: 13px;
  color: rgba(255, 255, 255, 0.76);
}

.booking-head__room {
  margin-top: 5px;
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}

.booking-head__room b {
  font-family: var(--num);
  font-size: 26px;
  font-weight: 700;
  letter-spacing: 0.3px;
}

.booking-head__room > span {
  font-size: 14px;
  font-weight: 700;
}

.booking-head__room .tag {
  font-size: 12px;
}

.booking-head__meta {
  margin-top: 8px;
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 20px;
}

.booking-head__eq {
  position: absolute;
  right: 16px;
  bottom: 12px;
  display: flex;
  align-items: flex-end;
  gap: 4px;
  height: 40px;
  opacity: 0.9;
}

.booking-head__eq i {
  width: 4px;
  border-radius: 2px;
  background: rgba(255, 255, 255, 0.16);
}

.booking-head__eq i:nth-child(1) { height: 16px; }
.booking-head__eq i:nth-child(2) { height: 30px; background: var(--primary); }
.booking-head__eq i:nth-child(3) { height: 22px; }
.booking-head__eq i:nth-child(4) { height: 38px; background: var(--accent); }
.booking-head__eq i:nth-child(5) { height: 14px; }

.bk-block {
  margin: 12px 16px 0;
  padding: 16px;
}

.bk-block h2 {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 800;
  color: var(--t1);
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.bk-block h2 small {
  font-size: 12px;
  font-weight: 500;
  color: var(--t3);
}

.pkg-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.pkg-card {
  flex: 1 1 28%;
  min-width: 100px;
  border: 1px solid var(--line);
  border-radius: 16px;
  background: #fff;
  padding: 12px 10px 10px;
  text-align: left;
  position: relative;
  font-family: inherit;
}

.pkg-card b {
  display: block;
  font-size: 14px;
  font-weight: 800;
  color: var(--t1);
  line-height: 1.25;
  padding-right: 12px;
  word-break: break-word;
}

.pkg-card em {
  display: block;
  font-style: normal;
  font-size: 12px;
  color: var(--t3);
  margin-top: 2px;
}

.pkg-card strong {
  display: block;
  font-family: var(--num);
  font-size: 18px;
  font-weight: 700;
  color: var(--accent-ink);
  margin-top: 8px;
  line-height: 1.15;
}

.pkg-card i {
  display: block;
  font-style: normal;
  font-size: 12px;
  color: var(--t3);
  margin-top: 2px;
}

.pkg-card.is-active {
  border-color: var(--ink);
  box-shadow: inset 0 0 0 1px var(--ink);
  background: var(--surface-2);
}

.pkg-card.is-active::after {
  content: '';
  position: absolute;
  top: 9px;
  right: 9px;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--ink);
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='%23fff' stroke-width='3.2' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpath d='m5 12.5 4.5 4.5L19 7.5'/%3E%3C/svg%3E");
  background-size: 11px 11px;
  background-position: center;
  background-repeat: no-repeat;
}

.bk-empty-text {
  margin: 0;
  font-size: 13px;
  color: var(--t3);
}

.time-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.time-box {
  flex: 1 1 0;
  min-width: 0;
  height: 66px;
  border-radius: 16px;
  background: var(--surface-2);
  border: 1px solid var(--line);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  font-family: var(--num);
  padding: 0;
  box-sizing: border-box;
  position: relative;
}

.time-box em {
  font-style: normal;
  font-size: 12px;
  font-weight: 600;
  color: var(--t3);
  font-family: var(--font);
  letter-spacing: 0.6px;
}

.time-box b {
  font-size: 24px;
  font-weight: 700;
  color: var(--t1);
  line-height: 1.2;
  letter-spacing: 0.3px;
}

.time-box--start {
  background: #fff;
  border-color: var(--primary);
  cursor: pointer;
}

.time-box--start b {
  color: var(--primary);
}

.time-box--start.is-disabled {
  border-color: var(--line);
  background: var(--surface-2);
  cursor: not-allowed;
}

.time-box--start.is-disabled b {
  color: var(--t4);
}

.time-box__edit {
  position: absolute;
  right: 10px;
  top: 10px;
  width: 14px;
  height: 14px;
  color: var(--primary);
}

.time-sep {
  font-size: 12px;
  color: var(--t3);
  font-weight: 600;
  flex: 0 0 auto;
}

.bk-empty {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 10px;
  padding: 12px 14px;
  border-radius: 14px;
  background: var(--amber-soft);
  border: 1px solid #F0DCB4;
}

.bk-empty__ico {
  width: 38px;
  height: 38px;
  flex: 0 0 38px;
  border-radius: 12px;
  background: #fff;
  color: var(--amber);
  display: flex;
  align-items: center;
  justify-content: center;
}

.bk-empty__ico svg {
  width: 19px;
  height: 19px;
}

.bk-empty b {
  display: block;
  font-size: 14px;
  font-weight: 800;
  color: var(--amber);
}

.bk-empty p {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--amber);
  line-height: 1.5;
}

.rate-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  font-size: 13px;
  color: var(--t3);
}

.rate-line b {
  font-family: var(--num);
  color: var(--accent-ink);
  font-weight: 700;
}

.fee-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  font-size: 14px;
  color: var(--t1);
  padding: 4px 0;
}

.fee-row span:last-child {
  font-family: var(--num);
  font-weight: 600;
}

.fee-row--weak {
  color: var(--t3);
  font-size: 14px;
}

.fee-row--weak span:last-child {
  font-weight: 500;
}

.fee-total {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 8px;
  padding-top: 12px;
  border-top: 1px dashed var(--line-2);
}

.fee-total span {
  font-size: 14px;
  color: var(--t2);
  font-weight: 600;
}

.fee-total b {
  font-family: var(--num);
  font-size: 22px;
  font-weight: 700;
  color: var(--accent-ink);
}

.booking-pad {
  height: 18px;
}

.booking-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px calc(12px + env(safe-area-inset-bottom));
  background: #fff;
  border-top: 1px solid var(--line);
  z-index: 20;
  box-sizing: border-box;
}

.booking-bar__total {
  flex: 1;
  min-width: 0;
}

.booking-bar__total em {
  display: block;
  font-style: normal;
  font-size: 12px;
  color: var(--t3);
}

.booking-bar__total b {
  font-family: var(--num);
  font-size: 24px;
  font-weight: 700;
  color: var(--accent-ink);
  line-height: 1.15;
}

.booking-submit {
  height: 50px;
  padding: 0 26px;
  border-radius: 16px;
  font-size: 16px;
  flex: 0 0 auto;
}

.time-picker-shell {
  padding-bottom: env(safe-area-inset-bottom);
}

.time-picker-shell :deep(.van-picker__confirm) {
  color: var(--primary);
  font-weight: 700;
}

.time-picker-shell :deep(.van-picker__cancel) {
  color: var(--t3);
}

.time-picker-shell :deep(.van-picker__title) {
  font-weight: 800;
  color: var(--t1);
}
</style>
