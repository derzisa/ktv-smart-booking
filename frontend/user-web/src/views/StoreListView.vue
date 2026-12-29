<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { LocationQueryRaw } from 'vue-router'
import { showToast } from 'vant'
import PageState from '@/components/PageState.vue'
import storeThumb from '@/assets/images/store-thumb.jpg'
import { listStores, listStoreRegions } from '@/api/store'
import { getErrorMessage } from '@/utils/request'
import { formatBusinessHours } from '@/utils/format'
import type { StoreRegionVO, StoreVO } from '@/types/store'

/**
 * 门店列表（Night Signal）：
 * - URL keyword 与搜索框双向同步（无循环请求）；城市/区县筛选来自 GET /stores/regions?status=OPEN
 * - 仅在点击「距离排序」时请求定位；开启后拉全量匹配门店本地 Haversine 排序、本地分片加载更多
 * - 整张卡片可点进详情；导航 / 电话 / 前往预订 各自独立，click.stop 防连带跳转
 */
const PAGE_SIZE = 5
const DISTANCE_FETCH_SIZE = 100
const DISTANCE_MAX_ITEMS = 500
const GEO_TIMEOUT_MS = 8000

interface UserCoord {
  lat: number
  lng: number
}

const route = useRoute()
const router = useRouter()
const keyword = ref('')
const appliedKeyword = ref('')

const stores = ref<StoreVO[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const loadingMore = ref(false)
const finished = ref(false)
const errorMessage = ref('')

// 区域三级筛选：选项来自 regions；未选城市时区县下拉固定禁用并显示「全部区县」
const regions = ref<StoreRegionVO[]>([])
const regionsLoading = ref(false)
const regionsError = ref(false)
const selectedProvince = ref('')
const selectedCity = ref('')
const selectedDistrict = ref('')

// 距离排序（坐标仅保存在内存 ref，不持久化）
const distanceSortOn = ref(false)
const locating = ref(false)
const distanceTip = ref('')
const userCoord = ref<UserCoord | null>(null)
const distanceKmMap = ref<Record<string, number>>({})
const distanceAll = ref<StoreVO[]>([])

/** 请求序号守卫：筛选/关键词/开关快速变化时，丢弃晚到的旧响应 */
let listSeq = 0
let unmounted = false

const isEmpty = computed(
  () => !loading.value && errorMessage.value === '' && stores.value.length === 0,
)

/** 省份去重：保持 regions 返回顺序稳定（后端已按 province/city/district 升序） */
const provinceOptions = computed(() => {
  const seen = new Set<string>()
  const result: string[] = []
  for (const item of regions.value) {
    if (!item.province || seen.has(item.province)) continue
    seen.add(item.province)
    result.push(item.province)
  }
  return result
})

/** 城市选项：已选省份只列该省下城市；未选省份列全部去重城市 */
const cityOptions = computed(() => {
  const seen = new Set<string>()
  const result: string[] = []
  for (const item of regions.value) {
    if (selectedProvince.value && item.province !== selectedProvince.value) continue
    if (!item.city || seen.has(item.city)) continue
    seen.add(item.city)
    result.push(item.city)
  }
  return result
})

const districtOptions = computed(() => {
  if (!selectedCity.value) {
    return []
  }
  const seen = new Set<string>()
  for (const item of regions.value) {
    if (selectedProvince.value && item.province !== selectedProvince.value) continue
    if (item.city === selectedCity.value && item.district) {
      seen.add(item.district)
    }
  }
  return Array.from(seen)
})

const hasActiveFilter = computed(
  () =>
    Boolean(
      appliedKeyword.value ||
        selectedProvince.value ||
        selectedCity.value ||
        selectedDistrict.value,
    ),
)

function readRouteKeyword(): string {
  const raw = route.query.keyword
  return typeof raw === 'string' ? raw.trim() : ''
}

function syncUrlKeyword(kw: string): void {
  const currentRaw = typeof route.query.keyword === 'string' ? route.query.keyword : ''
  if (currentRaw === kw) {
    return
  }
  const nextQuery: LocationQueryRaw = { ...route.query }
  if (kw) {
    nextQuery.keyword = kw
  } else {
    delete nextQuery.keyword
  }
  void router.replace({ path: '/stores', query: nextQuery })
}

function currentFilters() {
  return {
    status: 'OPEN' as const,
    keyword: appliedKeyword.value || undefined,
    province: selectedProvince.value || undefined,
    city: selectedCity.value || undefined,
    district: selectedDistrict.value || undefined,
  }
}

async function fetchPage(next: number): Promise<void> {
  const result = await listStores({
    page: next,
    size: PAGE_SIZE,
    ...currentFilters(),
  })
  stores.value = next === 1 ? result.records : [...stores.value, ...result.records]
  total.value = result.total
  page.value = result.page
  finished.value = stores.value.length >= result.total
}

function isValidCoord(lng: number, lat: number): boolean {
  return Number.isFinite(lng) && Number.isFinite(lat) && Math.abs(lat) <= 90 && Math.abs(lng) <= 180
}

/** Haversine 球面直线距离（km） */
function haversineKm(aLat: number, aLng: number, bLat: number, bLng: number): number {
  const toRad = (deg: number): number => (deg * Math.PI) / 180
  const earthRadiusKm = 6371
  const dLat = toRad(bLat - aLat)
  const dLng = toRad(bLng - aLng)
  const h =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(aLat)) * Math.cos(toRad(bLat)) * Math.sin(dLng / 2) ** 2
  return 2 * earthRadiusKm * Math.asin(Math.min(1, Math.sqrt(h)))
}

function sortByDistance(
  list: StoreVO[],
  coord: UserCoord,
): { sorted: StoreVO[]; kmMap: Record<string, number> } {
  const kmMap: Record<string, number> = {}
  const decorated = list.map((item, index) => {
    let km: number | null = null
    const lng = item.longitude
    const lat = item.latitude
    if (typeof lng === 'number' && typeof lat === 'number' && isValidCoord(lng, lat)) {
      km = haversineKm(coord.lat, coord.lng, lat, lng)
      kmMap[item.id] = km
    }
    return { item, index, km }
  })
  decorated.sort((a, b) => {
    if (a.km !== null && b.km !== null) {
      return a.km - b.km || a.index - b.index
    }
    if (a.km !== null) return -1
    if (b.km !== null) return 1
    return a.index - b.index
  })
  return { sorted: decorated.map((d) => d.item), kmMap }
}

/** 开启距离排序时按当前筛选分页拉全量（100/页，上限 500 条），本地排序后按 PAGE_SIZE 分片 */
async function loadAllAndSortByDistance(seq: number): Promise<void> {
  const coord = userCoord.value
  if (!coord) {
    distanceSortOn.value = false
    await reloadNormal(seq)
    return
  }
  loading.value = true
  errorMessage.value = ''
  finished.value = false
  try {
    const first = await listStores({ page: 1, size: DISTANCE_FETCH_SIZE, ...currentFilters() })
    if (seq !== listSeq || unmounted) return
    let all = [...first.records]
    const expectedTotal = first.total
    let partialFailed = false

    while (all.length < expectedTotal && all.length < DISTANCE_MAX_ITEMS) {
      const nextPage = Math.floor(all.length / DISTANCE_FETCH_SIZE) + 1
      try {
        const next = await listStores({
          page: nextPage,
          size: DISTANCE_FETCH_SIZE,
          ...currentFilters(),
        })
        if (seq !== listSeq || unmounted) return
        if (!next.records.length) break
        all = [...all, ...next.records]
      } catch {
        partialFailed = true
        break
      }
    }

    const truncated = all.length > DISTANCE_MAX_ITEMS
    if (truncated) {
      all = all.slice(0, DISTANCE_MAX_ITEMS)
    }
    const { sorted, kmMap } = sortByDistance(all, coord)
    distanceAll.value = sorted
    distanceKmMap.value = kmMap
    stores.value = sorted.slice(0, PAGE_SIZE)
    total.value = sorted.length
    page.value = 1
    finished.value = stores.value.length >= sorted.length

    if (partialFailed) {
      distanceTip.value = '部分门店未拉到，已按已加载门店距离排序'
      showToast(distanceTip.value)
    } else if (truncated || (sorted.length >= DISTANCE_MAX_ITEMS && expectedTotal > DISTANCE_MAX_ITEMS)) {
      distanceTip.value = `门店较多，仅对前 ${DISTANCE_MAX_ITEMS} 家按距离排序`
      showToast(distanceTip.value)
    } else {
      distanceTip.value = ''
    }
  } catch (error) {
    if (seq !== listSeq || unmounted) return
    // 首页拉取失败：降级回后端默认分页，不阻塞列表
    distanceSortOn.value = false
    userCoord.value = null
    distanceKmMap.value = {}
    distanceTip.value = '距离排序加载失败，已恢复默认排序'
    showToast(distanceTip.value)
    await reloadNormal(seq, error)
  } finally {
    if (seq === listSeq && !unmounted) {
      loading.value = false
    }
  }
}

async function reloadNormal(seq: number, fallbackCause?: unknown): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  finished.value = false
  try {
    await fetchPage(1)
  } catch (error) {
    if (seq !== listSeq || unmounted) return
    stores.value = []
    total.value = 0
    errorMessage.value = getErrorMessage(error ?? fallbackCause)
  } finally {
    if (seq === listSeq && !unmounted) {
      loading.value = false
    }
  }
}

async function refreshList(): Promise<void> {
  const seq = ++listSeq
  loadingMore.value = false
  if (distanceSortOn.value) {
    await loadAllAndSortByDistance(seq)
  } else {
    await reloadNormal(seq)
  }
}

async function reload(): Promise<void> {
  await refreshList()
}

async function loadMore(): Promise<void> {
  // 注意：van-list 触发 @load 前已通过 v-model:loading 将 loadingMore 置 true，这里不能再拿它做守卫
  if (finished.value || loading.value) {
    loadingMore.value = false
    return
  }
  if (distanceSortOn.value) {
    // 距离排序模式：本地已排好序的全量列表分片，不再请求后端分页
    const nextPage = page.value + 1
    stores.value = distanceAll.value.slice(0, nextPage * PAGE_SIZE)
    page.value = nextPage
    finished.value = stores.value.length >= distanceAll.value.length
    loadingMore.value = false
    return
  }
  const seq = listSeq
  loadingMore.value = true
  try {
    await fetchPage(page.value + 1)
  } catch (error) {
    if (seq === listSeq) {
      showToast(getErrorMessage(error))
    }
  } finally {
    loadingMore.value = false
  }
}

async function loadRegions(): Promise<void> {
  regionsLoading.value = true
  regionsError.value = false
  try {
    regions.value = await listStoreRegions('OPEN')
  } catch {
    regionsError.value = true
    regions.value = []
  } finally {
    regionsLoading.value = false
  }
}

/** 切换省份（含清空省份）：统一清空城市与区县，仅刷新一次 */
function onProvinceChange(): void {
  selectedCity.value = ''
  selectedDistrict.value = ''
  void refreshList()
}

/** 切换城市：统一清空区县，仅刷新一次 */
function onCityChange(): void {
  selectedDistrict.value = ''
  void refreshList()
}

function onFilterChange(): void {
  void refreshList()
}

function onSearch(): void {
  const kw = keyword.value.trim()
  keyword.value = kw
  appliedKeyword.value = kw
  syncUrlKeyword(kw)
  void refreshList()
}

function clearSearch(): void {
  keyword.value = ''
  appliedKeyword.value = ''
  syncUrlKeyword('')
  void refreshList()
}

function resetFilters(): void {
  keyword.value = ''
  appliedKeyword.value = ''
  selectedProvince.value = ''
  selectedCity.value = ''
  selectedDistrict.value = ''
  syncUrlKeyword('')
  void refreshList()
}

function requestPosition(): Promise<GeolocationPosition> {
  return new Promise((resolve, reject) => {
    navigator.geolocation.getCurrentPosition(resolve, reject, {
      enableHighAccuracy: false,
      timeout: GEO_TIMEOUT_MS,
      maximumAge: 60_000,
    })
  })
}

async function onToggleDistance(): Promise<void> {
  if (locating.value) {
    return
  }
  if (distanceSortOn.value) {
    distanceSortOn.value = false
    userCoord.value = null
    distanceKmMap.value = {}
    distanceAll.value = []
    distanceTip.value = ''
    await refreshList()
    return
  }

  if (typeof navigator === 'undefined' || !navigator.geolocation) {
    distanceSortOn.value = false
    distanceTip.value = '当前浏览器不支持定位，已按默认顺序展示'
    showToast(distanceTip.value)
    return
  }

  locating.value = true
  distanceTip.value = ''
  try {
    const pos = await requestPosition()
    if (unmounted) return
    const { latitude, longitude } = pos.coords
    if (!isValidCoord(longitude, latitude)) {
      throw new Error('invalid coordinate')
    }
    userCoord.value = { lat: latitude, lng: longitude }
    distanceSortOn.value = true
    await refreshList()
  } catch (error) {
    if (unmounted) return
    distanceSortOn.value = false
    userCoord.value = null
    distanceKmMap.value = {}
    const code = (error as GeolocationPositionError | undefined)?.code
    const permDenied = code === 1
    distanceTip.value = permDenied
      ? '定位权限被拒绝，已按默认顺序展示'
      : '定位失败，已按默认顺序展示'
    showToast(distanceTip.value)
  } finally {
    locating.value = false
  }
}

function storeDistanceText(store: StoreVO): string {
  if (!distanceSortOn.value) return ''
  const km = distanceKmMap.value[store.id]
  return typeof km === 'number' ? `距我 ${km.toFixed(1)} km` : ''
}

// URL keyword 变化（首页再次搜索 / 前进后退）同步搜索；页面内搜索已提前写入 appliedKeyword，不会重复 reload
watch(
  () => route.query.keyword,
  () => {
    const kw = readRouteKeyword()
    if (kw === appliedKeyword.value) {
      keyword.value = kw
      return
    }
    keyword.value = kw
    appliedKeyword.value = kw
    void refreshList()
  },
)

function hoursRange(store: StoreVO): string {
  return formatBusinessHours(store.openTime, store.closeTime)
}

function goDetail(id: string): void {
  void router.push(`/stores/${id}`)
}

function goAi(): void {
  void router.push('/ai-assistant')
}

function onCardKeyup(event: KeyboardEvent, id: string): void {
  if (event.target !== event.currentTarget) {
    return
  }
  if (event.key === 'Enter' || event.key === ' ') {
    event.preventDefault()
    goDetail(id)
  }
}

/** 导航：有经纬度才可点，唤起高德地图；无坐标则按钮禁用，不做假入口 */
function canNavigate(store: StoreVO): boolean {
  return typeof store.longitude === 'number' && typeof store.latitude === 'number'
}

function openNavigate(store: StoreVO): void {
  if (!canNavigate(store)) {
    return
  }
  const url = `https://uri.amap.com/marker?position=${store.longitude},${store.latitude}&name=${encodeURIComponent(
    store.name,
  )}&coordinate=gaode&callnative=0`
  window.open(url, '_blank', 'noopener')
}

/** 电话：有号码才可点，走 tel: 协议 */
function canCall(store: StoreVO): boolean {
  return Boolean(store.contactNumber)
}

function callStore(store: StoreVO): void {
  if (!store.contactNumber) {
    return
  }
  window.location.href = `tel:${store.contactNumber}`
}

// 「智能预约」悬浮胶囊：滚动累计 ≥8px 右滑收起（露左端 48px 图标），真正停滚 400ms 后平滑展开一次
// 位置固定在 TabBar 上方（不做碰撞上移）；持续滚动只保持收起不反向，避免小幅滑动/短间隔滚动抽搐
const FAB_SCROLL_THRESHOLD_PX = 8
const FAB_IDLE_EXPAND_DELAY_MS = 400
const fabCollapsed = ref(false)
let fabIdleTimer: ReturnType<typeof setTimeout> | null = null
let fabLastY = 0
let fabMoved = 0

function readWindowY(): number {
  return window.scrollY || document.documentElement.scrollTop || 0
}

function onWindowScroll(): void {
  const y = readWindowY()
  fabMoved += Math.abs(y - fabLastY)
  fabLastY = y
  if (fabMoved >= FAB_SCROLL_THRESHOLD_PX) {
    if (!fabCollapsed.value) {
      fabCollapsed.value = true
    }
    // 消费掉已触发位移，防止累计残留导致展开后被轻微惯性余波立即再次收起
    fabMoved = 0
  }
  if (fabIdleTimer !== null) {
    clearTimeout(fabIdleTimer)
  }
  fabIdleTimer = setTimeout(() => {
    fabIdleTimer = null
    fabMoved = 0
    fabLastY = readWindowY()
    if (fabCollapsed.value) {
      fabCollapsed.value = false
    }
  }, FAB_IDLE_EXPAND_DELAY_MS)
}

onMounted(() => {
  const kw = readRouteKeyword()
  keyword.value = kw
  appliedKeyword.value = kw
  // 只触发一次列表查询，避免 init 与 watch 重复 reload；区域筛选并行加载且不阻塞列表
  void refreshList()
  void loadRegions()
  fabLastY = readWindowY()
  window.addEventListener('scroll', onWindowScroll, { passive: true })
})

onBeforeUnmount(() => {
  unmounted = true
  listSeq += 1
  window.removeEventListener('scroll', onWindowScroll)
  if (fabIdleTimer !== null) {
    clearTimeout(fabIdleTimer)
    fabIdleTimer = null
  }
})
</script>

<template>
  <div class="ktv-page store-list-page">
    <header class="stores-head">
      <h1>门店</h1>
      <div class="stores-search">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="11" cy="11" r="6.5" /><path d="m16 16 4.5 4.5" /></svg>
        <input
          v-model="keyword"
          type="search"
          placeholder="搜索门店名称或地址"
          autocomplete="off"
          aria-label="搜索门店名称或地址"
          @keyup.enter="onSearch"
        >
        <button
          v-if="keyword"
          type="button"
          class="stores-search__clear"
          aria-label="清空搜索"
          @click="clearSearch"
        >
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true"><path d="M6 6l12 12M18 6 6 18" /></svg>
        </button>
        <button
          type="button"
          @click="onSearch"
        >
          搜索
        </button>
      </div>

      <div class="filter-row">
        <label class="filter-select-wrap">
          <span class="sr-only">选择省份</span>
          <select
            v-model="selectedProvince"
            class="filter-select"
            aria-label="选择省份"
            :title="selectedProvince || '全部省份'"
            :disabled="regionsLoading || regionsError"
            @change="onProvinceChange"
          >
            <option value="">{{ regionsLoading ? '加载中…' : '全部省份' }}</option>
            <option v-for="p in provinceOptions" :key="p" :value="p">
              {{ p }}
            </option>
          </select>
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m7 10 5 5 5-5" /></svg>
        </label>

        <label class="filter-select-wrap">
          <span class="sr-only">选择城市</span>
          <select
            v-model="selectedCity"
            class="filter-select"
            aria-label="选择城市"
            :title="selectedCity || '全部城市'"
            :disabled="regionsLoading || regionsError"
            @change="onCityChange"
          >
            <option value="">{{ regionsLoading ? '加载中…' : '全部城市' }}</option>
            <option v-for="c in cityOptions" :key="c" :value="c">
              {{ c }}
            </option>
          </select>
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m7 10 5 5 5-5" /></svg>
        </label>

        <label class="filter-select-wrap">
          <span class="sr-only">选择区县</span>
          <select
            v-model="selectedDistrict"
            class="filter-select"
            aria-label="选择区县"
            :title="selectedDistrict || '全部区县'"
            :disabled="!selectedCity || regionsLoading || regionsError"
            @change="onFilterChange"
          >
            <option value="">全部区县</option>
            <option v-for="d in districtOptions" :key="d" :value="d">
              {{ d }}
            </option>
          </select>
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m7 10 5 5 5-5" /></svg>
        </label>
      </div>

      <div class="sort-row">
        <button
          type="button"
          class="dist-toggle"
          :class="{ 'is-active': distanceSortOn }"
          :disabled="locating"
          :aria-pressed="distanceSortOn"
          @click="onToggleDistance"
        >
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 21s6.5-5.2 6.5-10.5a6.5 6.5 0 1 0-13 0C5.5 15.8 12 21 12 21Z" /><circle cx="12" cy="10.4" r="2.2" /></svg>
          <span>{{ locating ? '定位中…' : distanceSortOn ? '离我最近' : '距离排序' }}</span>
          <span v-if="distanceSortOn && !locating" class="dist-dot" aria-hidden="true" />
        </button>
        <button
          v-if="hasActiveFilter"
          type="button"
          class="filter-clear"
          @click="resetFilters"
        >
          清除
        </button>
        <button
          v-if="regionsError"
          type="button"
          class="regions-retry"
          @click="loadRegions"
        >
          区域筛选加载失败 · 重试
        </button>
        <p v-if="distanceTip" class="distance-tip" role="status">{{ distanceTip }}</p>
      </div>
    </header>

    <main class="stores-body">
      <PageState
        :loading="loading"
        :error="errorMessage"
        :empty="isEmpty"
        empty-text="没有找到相关门店"
        @retry="reload"
      >
        <template #empty-action>
          <button
            v-if="hasActiveFilter"
            type="button"
            class="k-btn k-btn--soft k-btn--sm"
            @click="resetFilters"
          >
            清空筛选条件
          </button>
        </template>
        <ul class="cards">
          <li
            v-for="store in stores"
            :key="store.id"
            class="store-card"
            :class="{ 'store-card--closed': store.status !== 'OPEN' }"
            role="button"
            tabindex="0"
            :aria-label="store.name + (store.status === 'OPEN' ? '，营业中' : '，已打烊') + '，点击进入门店详情'"
            @click="goDetail(store.id)"
            @keyup="onCardKeyup($event, store.id)"
          >
            <div class="store-card__top">
              <div class="store-thumb">
                <img :src="storeThumb" alt="" class="store-thumb__img">
              </div>
              <div class="store-card__main">
                <div class="store-card__name">
                  <h3 class="store-card__title">{{ store.name }}</h3>
                  <span class="tag" :class="store.status === 'OPEN' ? 'tag--ok tag--dot' : 'tag--muted'">{{ store.status === 'OPEN' ? '营业中' : '已打烊' }}</span>
                </div>
                <p class="store-card__addr">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 21s7-5.6 7-11a7 7 0 1 0-14 0c0 5.4 7 11 7 11z" /><circle cx="12" cy="10" r="2.6" /></svg>
                  <span>{{ store.district ? `${store.city}${store.district} · ` : `${store.city} · ` }}{{ store.address }}</span>
                </p>
                <div class="store-card__meta">
                  <b v-if="hoursRange(store)" class="store-card__hours">{{ hoursRange(store) }}</b>
                  <span v-if="storeDistanceText(store)" class="store-card__km">{{ storeDistanceText(store) }}</span>
                </div>
              </div>
            </div>
            <div class="store-ticket">
              <button
                type="button"
                class="store-ticket__seg"
                :disabled="!canNavigate(store)"
                @click.stop="openNavigate(store)"
              >
                导航
              </button>
              <button
                type="button"
                class="store-ticket__seg"
                :disabled="!canCall(store)"
                @click.stop="callStore(store)"
              >
                电话
              </button>
              <button
                type="button"
                class="store-ticket__seg store-ticket__seg--book"
                @click.stop="goDetail(store.id)"
              >
                <span>前往预订</span>
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 5l7 7-7 7" /></svg>
              </button>
            </div>
          </li>
        </ul>

        <van-list
          v-model:loading="loadingMore"
          :finished="finished"
          :immediate-check="false"
          finished-text="没有更多了"
          loading-text="加载中…"
          @load="loadMore"
        />
      </PageState>
    </main>

    <div class="ai-fab-layer">
      <button
        type="button"
        class="ai-fab"
        :class="{ 'is-collapsed': fabCollapsed }"
        aria-label="智能预约"
        @click="goAi"
      >
        <span class="ai-fab__ico" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="3" width="6" height="11" rx="3" /><path d="M5.5 11.5a6.5 6.5 0 0 0 13 0" /><path d="M12 18v3" /><path d="M9 21h6" /><path d="M19 3.2l.55 1.5 1.5.55-1.5.55L19 7.3l-.55-1.5-1.5-.55 1.5-.55Z" fill="currentColor" stroke="none" /></svg>
        </span>
        <span class="ai-fab__txt">智能预约</span>
      </button>
    </div>
  </div>
</template>

<style scoped>
.store-list-page {
  padding-bottom: 20px;
  position: relative;
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
}

.stores-head {
  padding: calc(8px + env(safe-area-inset-top)) 16px 0;
  box-sizing: border-box;
}

.stores-head h1 {
  margin: 0;
  font-size: 26px;
  font-weight: 800;
  letter-spacing: 0.3px;
  color: var(--t1);
}

.stores-search {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  height: 54px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 16px;
  padding: 0 4px 0 14px;
  box-sizing: border-box;
}

.stores-search > svg {
  width: 18px;
  height: 18px;
  color: var(--t3);
  flex: 0 0 18px;
}

.stores-search input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: none;
  background: transparent;
  font-size: 14px;
  color: var(--t1);
  font-family: inherit;
}

.stores-search input::placeholder {
  color: var(--t4);
}

.stores-search button.stores-search__clear {
  width: 36px;
  height: 44px;
  padding: 0;
  background: transparent;
  color: var(--t3);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 36px;
}

.stores-search .stores-search__clear svg {
  width: 15px;
  height: 15px;
}

.stores-search button {
  height: 44px;
  padding: 0 16px;
  border: 0;
  border-radius: 12px;
  background: var(--ink);
  color: #fff;
  font-size: 14px;
  font-weight: 700;
  flex: 0 0 auto;
}

.filter-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

.filter-select-wrap {
  position: relative;
  flex: 1 1 0;
  min-width: 0;
  display: block;
}

.filter-select {
  width: 100%;
  height: 44px;
  padding: 0 26px 0 9px;
  border-radius: 12px;
  border: 1px solid var(--line);
  background: #fff;
  color: var(--t1);
  font-size: 13px;
  font-weight: 600;
  font-family: inherit;
  appearance: none;
  -webkit-appearance: none;
  outline: none;
  box-sizing: border-box;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.filter-select:focus-visible {
  border-color: var(--primary);
}

.filter-select:disabled {
  background: var(--surface-2);
  color: var(--t3);
}

.filter-select-wrap > svg {
  position: absolute;
  right: 7px;
  top: 50%;
  transform: translateY(-50%);
  width: 16px;
  height: 16px;
  color: var(--t3);
  pointer-events: none;
}

.filter-clear {
  flex: 0 0 auto;
  height: 40px;
  padding: 0 14px;
  border: 0;
  border-radius: 999px;
  background: var(--primary-soft);
  color: var(--primary-deep);
  font-size: 13px;
  font-weight: 700;
  font-family: inherit;
}

.sort-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 10px;
  margin-top: 8px;
}

.dist-toggle {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 40px;
  padding: 0 13px;
  border-radius: 999px;
  border: 1px solid var(--line-2);
  background: #fff;
  color: var(--t2);
  font-size: 13px;
  font-weight: 600;
  font-family: inherit;
  flex: 0 0 auto;
}

.dist-toggle svg {
  width: 15px;
  height: 15px;
}

.dist-toggle.is-active {
  border-color: var(--ink);
  background: var(--ink);
  color: #fff;
}

.dist-toggle:disabled {
  opacity: 0.7;
}

.dist-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--accent);
}

.regions-retry {
  height: 36px;
  padding: 0 10px;
  border: 1px dashed #F0C2C7;
  border-radius: 10px;
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 12px;
  font-weight: 600;
  font-family: inherit;
}

.distance-tip {
  flex: 1 1 100%;
  margin: 0;
  font-size: 12px;
  line-height: 1.45;
  color: var(--t3);
}

.stores-body {
  /* 胶囊顶距视口底 = TabBar 66 + 间隙 10 + 胶囊 48 = 124px（+safe-area）；再加 12px 余量，滚到底时末卡操作条完整位于胶囊上方 */
  padding: 0 0 calc(124px + 12px + env(safe-area-inset-bottom));
}

.cards {
  margin: 0;
  padding: 0 16px;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.store-card {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 20px;
  padding: 8px 14px 0;
  box-sizing: border-box;
  cursor: pointer;
  overflow: hidden;
}

.store-card:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: 2px;
}

.store-card__top {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.store-thumb {
  width: 76px;
  height: 76px;
  flex: 0 0 76px;
  border-radius: 16px;
  overflow: hidden;
  background: #E6E9FA;
}

.store-thumb__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.store-card--closed .store-thumb__img {
  filter: grayscale(1);
  opacity: 0.55;
}

.store-card__main {
  flex: 1 1 0;
  min-width: 0;
}

.store-card__name {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  line-height: 22px;
}

.store-card__title {
  margin: 0;
  flex: 1 1 auto;
  min-width: 0;
  font-size: 16px;
  line-height: 22px;
  font-weight: 700;
  color: var(--t1);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.store-card--closed .store-card__title {
  color: var(--t2);
}

.store-card__name .tag {
  flex: 0 0 auto;
  white-space: nowrap;
}

.store-card__addr {
  display: flex;
  align-items: flex-start;
  gap: 4px;
  margin: 5px 0 0;
  min-width: 0;
}

.store-card__addr svg {
  width: 13px;
  height: 13px;
  flex: 0 0 13px;
  margin-top: 2px;
  color: var(--t3);
}

.store-card__addr span {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 12px;
  line-height: 17px;
  color: var(--t2);
  word-break: break-word;
}

.store-card__meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 5px;
}

.store-card__hours {
  font-family: var(--num);
  font-size: 13px;
  line-height: 20px;
  font-weight: 700;
  color: var(--t2);
  letter-spacing: 0.2px;
  white-space: nowrap;
}

.store-card__km {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 7px;
  background: var(--primary-soft);
  color: var(--primary-deep);
  font-family: var(--num);
  font-size: 12px;
  line-height: 22px;
  font-weight: 700;
  white-space: nowrap;
  letter-spacing: 0.1px;
}

/* 票券式三段操作条：贴卡片底边，顶边 1px 虚线票根，底角随卡片 20px 圆角裁切 */
.store-ticket {
  display: flex;
  align-items: stretch;
  height: 46px;
  margin: 10px -14px 0;
  border-top: 1px dashed var(--line-2);
  border-radius: 0 0 19px 19px;
  overflow: hidden;
}

.store-ticket__seg {
  position: relative;
  flex: 1 1 0;
  min-width: 0;
  min-height: 46px;
  border: 0;
  background: var(--surface-2);
  color: var(--t1);
  font-size: 14px;
  font-weight: 600;
  font-family: inherit;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 3px;
  padding: 0;
  cursor: pointer;
  white-space: nowrap;
}

.store-ticket__seg + .store-ticket__seg:not(.store-ticket__seg--book)::before {
  content: '';
  position: absolute;
  left: 0;
  top: 12px;
  bottom: 12px;
  width: 1px;
  background: var(--line);
}

.store-ticket__seg--book {
  flex: 1.25 1 0;
  background: var(--primary);
  color: #fff;
  font-weight: 700;
}

.store-ticket__seg--book svg {
  width: 14px;
  height: 14px;
}

.store-ticket__seg:disabled {
  background: #E6E9F1;
  color: var(--t4);
  cursor: not-allowed;
}

.stores-body :deep(.van-list__finished-text),
.stores-body :deep(.van-list__loading) {
  font-size: 12px;
  color: var(--t3);
  line-height: 40px;
  text-align: center;
}

/* 「智能预约」悬浮入口：固定裁切层负责裁掉滑出屏幕右缘的部分，不产生横向滚动、不遮挡其他元素点击 */
.ai-fab-layer {
  position: fixed;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  z-index: 25;
}

.ai-fab {
  --fab-w: 129px;
  position: absolute;
  right: 12px;
  bottom: calc(66px + env(safe-area-inset-bottom) + 10px);
  display: inline-flex;
  align-items: center;
  gap: 8px;
  width: var(--fab-w);
  height: 48px;
  padding: 0 12px 0 6px;
  border-radius: 999px;
  border: 1px solid var(--line-2);
  background: #fff;
  color: var(--t1);
  font-family: inherit;
  font-size: 15px;
  font-weight: 800;
  letter-spacing: 0.3px;
  white-space: nowrap;
  box-shadow: 0 10px 26px rgba(11, 14, 36, 0.16), 0 2px 6px rgba(11, 14, 36, 0.06);
  cursor: pointer;
  pointer-events: auto;
  box-sizing: border-box;
  transform: translateX(0);
  /* 收起/展开共用同一条曲线与时长（440ms 位于 380–480 与 420–520 交集），切 class 不改 transition 参数，中途反向零跳变 */
  transition: transform 440ms cubic-bezier(0.32, 0.72, 0, 1);
  will-change: transform;
}

.ai-fab__ico {
  width: 36px;
  height: 36px;
  flex: 0 0 36px;
  border-radius: 12px;
  background: var(--accent);
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.2);
}

.ai-fab__ico svg {
  width: 21px;
  height: 21px;
}

.ai-fab__txt {
  flex: 0 0 auto;
  display: inline-block;
}

.ai-fab.is-collapsed {
  transform: translateX(calc(100% - 36px));
}

@media (prefers-reduced-motion: reduce) {
  .ai-fab,
  .ai-fab.is-collapsed {
    transition: none;
  }
}
</style>
