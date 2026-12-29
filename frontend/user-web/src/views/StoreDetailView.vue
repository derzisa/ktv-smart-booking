<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import dayjs from 'dayjs'
import utc from 'dayjs/plugin/utc'
import timezone from 'dayjs/plugin/timezone'
import PageState from '@/components/PageState.vue'
import AvailabilityBar from '@/components/AvailabilityBar.vue'
import roomThumb from '@/assets/images/room-thumb.jpg'
import { browseStoreRooms, getStore } from '@/api/store'
import { listRoomRealtime } from '@/api/booking'
import { getErrorMessage } from '@/utils/request'
import { formatAmount, formatBusinessHours } from '@/utils/format'
import type { RoomRealtimeVO } from '@/types/booking'
import type { BrowseRoomVO, PackageVO, StoreVO } from '@/types/store'

dayjs.extend(utc)
dayjs.extend(timezone)

/**
 * 门店详情 + 包厢列表（原型 03，M4-14）
 * - 静态信息与套餐取 rooms/browse；房态与时间轴取 room-realtime，按 roomId 合并
 * - 卡内迷你时间轴失败只留白，不影响房卡其余信息
 * - 价格行取该房型最短、次短两档套餐
 */
const props = defineProps<{ storeId: string }>()

const TZ = 'Asia/Shanghai'
const router = useRouter()

const store = ref<StoreVO | null>(null)
const rooms = ref<BrowseRoomVO[]>([])
const realtime = ref<Record<string, RoomRealtimeVO>>({})

const activeDate = ref('')
const activeTypeId = ref('')
const loading = ref(false)
const errorMessage = ref('')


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
      label: index === 0 ? '今日' : (WEEK[day.getDay()] ?? ''),
      display: `${Number(month)}/${Number(date)}`,
    }
  })
})

/** 房型 chip 从包厢聚合结果里去重，避免再请求 room-types */
const roomTypes = computed(() => {
  const seen = new Set<string>()
  return rooms.value
    .filter((room) => {
      if (seen.has(room.roomTypeId)) {
        return false
      }
      seen.add(room.roomTypeId)
      return true
    })
    .map((room) => ({
      id: room.roomTypeId,
      name: room.roomTypeName || '包厢',
    }))
})

function packagesForRoom(room: BrowseRoomVO): PackageVO[] {
  return [...room.setMeals]
    .filter((item) => item.status !== 'OFF_SALE')
    .sort((a, b) => a.durationMinutes - b.durationMinutes || a.priceAmount - b.priceAmount)
}


function statusRank(room: BrowseRoomVO): number {
  if (room.status !== 'ENABLED') {
    return 9
  }
  const live = realtime.value[room.id]?.currentStatus.status
  if (live === 'IN_USE') {
    return 0
  }
  if (live === 'BOOKED') {
    return 2
  }
  return 1
}

const sortedRooms = computed(() =>
  [...rooms.value]
    .filter((room) => activeTypeId.value === '' || room.roomTypeId === activeTypeId.value)
    .sort((a, b) => statusRank(a) - statusRank(b) || a.name.localeCompare(b.name)),
)

const roomsEmpty = computed(
  () => !loading.value && errorMessage.value === '' && sortedRooms.value.length === 0,
)

function statusText(room: BrowseRoomVO): { text: string; tone: 'free' | 'busy' | 'inuse' | 'off' } {
  if (room.status !== 'ENABLED') {
    return { text: '不可用', tone: 'off' }
  }
  const live = realtime.value[room.id]?.currentStatus
  if (!live) {
    return { text: '', tone: 'off' }
  }
  const end = live.endsAt ? dayjs(live.endsAt).tz(TZ).format('HH:mm') : ''
  if (live.status === 'IN_USE') {
    return { text: end ? `使用中 ${end}结束` : '使用中', tone: 'inuse' }
  }
  if (live.status === 'BOOKED') {
    return { text: end ? `已预定 ${end}结束` : '已预定', tone: 'busy' }
  }
  return { text: '空闲', tone: 'free' }
}

function goStores(): void {
  void router.push('/stores')
}

/** 房型 chip 上的人数区间，来自该房型包厢的真实容量 */
function typeCapacity(typeId: string): string {
  const list = rooms.value.filter((room) => room.roomTypeId === typeId)
  if (list.length === 0) {
    return ''
  }
  const mins = list.map((room) => room.minCapacity ?? room.capacity).filter(Boolean) as number[]
  const maxs = list.map((room) => room.maxCapacity ?? room.capacity).filter(Boolean) as number[]
  if (mins.length === 0 || maxs.length === 0) {
    return ''
  }
  return `${Math.min(...mins)}-${Math.max(...maxs)}人`
}

function capacityText(room: BrowseRoomVO): string {
  const min = room.minCapacity
  const max = room.maxCapacity ?? room.capacity
  if (min && max) {
    return `${min}-${max}人`
  }
  return max ? `${max}人` : ''
}


const storeHoursText = computed(() => {
  const current = store.value
  const hours = formatBusinessHours(current?.openTime, current?.closeTime)
  return hours ? `${hours} 营业` : ''
})

const storeStatusTag = computed(() =>
  store.value?.status === 'OPEN'
    ? { cls: 'tag--ok tag--dot', text: '营业中' }
    : { cls: 'tag--muted', text: '已打烊（暂停营业）' },
)

function roomTagClass(tone: string): string {
  if (tone === 'free') return 'room-tag--free tag--dot'
  if (tone === 'inuse') return 'tag--danger tag--dot'
  if (tone === 'busy') return 'tag--busy tag--dot'
  return 'tag--muted'
}

async function loadRealtime(): Promise<void> {
  try {
    const rows = await listRoomRealtime(props.storeId, activeDate.value)
    realtime.value = Object.fromEntries(
      rows
        .filter((item): item is RoomRealtimeVO => Boolean(item?.roomId))
        .map((item) => [item.roomId, item]),
    )
  } catch {
    // 实时接口失败只让房态/时间轴留白，不影响房卡静态信息
    realtime.value = {}
  }
}

async function loadAll(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    const [storeData, roomPage] = await Promise.all([
      getStore(props.storeId),
      browseStoreRooms({ storeId: props.storeId, page: 1, size: 100 }),
    ])
    store.value = storeData
    rooms.value = roomPage.records
    await loadRealtime()
  } catch (error) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

function changeDate(key: string): void {
  if (activeDate.value === key) {
    return
  }
  activeDate.value = key
  realtime.value = {}
  void loadRealtime()
}

function changeType(id: string): void {
  activeTypeId.value = id
}

function goBooking(room: BrowseRoomVO): void {
  if (room.status !== 'ENABLED') {
    showToast('该包厢维护中，暂不可预定')
    return
  }
  void router.push({
    path: `/stores/${props.storeId}/booking/${room.id}`,
    query: { date: activeDate.value },
  })
}

function goBack(): void {
  router.back()
}

function onNavigate(): void {
  const longitude = store.value?.longitude
  const latitude = store.value?.latitude
  if (typeof longitude !== 'number' || typeof latitude !== 'number') {
    showToast('该门店暂无坐标')
    return
  }
  const url = `https://uri.amap.com/marker?position=${longitude},${latitude}&name=${encodeURIComponent(
    store.value?.name ?? '',
  )}&coordinate=gaode&callnative=0`
  window.open(url, '_blank', 'noopener')
}

function onCall(): void {
  const phone = store.value?.contactNumber
  if (!phone) {
    showToast('该门店暂无电话')
    return
  }
  window.location.href = `tel:${phone}`
}

onMounted(() => {
  activeDate.value = dates.value[0]?.key ?? ''
  void loadAll()
})
</script>

<template>
  <div class="ktv-page detail-page">
    <header class="k-topbar">
      <button
        type="button"
        class="k-iconbtn"
        aria-label="返回"
        @click="goBack"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.5 5 8 12l6.5 7" /></svg>
      </button>
      <span class="k-topbar__title">门店详情</span>
      <button
        type="button"
        class="detail-switch"
        @click="goStores"
      >
        切换门店
      </button>
    </header>

    <PageState
      :loading="loading && store === null"
      :error="errorMessage"
      @retry="loadAll"
    >
      <section class="detail-head">
        <h1>{{ store?.name || '—' }}</h1>
        <div class="detail-head__status">
          <span class="tag" :class="storeStatusTag.cls">{{ storeStatusTag.text }}</span>
          <span v-if="storeHoursText" class="detail-hours">{{ storeHoursText }}</span>
        </div>
        <div class="detail-addr">
          <p class="detail-addr__main">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 21s6.5-5.2 6.5-10.5a6.5 6.5 0 1 0-13 0C5.5 15.8 12 21 12 21Z" /><circle cx="12" cy="10.4" r="2.2" /></svg>
            <span>{{ store?.address || '—' }}</span>
          </p>
          <div v-if="store?.contactNumber" class="detail-addr__sub">
            联系电话 {{ store.contactNumber }}
          </div>
          <div class="detail-addr__row">
            <button type="button" class="k-btn k-btn--ghost k-btn--sm" @click="onNavigate">导航</button>
            <button type="button" class="k-btn k-btn--ghost k-btn--sm" @click="onCall">电话</button>
          </div>
          <div v-if="store && store.status === 'CLOSED'" class="detail-closed">
            该门店已打烊（暂停营业），详情供参考
          </div>
        </div>
      </section>

      <div class="detail-filter">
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
        <div class="type-chips">
          <button
            type="button"
            class="type-chip"
            :class="{ 'is-active': activeTypeId === '' }"
            @click="changeType('')"
          >
            全部
          </button>
          <button
            v-for="type in roomTypes"
            :key="type.id"
            type="button"
            class="type-chip"
            :class="{ 'is-active': activeTypeId === type.id }"
            @click="changeType(type.id)"
          >
            {{ type.name }}<small v-if="typeCapacity(type.id)">{{ typeCapacity(type.id) }}</small>
          </button>
        </div>
      </div>

      <PageState
        :loading="loading && rooms.length === 0"
        :error="''"
        :empty="roomsEmpty"
        empty-text="该门店暂无符合条件的包厢"
        @retry="loadAll"
      >
        <ul class="rooms">
          <li
            v-for="room in sortedRooms"
            :key="room.id"
            class="room-card"
            :class="{ 'room-card--off': room.status !== 'ENABLED' }"
          >
            <div class="room-card__head">
              <div class="room-card__id">
                <span class="room-no">{{ room.name }}</span>
                <span class="room-type">{{ room.roomTypeName || '包厢' }}</span>
                <span v-if="capacityText(room)" class="room-cap">{{ capacityText(room) }}</span>
              </div>
              <span
                v-if="statusText(room).text"
                class="tag"
                :class="roomTagClass(statusText(room).tone)"
              >{{ statusText(room).text }}</span>
            </div>

            <div class="room-card__mid">
              <div class="room-thumb">
                <img :src="roomThumb" alt="" class="room-thumb-img">
              </div>
              <div class="room-info">
                <div
                  v-for="pkg in packagesForRoom(room).slice(0, 2)"
                  :key="pkg.id"
                  class="room-line"
                >
                  <span>{{ pkg.name }}</span>
                  <b>{{ formatAmount(pkg.priceAmount) }}</b>
                </div>
              </div>
              <button
                type="button"
                class="k-btn k-btn--primary k-btn--sm room-book"
                :class="{ 'room-book--off': room.status !== 'ENABLED' }"
                @click="goBooking(room)"
              >
                {{ room.status === 'ENABLED' ? '预订' : '不可预订' }}
              </button>
            </div>

            <AvailabilityBar
              v-if="room.status === 'ENABLED' && realtime[room.id]"
              compact
              :display-start="realtime[room.id]!.displayStart"
              :display-end="realtime[room.id]!.displayEnd"
              :blocked="realtime[room.id]!.blockedIntervals"
            />
            <div
              v-else-if="room.status !== 'ENABLED'"
              class="room-off-note"
            >
              {{ room.status === 'DISABLED' ? '该包厢已停用，暂不可预订' : '该包厢维护中，暂不可预订' }}
            </div>
          </li>
        </ul>
      </PageState>

      <div v-if="!roomsEmpty" class="detail-end">
        没有更多包厢了
      </div>
    </PageState>
  </div>
</template>

<style scoped>
.detail-page {
  padding-bottom: 24px;
}

.detail-switch {
  height: 40px;
  padding: 0 10px 0 12px;
  border-radius: 999px;
  border: 1px solid var(--line-2);
  background: #fff;
  font-size: 13px;
  font-weight: 600;
  color: var(--t1);
  font-family: inherit;
  margin-right: 4px;
  flex: 0 0 auto;
}

.detail-head {
  padding: 2px 20px 4px;
}

.detail-head h1 {
  margin: 0;
  font-size: 25px;
  font-weight: 800;
  letter-spacing: 0.2px;
  line-height: 1.25;
  color: var(--t1);
  word-break: break-word;
}

.detail-head__status {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  flex-wrap: wrap;
}

.detail-hours {
  font-family: var(--num);
  font-size: 12px;
  font-weight: 600;
  color: var(--t2);
}

.detail-addr {
  margin-top: 12px;
  padding: 14px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 16px;
}

.detail-addr__main {
  margin: 0;
  display: flex;
  gap: 6px;
  font-size: 14px;
  font-weight: 600;
  color: var(--t1);
  line-height: 1.5;
}

.detail-addr__main svg {
  width: 15px;
  height: 15px;
  flex: 0 0 15px;
  margin-top: 2px;
  color: var(--t3);
}

.detail-addr__sub {
  margin-top: 6px;
  font-size: 12px;
  color: var(--t3);
  font-family: var(--num);
}

.detail-addr__row {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.detail-addr__row .k-btn {
  flex: 1;
}

.detail-closed {
  margin-top: 10px;
  padding: 10px 12px;
  border-radius: 12px;
  background: #EEF0F7;
  color: var(--t2);
  font-size: 13px;
  font-weight: 600;
}

.detail-filter {
  position: sticky;
  top: 0;
  z-index: 12;
  background: var(--bg);
  padding: 8px 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.rooms {
  margin: 0;
  padding: 0 16px;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.room-card {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 20px;
  padding: 16px 16px 13px;
  box-sizing: border-box;
}

.room-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.room-card__id {
  display: flex;
  align-items: baseline;
  gap: 7px;
  flex-wrap: wrap;
  min-width: 0;
}

.room-no {
  font-family: var(--num);
  font-size: 21px;
  font-weight: 700;
  letter-spacing: 0.3px;
  color: var(--t1);
  line-height: 1.1;
}

.room-type {
  font-size: 14px;
  font-weight: 700;
  color: var(--t1);
}

.room-cap {
  font-size: 12px;
  color: var(--t3);
}

.room-card__mid {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
}

.room-thumb {
  width: 84px;
  height: 63px;
  flex: 0 0 84px;
  border-radius: 12px;
  overflow: hidden;
  background: #E6E9FA;
}

.room-thumb-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.room-card--off .room-thumb {
  opacity: 0.55;
}

.room-info {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 4px;
}

.room-line {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
  font-size: 12px;
  color: var(--t2);
  line-height: 1.4;
}

.room-line span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.room-line b {
  font-family: var(--num);
  font-size: 14px;
  font-weight: 700;
  color: var(--accent-ink);
  white-space: nowrap;
}

.room-card--off .room-line b {
  color: var(--t3);
}

.room-book {
  flex: 0 0 auto;
  min-width: 72px;
  padding: 0 10px;
}

.room-book--off {
  background: #E6E8F3;
  color: #5F6588;
}

.room-off-note {
  margin-top: 10px;
  padding: 10px 12px;
  border-radius: 12px;
  background: var(--surface-2);
  border: 1px dashed var(--line-2);
  font-size: 13px;
  color: var(--t2);
  line-height: 1.4;
}

.detail-end {
  text-align: center;
  font-size: 12px;
  color: var(--t3);
  padding: 16px 0 12px;
}
.room-tag--free {
  background: #E7F7ED;
  color: #157A45;
}
</style>
