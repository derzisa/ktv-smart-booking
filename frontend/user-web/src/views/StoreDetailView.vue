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

/** 原型命名：城市-店名（城市去「市」） */
const displayStoreName = computed(() => {
  const current = store.value
  if (!current) {
    return '—'
  }
  const city = (current.city ?? '').replace(/市$/, '')
  return city ? `${city}-${current.name}` : current.name
})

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

function packageLabel(pkg: PackageVO): string {
  const minutes = pkg.durationMinutes
  const label = minutes % 60 === 0 ? `${minutes / 60}小时套餐` : `${minutes}分钟套餐`
  return `${label} ¥${pkg.priceAmount / 100} 起`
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

function statusText(room: BrowseRoomVO): { text: string; tone: 'free' | 'busy' | 'off' } {
  if (room.status !== 'ENABLED') {
    return { text: '不可用', tone: 'off' }
  }
  const live = realtime.value[room.id]?.currentStatus
  if (!live) {
    return { text: '', tone: 'off' }
  }
  const end = live.endsAt ? dayjs(live.endsAt).tz(TZ).format('HH:mm') : ''
  if (live.status === 'IN_USE') {
    return { text: end ? `使用中 ${end}结束` : '使用中', tone: 'busy' }
  }
  if (live.status === 'BOOKED') {
    return { text: end ? `已预定 ${end}结束` : '已预定', tone: 'busy' }
  }
  return { text: '空闲', tone: 'free' }
}

const safetyBadges = ['禁止未成年进入', '禁止黄赌毒', '禁止打架斗殴', '文明娱乐爱护卫生']

const serviceRow = [
  { label: '到店指引', icon: 'guide-o' },
  { label: '到店开门', icon: 'lock' },
  { label: '订单续时', icon: 'clock-o' },
  { label: 'WiFi 连接', icon: 'wifi-o' },
]

const quickRow = [
  { label: '特惠充值', icon: 'gold-coin-o', tone: 'gold' },
  { label: '特惠团购', icon: 'shop-o', tone: 'orange' },
  { label: '核销验券', icon: 'coupon-o', tone: 'green' },
  { label: '联系客服', icon: 'service-o', tone: 'blue' },
]

function later(): void {
  showToast('暂未开放')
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
  return `(${Math.min(...mins)}-${Math.max(...maxs)}人)`
}

function capacityText(room: BrowseRoomVO): string {
  const min = room.minCapacity
  const max = room.maxCapacity ?? room.capacity
  if (min && max) {
    return `${min}-${max}人`
  }
  return max ? `${max}人` : ''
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
  <div class="ktv-page detail">
    <van-nav-bar
      title="门店详情"
      left-arrow
      @click-left="goBack"
    />

    <PageState
      :loading="loading && store === null"
      :error="errorMessage"
      @retry="loadAll"
    >
      <section class="hero-head">
        <div class="brand-row">
          <span class="brand-row__logo"><van-icon name="music-o" /></span>
          <span class="brand-row__name">KTV 智能预约</span>
        </div>

        <div class="safety">
          <div
            v-for="item in safetyBadges"
            :key="item"
            class="safety__item"
          >
            <span class="safety__mark">禁</span>
            <span class="safety__text">{{ item }}</span>
          </div>
        </div>

        <div class="recharge-bar" @click="later">
          <span class="recharge-bar__icon"><van-icon name="gold-coin-o" /></span>
          <span class="recharge-bar__title">充值福利</span>
          <span class="recharge-bar__sub">最高享 688 优惠</span>
          <span class="recharge-bar__go">去充值 <van-icon name="arrow" /></span>
        </div>
      </section>

      <section class="head">
        <div class="head__row">
          <h1 class="head__name">
            {{ displayStoreName }}
          </h1>
          <button
            v-if="store"
            type="button"
            class="head__switch"
            @click="goStores"
          >
            <van-icon name="exchange" /> 切换门店
          </button>
        </div>

        <div class="addr">
          <div class="addr__main">
            <p class="addr__text">
              {{ store?.address || '—' }}
            </p>
            <p class="addr__distance">距我 —</p>
          </div>
          <button
            type="button"
            class="addr__btn"
            @click="onNavigate"
          >
            <van-icon name="guide-o" />
            导航
          </button>
          <button
            type="button"
            class="addr__btn"
            @click="onCall"
          >
            <van-icon name="phone-o" />
            电话
          </button>
        </div>
        <div class="tags">
          <span>有停车位</span>
          <span>全新装修</span>
          <span>可自带酒水</span>
        </div>

        <div class="services">
          <button
            v-for="item in serviceRow"
            :key="item.label"
            type="button"
            class="services__item"
            @click="later"
          >
            <van-icon :name="item.icon" />
            <span>{{ item.label }}</span>
          </button>
        </div>
      </section>

      <section class="quick-row">
        <button
          v-for="item in quickRow"
          :key="item.label"
          type="button"
          class="quick-row__item"
          @click="later"
        >
          <span class="quick-row__icon" :class="`quick-row__icon--${item.tone}`" >
            <van-icon :name="item.icon" />
          </span>
          <span class="quick-row__label">{{ item.label }}</span>
        </button>
      </section>

      <section class="block">
        <div class="date-row">
          <button
            v-for="item in dates"
            :key="item.key"
            type="button"
            class="date-item"
            :class="{ 'date-item--active': activeDate === item.key }"
            @click="changeDate(item.key)"
          >
            <span class="date-item__label">{{ item.label }}</span>
            <span class="date-item__day">{{ item.display }}</span>
          </button>
        </div>

        <div class="type-row">
          <button
            type="button"
            class="type-chip"
            :class="{ 'type-chip--active': activeTypeId === '' }"
            @click="changeType('')"
          >
            全部
          </button>
          <button
            v-for="type in roomTypes"
            :key="type.id"
            type="button"
            class="type-chip"
            :class="{ 'type-chip--active': activeTypeId === type.id }"
            @click="changeType(type.id)"
          >
            {{ type.name }}{{ typeCapacity(type.id) }}
          </button>
        </div>
      </section>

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
            class="room"
          >
            <div class="room__top">
              <div class="room__thumb">
                <img :src="roomThumb" alt="" class="room__thumb-img">
                <span
                  v-if="statusText(room).text"
                  class="room__thumb-status"
                  :class="`room__thumb-status--${statusText(room).tone}`"
                >{{ statusText(room).text }}</span>
              </div>

              <div class="room__body">
                <h3 class="room__name">
                  {{ room.name }}
                  <span class="room__type">【{{ room.roomTypeName || '包厢' }}】</span>
                </h3>

                <div class="room__tags">
                  <span>平价酒水</span>
                  <span>禁止未成年进入</span>
                </div>

                <p
                  v-if="capacityText(room)"
                  class="room__capacity"
                >
                  {{ capacityText(room) }} | 音效 | 曲库 | 灯光
                </p>

                <div class="room__bottom">
                  <div class="room__prices">
                    <span
                      v-for="pkg in packagesForRoom(room).slice(0, 2)"
                      :key="pkg.id"
                      class="room__price"
                    >
                      {{ packageLabel(pkg) }}
                    </span>
                  </div>

                  <button
                    type="button"
                    class="room__book"
                    @click="goBooking(room)"
                  >
                    预定
                  </button>
                </div>
              </div>
            </div>

            <AvailabilityBar
              v-if="realtime[room.id]"
              compact
              :display-start="realtime[room.id]!.displayStart"
              :display-end="realtime[room.id]!.displayEnd"
              :blocked="realtime[room.id]!.blockedIntervals"
            />
          </li>
        </ul>
      </PageState>
    </PageState>
  </div>
</template>

<style scoped>
.detail {
  padding-bottom: 24px;
  background: var(--page-bg);
}

.hero-head {
  padding: 12px 12px 44px;
  background: linear-gradient(160deg, var(--brand-green-deep) 0%, var(--brand-green) 100%);
}

.brand-row {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

.brand-row__logo {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.24);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
}

.safety {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 6px;
  padding: 10px 12px;
  background: linear-gradient(120deg, var(--brand-green) 0%, var(--brand-green) 100%);
}

.safety__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  padding: 6px 2px;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.92);
}

.safety__mark {
  width: 20px;
  height: 20px;
  border-radius: 50%;
  border: 2px solid #e0378a;
  color: #e0378a;
  font-size: 11px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.safety__text {
  font-size: 8px;
  color: #2f7a2c;
  text-align: center;
  line-height: 1.2;
}

.recharge-bar {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 8px 12px 0;
  padding: 8px 10px;
  border-radius: 10px;
  background: linear-gradient(100deg, var(--brand-green-soft) 0%, var(--brand-green-soft) 100%);
  font-size: 11px;
  color: #3f8f3f;
}

.recharge-bar__icon {
  color: var(--brand-green);
  font-size: 14px;
}

.recharge-bar__title {
  font-weight: 600;
}

.recharge-bar__sub {
  color: #8a8f99;
}

.recharge-bar__go {
  margin-left: auto;
  color: #3f8f3f;
}

.addr__main {
  flex: 1 1 0;
  min-width: 0;
}

.addr__distance {
  margin: 2px 0 0;
  font-size: 11px;
  color: #b0b5bd;
}

.head {
  margin: -24px 12px 0;
  padding: 16px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.head__row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.head__name {
  flex: 1 1 0;
  min-width: 0;
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--text-main);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.head__status {
  flex: 0 0 auto;
  padding: 2px 8px;
  border-radius: 6px;
  font-size: 11px;
}

.head__status--open {
  background: var(--brand-green-soft);
  color: #2f7a2c;
}

.head__status--closed {
  background: #f2f3f5;
  color: #8a8f99;
}

.addr {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 12px;
  padding: 12px;
  border-radius: 12px;
  background: var(--page-bg);
}

.addr__text {
  flex: 1 1 0;
  min-width: 0;
  margin: 0;
  font-size: 12px;
  line-height: 1.5;
  color: #4b5563;
}

.addr__btn {
  flex: 0 0 auto;
  width: 44px;
  padding: 0;
  border: none;
  background: transparent;
  color: #4b5563;
  font-size: 11px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.block {
  margin-top: 12px;
  padding: 12px 16px 16px;
  background: #fff;
}

.date-row {
  display: flex;
  gap: 6px;
}

.date-item {
  flex: 1 1 0;
  min-width: 0;
  padding: 8px 4px;
  border: 1px solid #eceff1;
  border-radius: 10px;
  background: var(--page-bg);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.date-item--active {
  border-color: transparent;
  background: var(--brand-green-soft);
}

.date-item__label {
  font-size: 12px;
  color: #4b5563;
}

.date-item__day {
  font-size: 11px;
  color: #8a8f99;
}

.date-item--active .date-item__label,
.date-item--active .date-item__day {
  color: #1f5314;
  font-weight: 600;
}

.type-row {
  display: flex;
  gap: 8px;
  margin-top: 12px;
  overflow-x: auto;
}

.type-chip {
  flex: 0 0 auto;
  padding: 5px 12px;
  border: 1px solid #eceff1;
  border-radius: 999px;
  background: var(--page-bg);
  color: #4b5563;
  font-size: 12px;
}

.type-chip--active {
  border-color: transparent;
  background: var(--brand-green-soft);
  color: #1f5314;
  font-weight: 600;
}

.rooms {
  margin: 12px 16px 0;
  padding: 0;
  list-style: none;
}

.room {
  margin-bottom: 12px;
  padding: 12px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.room__top {
  display: flex;
  gap: 12px;
}


.head__switch {
  flex: 0 0 auto;
  padding: 3px 10px;
  border: 1px solid #d9f2c8;
  border-radius: 999px;
  background: var(--brand-green-soft);
  color: #3f8f3f;
  font-size: 11px;
}

.tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}

.tags span {
  padding: 2px 8px;
  border-radius: 4px;
  background: #f2f4f2;
  color: #6b7280;
  font-size: 10px;
}

.services__item + .services__item {
  border-left: 1px solid #eef1ee;
}

.services {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 4px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid #f2f4f2;
}

.services__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  border: none;
  background: transparent;
  color: var(--text-sub);
  font-size: 11px;
}

.services__item :deep(.van-icon) {
  font-size: 18px;
  color: var(--brand-green-deep);
}

.quick-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 4px;
  margin-top: 10px;
  padding: 14px 10px;
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.quick-row__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  border: none;
  background: transparent;
  opacity: 0.72;
}

.quick-row__icon {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.quick-row__icon--gold {
  background: var(--price-orange-soft);
  color: #e0a11a;
}

.quick-row__icon--orange {
  background: var(--price-orange-soft);
  color: #ef8b2c;
}

.quick-row__icon--green {
  background: var(--brand-green-soft);
  color: var(--brand-green);
}

.quick-row__icon--blue {
  background: #e6f3ff;
  color: #2f8fe0;
}

.quick-row__label {
  font-size: 11px;
  color: #6b7280;
}

.room__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 5px;
}

.room__tags span {
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--brand-green-soft);
  color: #4e9a45;
  font-size: 10px;
}

.room__thumb {
  position: relative;
  width: 96px;
  height: 120px;
  flex: 0 0 96px;
  border-radius: 8px;
  overflow: hidden;
  background: var(--brand-green-soft);
}

.room__thumb-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.room__thumb-text {
  color: #fff;
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 1px;
}

.room__body {
  flex: 1 1 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.room__bottom {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 8px;
  margin-top: auto;
}

.room__name {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--text-main);
}

.room__type {
  font-size: 12px;
  font-weight: 400;
  color: #4b5563;
}

.room__badge {
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 10px;
}

.room__badge--free {
  background: var(--brand-green-soft);
  color: #2f7a2c;
}

.room__badge--busy {
  background: var(--price-orange-soft);
  color: var(--price-orange);
}

.room__badge--off {
  background: #f2f3f5;
  color: #8a8f99;
}

.room__thumb-status {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 2px 0;
  text-align: center;
  font-size: 9px;
  color: #fff;
}

.room__thumb-status--busy {
  background: rgba(255, 138, 0, 0.9);
}

.room__thumb-status--free {
  background: rgba(78, 194, 75, 0.9);
}

.room__thumb-status--off {
  background: rgba(138, 143, 153, 0.9);
}

.room__capacity {
  margin: 6px 0 0;
  font-size: 12px;
  color: #8a8f99;
}

.room__prices {
  flex: 1 1 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 6px;
}

.room__price {
  font-size: 12px;
  color: var(--price-orange);
}

.room__book {
  flex: 0 0 auto;
  width: 56px;
  height: 40px;
  padding: 0;
  border: none;
  border-radius: 8px;
  background: linear-gradient(120deg, #a8ef86 0%, var(--brand-green) 100%);
  color: #1f5314;
  font-size: 13px;
  font-weight: 600;
}
</style>
