<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  formatAmount,
  formatDateTime,
  formatDuration,
  formatHm,
} from '@/utils/format'
import type { AiAttachment } from '@/types/ai'

/**
 * AI 只读附件卡片（收敛版，openapi v4.4.0）：只渲染 STORES / ROOMS / PACKAGES / BOOKINGS 4 种。
 * - 未知 type 直接不渲染（兜底不崩）；无 proposal 写操作、无跳转外部接口
 * - STORES 条目可点击跳转 /stores/:storeId；STORES / ROOMS / BOOKINGS 支持本地折叠展开
 * - 全卡无任何 footer 小字；套餐仅显示名称+价格并按时长升序兜底
 */
const props = defineProps<{
  attachment: AiAttachment
}>()

const router = useRouter()

const KNOWN_TYPES = new Set(['STORES', 'ROOMS', 'PACKAGES', 'BOOKINGS'])

const iconPaths: Record<string, string> = {
  STORES: 'M12 21s6.5-5.2 6.5-10.5a6.5 6.5 0 1 0-13 0C5.5 15.8 12 21 12 21Z',
  ROOMS: 'M5 21V5.5A1.5 1.5 0 0 1 6.5 4h11A1.5 1.5 0 0 1 19 5.5V21M3 21h18',
  PACKAGES:
    'M20.3 13.1 13 20.4a2 2 0 0 1-2.8 0L3.6 13.8V4h9.8l6.9 6.3a2 2 0 0 1 0 2.8Z',
  BOOKINGS: 'M4 6.5A1.5 1.5 0 0 1 5.5 5h13A1.5 1.5 0 0 1 20 6.5v11a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 17.5v-11ZM8 9.5h8M8 13h5',
}

interface ChipView {
  label: string
  cls: string
}

function safeList<T>(value: readonly T[] | null | undefined): T[] {
  return Array.isArray(value) ? [...value] : []
}

const isKnown = computed(() =>
  Boolean(props.attachment && KNOWN_TYPES.has((props.attachment as { type: string }).type)),
)

const typeLabel = computed(() => {
  const a = props.attachment
  if (!a) return ''
  if (a.type === 'STORES') return '门店'
  if (a.type === 'ROOMS') return a.mode === 'AVAILABILITY' ? '可约包厢' : '包厢'
  if (a.type === 'PACKAGES') return '套餐'
  if (a.type === 'BOOKINGS') return '我的预约'
  return ''
})

const iconPath = computed(() => iconPaths[props.attachment?.type] || iconPaths.STORES)

// ---------- 通用格式化与空值兜底 ----------

function fmtClock(value?: string | null): string {
  if (!value) return ''
  const ts = Date.parse(value)
  if (!Number.isFinite(ts)) return ''
  const full = formatDateTime(value)
  return full && !full.startsWith('Invalid') ? full.slice(11, 16) : ''
}

function fmtDateLabel(value?: string | null): string {
  if (!value) return ''
  const m = /^(\d{4})-(\d{1,2})-(\d{1,2})/.exec(value)
  if (m) return `${Number(m[2])}月${Number(m[3])}日`
  return fmtClock(value) ? formatDateTime(value).slice(5, 10) : value
}

function fmtRange(start?: string | null, end?: string | null, withDate = true): string {
  const s = fmtClock(start)
  const e = fmtClock(end)
  if (!s) return ''
  const timePart = e ? `${s}–${e}` : s
  const d = withDate ? fmtDateLabel(start) : ''
  return d ? `${d} ${timePart}` : timePart
}

function fmtMoney(value?: number | null): string {
  return value === null || value === undefined || !Number.isFinite(value)
    ? '—'
    : formatAmount(value)
}

function fmtDuration(value?: number | null): string {
  return value === null || value === undefined || !Number.isFinite(value)
    ? '—'
    : formatDuration(value)
}

function joinText(parts: Array<string | null | undefined>, sep = ' · '): string {
  return parts.map((p) => (p ?? '').trim()).filter(Boolean).join(sep)
}

function fmtHmText(value?: string | null): string {
  return formatHm(value ?? undefined)
}

// ---------- STORES ----------

const storesItems = computed(() =>
  props.attachment.type === 'STORES' ? safeList(props.attachment.stores) : [],
)
const storesMeta = computed(() => {
  if (props.attachment.type !== 'STORES') return ''
  return `${props.attachment.total ?? storesItems.value.length} 家`
})

const storesExpanded = ref(false)
const storesHasMore = computed(() => storesItems.value.length > 3)
const toggleStores = () => {
  storesExpanded.value = !storesExpanded.value
}
const visibleStoresItems = computed(() =>
  storesExpanded.value ? storesItems.value : storesItems.value.slice(0, 3),
)

function openStore(id?: string): void {
  if (id) void router.push(`/stores/${id}`)
}

function storeStatusChip(status?: string | null): ChipView | null {
  if (status === 'OPEN') return { label: '营业中', cls: 'chip--ok' }
  if (status === 'CLOSED') return { label: '已停业', cls: 'chip--muted' }
  return status ? { label: status, cls: 'chip--muted' } : null
}

function storeCityAddress(s: {
  city?: string | null
  district?: string | null
  address?: string | null
}): string {
  const cd = [s.city, s.district].map((x) => (x ?? '').trim()).filter(Boolean).join('')
  return joinText([cd, s.address])
}

// ---------- ROOMS ----------

const roomsItems = computed(() =>
  props.attachment.type === 'ROOMS' ? safeList(props.attachment.rooms) : [],
)
const isRoomsAvailability = computed(
  () => props.attachment.type === 'ROOMS' && props.attachment.mode === 'AVAILABILITY',
)
const roomsMeta = computed(() => {
  if (props.attachment.type !== 'ROOMS') return ''
  if (isRoomsAvailability.value) {
    const avail =
      props.attachment.availableCount ??
      roomsItems.value.filter((r) => r.available === true).length
    const total = props.attachment.totalRooms ?? roomsItems.value.length
    return `可约 ${avail} / ${total} 间`
  }
  return `共 ${props.attachment.totalRooms ?? roomsItems.value.length} 间`
})
const roomsSub = computed(() => {
  if (props.attachment.type !== 'ROOMS') return ''
  return joinText([
    props.attachment.storeName,
    props.attachment.startTime
      ? fmtRange(props.attachment.startTime, props.attachment.endTime)
      : '',
    props.attachment.durationMinutes ? fmtDuration(props.attachment.durationMinutes) : '',
  ])
})

const roomsExpanded = ref(false)
const roomsHasMore = computed(() => roomsItems.value.length > 6)
const toggleRooms = () => {
  roomsExpanded.value = !roomsExpanded.value
}
const visibleRoomsItems = computed(() =>
  roomsExpanded.value ? roomsItems.value : roomsItems.value.slice(0, 6),
)

function roomChip(room: {
  available?: boolean | null
  reason?: string | null
  minCapacity?: number
  maxCapacity?: number
}): ChipView {
  if (!isRoomsAvailability.value) {
    return {
      label: `${room.minCapacity ?? 0}–${room.maxCapacity ?? 0} 人`,
      cls: 'chip--muted',
    }
  }
  if (room.available === true) return { label: '可约', cls: 'chip--ok' }
  if (room.reason === 'OCCUPIED') return { label: '已占用', cls: 'chip--danger' }
  if (room.reason === 'CLOSED') return { label: '未营业', cls: 'chip--muted' }
  return { label: '不可约', cls: 'chip--muted' }
}

// ---------- PACKAGES ----------

const packagesItems = computed(() => {
  if (props.attachment.type !== 'PACKAGES') return []
  const list = safeList(props.attachment.packages)
  return list.sort((a, b) => {
    const da = Number.isFinite(a?.durationMinutes) ? a.durationMinutes : 0
    const db = Number.isFinite(b?.durationMinutes) ? b.durationMinutes : 0
    return da - db
  })
})
const packagesMeta = computed(() => {
  if (props.attachment.type !== 'PACKAGES') return ''
  return `共 ${props.attachment.total ?? packagesItems.value.length} 个`
})

// ---------- BOOKINGS ----------

const bookingsItems = computed(() =>
  props.attachment.type === 'BOOKINGS' ? safeList(props.attachment.bookings) : [],
)
const bookingsMeta = computed(() => {
  if (props.attachment.type !== 'BOOKINGS') return ''
  return `共 ${props.attachment.total ?? bookingsItems.value.length} 条`
})

const bookingsExpanded = ref(false)
const bookingsHasMore = computed(() => bookingsItems.value.length > 3)
const toggleBookings = () => {
  bookingsExpanded.value = !bookingsExpanded.value
}
const visibleBookingsItems = computed(() =>
  bookingsExpanded.value ? bookingsItems.value : bookingsItems.value.slice(0, 3),
)

function bookingStatusChip(status?: string | null): ChipView {
  switch (status) {
    case 'PENDING_PAYMENT':
      return { label: '待支付', cls: 'chip--warn' }
    case 'CONFIRMED':
      return { label: '已确认', cls: 'chip--ok' }
    case 'IN_USE':
      return { label: '使用中', cls: 'chip--ok' }
    case 'COMPLETED':
      return { label: '已完成', cls: 'chip--muted' }
    case 'CANCELLED':
      return { label: '已取消', cls: 'chip--muted' }
    case 'EXPIRED':
      return { label: '已过期', cls: 'chip--muted' }
    default:
      return { label: status || '状态未知', cls: 'chip--muted' }
  }
}

function paymentStatusChip(status?: string | null): ChipView | null {
  if (!status || status === 'PENDING_PAYMENT') return null
  switch (status) {
    case 'PAID':
      return { label: '已支付', cls: 'chip--ghost' }
    case 'CLOSED':
      return { label: '已关闭', cls: 'chip--ghost' }
    case 'REFUNDED':
      return { label: '已退款', cls: 'chip--ghost' }
    default:
      return { label: status, cls: 'chip--ghost' }
  }
}
</script>

<template>
  <section v-if="isKnown" class="ai-card" :data-type="attachment.type">
    <div class="ai-card__head">
      <span class="ai-card__icon" aria-hidden="true">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path :d="iconPath" /></svg>
      </span>
      <span class="ai-card__type">{{ typeLabel }}</span>
      <span class="ai-card__meta">
        {{ storesMeta || roomsMeta || packagesMeta || bookingsMeta }}
      </span>
    </div>

    <!-- STORES -->
    <template v-if="attachment.type === 'STORES'">
      <div v-if="storesItems.length" class="ai-card__list">
        <div
          v-for="s in visibleStoresItems"
          :key="s.id || s.name"
          class="ai-item ai-item--store"
          role="link"
          tabindex="0"
          :data-store-id="s.id"
          @click="openStore(s.id)"
          @keydown.enter.prevent="openStore(s.id)"
          @keydown.space.prevent="openStore(s.id)"
        >
          <div class="ai-item__main">
            <div class="ai-title">{{ s.name || '门店' }}</div>
            <div v-if="storeCityAddress(s)" class="ai-sub">{{ storeCityAddress(s) }}</div>
            <div v-if="s.openTime || s.closeTime || s.contactNumber" class="ai-metaline">
              <span v-if="s.openTime || s.closeTime">{{ fmtHmText(s.openTime) }}–{{ fmtHmText(s.closeTime) }}</span>
              <span v-if="(s.openTime || s.closeTime) && s.contactNumber" class="sep">·</span>
              <span v-if="s.contactNumber">{{ s.contactNumber }}</span>
            </div>
          </div>
          <div class="ai-item__right">
            <span v-if="storeStatusChip(s.status)" class="chip" :class="storeStatusChip(s.status)?.cls">{{ storeStatusChip(s.status)?.label }}</span>
            <svg class="ai-chevron" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m9 6 6 6-6 6" /></svg>
          </div>
        </div>
      </div>
      <div v-else class="ai-empty">没有找到匹配的门店，换个城市或关键词再查</div>
      <button
        v-if="storesHasMore"
        type="button"
        class="ai-card-toggle"
        :aria-expanded="storesExpanded"
        @click="toggleStores"
      >
        {{ storesExpanded ? '收起' : `展开全部（${storesItems.length} 家）` }}
      </button>
    </template>

    <!-- ROOMS -->
    <template v-else-if="attachment.type === 'ROOMS'">
      <div v-if="roomsSub" class="ai-card__sub">{{ roomsSub }}</div>
      <div v-if="roomsItems.length" class="ai-card__list">
        <div v-for="r in visibleRoomsItems" :key="r.roomId || r.roomName" class="ai-item">
          <div class="ai-item__main">
            <div class="ai-title">{{ r.roomName || '包厢' }}</div>
            <div class="ai-sub">
              {{ isRoomsAvailability ? joinText([r.roomTypeName, `${r.minCapacity ?? 0}–${r.maxCapacity ?? 0} 人`]) : (r.roomTypeName || '') }}
            </div>
          </div>
          <span class="chip" :class="roomChip(r).cls">{{ roomChip(r).label }}</span>
        </div>
      </div>
      <div v-else class="ai-empty">{{ isRoomsAvailability ? '该时段暂无可查询的包厢信息，可换个时间再查' : '未查询到符合条件的包厢' }}</div>
      <button
        v-if="roomsHasMore"
        type="button"
        class="ai-card-toggle"
        :aria-expanded="roomsExpanded"
        @click="toggleRooms"
      >
        {{ roomsExpanded ? '收起' : `展开全部（${roomsItems.length} 间）` }}
      </button>
    </template>

    <!-- PACKAGES -->
    <template v-else-if="attachment.type === 'PACKAGES'">
      <div v-if="attachment.storeName" class="ai-card__sub">{{ attachment.storeName }}</div>
      <div v-if="packagesItems.length" class="ai-card__list">
        <div v-for="p in packagesItems" :key="p.id || p.name" class="ai-item">
          <div class="ai-item__main">
            <div class="ai-title">{{ p.name }}</div>
          </div>
          <div class="ai-price">{{ fmtMoney(p.priceAmount) }}</div>
        </div>
      </div>
      <div v-else class="ai-empty">未查询到套餐，可换个门店或关键词再查</div>
    </template>

    <!-- BOOKINGS -->
    <template v-else-if="attachment.type === 'BOOKINGS'">
      <div v-if="bookingsItems.length" class="ai-card__list">
        <div v-for="b in visibleBookingsItems" :key="b.bookingId || b.bookingNo" class="ai-bk">
          <div class="ai-bk__top">
            <div class="ai-title">{{ joinText([b.storeName, b.roomName]) }}</div>
            <div class="ai-bk__chips">
              <span class="chip" :class="bookingStatusChip(b.bookingStatus).cls">{{ bookingStatusChip(b.bookingStatus).label }}</span>
              <span v-if="paymentStatusChip(b.paymentStatus)" class="chip" :class="paymentStatusChip(b.paymentStatus)?.cls">{{ paymentStatusChip(b.paymentStatus)?.label }}</span>
            </div>
          </div>
          <div v-if="fmtRange(b.startTime, b.endTime)" class="ai-bk__time">{{ fmtRange(b.startTime, b.endTime) }}</div>
          <div class="ai-bk__meta">
            <span>{{ b.bookingNo || '' }}</span>
            <span class="ai-price ai-price--sm">{{ fmtMoney(b.payableAmount) }}</span>
          </div>
        </div>
      </div>
      <div v-else class="ai-empty">你当前没有相关预约记录</div>
      <button
        v-if="bookingsHasMore"
        type="button"
        class="ai-card-toggle"
        :aria-expanded="bookingsExpanded"
        @click="toggleBookings"
      >
        {{ bookingsExpanded ? '收起' : `展开全部（${bookingsItems.length} 条）` }}
      </button>
    </template>
  </section>
</template>

<style scoped>
.ai-card {
  width: 100%;
  padding: 12px 14px;
  border: 1px solid #edf0f2;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.03);
  box-sizing: border-box;
  color: #1f2329;
  font-variant-numeric: tabular-nums;
}

.ai-card__head {
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 20px;
}

.ai-card__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 20px;
  width: 20px;
  height: 20px;
  border-radius: 6px;
  background: #eaf7e4;
  color: #2f7a2c;
}

.ai-card__icon svg {
  width: 12px;
  height: 12px;
}

.ai-card__type {
  font-size: 12px;
  font-weight: 600;
  line-height: 18px;
  color: #2f7a2c;
  letter-spacing: 0.2px;
}

.ai-card__meta {
  margin-left: auto;
  font-size: 11px;
  line-height: 16px;
  color: #8a8f99;
  white-space: nowrap;
}

.ai-card__sub {
  margin-top: 3px;
  font-size: 11px;
  line-height: 16px;
  color: #8a8f99;
  word-break: break-word;
}

.ai-card__list {
  margin-top: 4px;
}

.ai-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 0;
}

.ai-item:first-child,
.ai-bk:first-child {
  padding-top: 6px;
}

.ai-item:last-child,
.ai-bk:last-child {
  padding-bottom: 0;
}

.ai-item + .ai-item,
.ai-bk + .ai-bk {
  border-top: 1px solid #f2f4f6;
}

.ai-item--store {
  cursor: pointer;
  border-radius: 8px;
  outline: none;
}

.ai-item--store:active,
.ai-item--store:focus-visible {
  background: #f0f8ec;
}

.ai-item__main {
  flex: 1 1 auto;
  min-width: 0;
}

.ai-item__right {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: 0 0 auto;
}

.ai-chevron {
  width: 14px;
  height: 14px;
  color: #b8bec6;
  flex: 0 0 auto;
}

.ai-title {
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
  color: #1f2329;
  word-break: break-word;
}

.ai-sub {
  margin-top: 2px;
  font-size: 12px;
  line-height: 17px;
  color: #5f6670;
  word-break: break-word;
}

.ai-metaline {
  margin-top: 3px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
  font-size: 11px;
  line-height: 16px;
  color: #8a8f99;
}

.ai-metaline .sep {
  color: #c4c9d0;
}

.chip {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  line-height: 18px;
  white-space: nowrap;
  flex: 0 0 auto;
}

.chip--ok {
  background: #eaf7e4;
  color: #2f7a2c;
}

.chip--danger {
  background: #fff1f0;
  color: #c0392b;
}

.chip--warn {
  background: #fff4e5;
  color: #b45309;
}

.chip--muted {
  background: #f1f3f5;
  color: #8a8f99;
}

.chip--ghost {
  background: #f3f5f6;
  color: #5f6670;
}

.ai-price {
  font-size: 16px;
  line-height: 22px;
  font-weight: 700;
  color: #ff7a00;
  white-space: nowrap;
}

.ai-price--sm {
  font-size: 14px;
  line-height: 20px;
}

.ai-card-toggle {
  width: 100%;
  min-height: 40px;
  margin-top: 8px;
  padding: 6px 12px;
  border: 1px solid #dcecd5;
  border-radius: 10px;
  background: #f5fbf2;
  color: #2f7a2c;
  font-size: 12px;
  font-weight: 600;
  line-height: 20px;
  font-family: inherit;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
}

.ai-card-toggle:active {
  background: #eaf7e4;
}

.ai-empty {
  margin-top: 8px;
  padding: 14px 10px;
  border-radius: 10px;
  background: #f7f8f9;
  color: #8a8f99;
  font-size: 12px;
  line-height: 18px;
  text-align: center;
}

.ai-bk {
  padding: 10px 0;
}

.ai-bk__top {
  display: flex;
  align-items: flex-start;
  gap: 6px;
}

.ai-bk__top .ai-title {
  flex: 1 1 auto;
  min-width: 0;
}

.ai-bk__chips {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 4px;
  flex: 0 1 auto;
}

.ai-bk__time {
  margin-top: 2px;
  font-size: 12px;
  line-height: 17px;
  color: #5f6670;
}

.ai-bk__meta {
  margin-top: 4px;
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  font-size: 11px;
  line-height: 16px;
  color: #8a8f99;
}
</style>
