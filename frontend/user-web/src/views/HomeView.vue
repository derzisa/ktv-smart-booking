<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { pageMyBookings } from '@/api/booking'
import { listStores } from '@/api/store'
import storeThumb from '@/assets/images/store-thumb.jpg'
import { useAuthStore } from '@/stores/auth'
import { formatAmount, formatBusinessHours } from '@/utils/format'
import type { BookingStatus, BookingVO } from '@/types/booking'
import type { StoreVO } from '@/types/store'

/**
 * 首页（Night Signal 浅色版）：浅色顶部（品牌/问候/随机标题/真实搜索）+ AI 助手卡片 + 精选门店 + 最近预约
 */
const router = useRouter()
const auth = useAuthStore()

const APP_TITLE = import.meta.env.VITE_APP_TITLE || 'KTV 预约'

/** 主标题候选池：每次进入首页随机取 1 句 */
const HERO_TITLES: readonly string[] = [
  '选个时段，开唱',
  '今晚，开嗓',
  '有空就唱',
  '麦已就位',
  '想唱就订',
  '来唱两首',
  '开嗓时间到',
  '约个包厢吧',
  '今晚有约了',
  '唱点喜欢的',
]

/** 最近预约每状态最多拉取条数：接口默认按 createdAt DESC，本地再按业务时间重排 */
const RECENT_FETCH_SIZE = 50
const RECENT_SHOW_LIMIT = 2
const FEATURED_STORE_SIZE = 3

const heroTitle = ref(HERO_TITLES[Math.floor(Math.random() * HERO_TITLES.length)] ?? '选个时段，开唱')
const searchKeyword = ref('')

const featuredStores = ref<StoreVO[]>([])
const storesLoading = ref(false)
const storesError = ref(false)
let featuredSeq = 0
let unmounted = false

const recentList = ref<BookingVO[]>([])
const loading = ref(false)
const unavailable = ref(false)

const STATUS_TEXT: Record<BookingStatus, string> = {
  PENDING_PAYMENT: '待支付',
  CONFIRMED: '待使用',
  IN_USE: '使用中',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  EXPIRED: '已超时',
}

const STATUS_TAG: Record<BookingStatus, string> = {
  PENDING_PAYMENT: 'tag--warn',
  CONFIRMED: 'tag--ok',
  IN_USE: 'tag--warn',
  COMPLETED: 'tag--muted',
  CANCELLED: 'tag--muted',
  EXPIRED: 'tag--muted',
}

const greeting = computed(() => {
  const hour = dayjs().hour()
  const word = hour < 11 ? '早上好' : hour < 18 ? '下午好' : '晚上好'
  return auth.isLoggedIn ? `${word}，${auth.nickname}` : `欢迎来到 ${APP_TITLE}`
})

async function loadFeaturedStores(): Promise<void> {
  const seq = ++featuredSeq
  storesLoading.value = true
  storesError.value = false
  try {
    const result = await listStores(
      { page: 1, size: FEATURED_STORE_SIZE, status: 'OPEN' },
      { silent: true },
    )
    if (seq !== featuredSeq || unmounted) return
    featuredStores.value = result.records.slice(0, FEATURED_STORE_SIZE)
  } catch {
    if (seq !== featuredSeq || unmounted) return
    featuredStores.value = []
    storesError.value = true
  } finally {
    if (seq === featuredSeq && !unmounted) {
      storesLoading.value = false
    }
  }
}

async function loadRecent(): Promise<void> {
  if (!auth.isLoggedIn) {
    recentList.value = []
    unavailable.value = false
    loading.value = false
    return
  }
  loading.value = true
  unavailable.value = false
  try {
    const [inUseResult, confirmedResult] = await Promise.all([
      pageMyBookings({ page: 1, size: RECENT_FETCH_SIZE, status: 'IN_USE' }, { silent: true }),
      pageMyBookings({ page: 1, size: RECENT_FETCH_SIZE, status: 'CONFIRMED' }, { silent: true }),
    ])
    const dedup = new Map<string, BookingVO>()
    for (const item of [...inUseResult.records, ...confirmedResult.records]) {
      if (item.bookingStatus === 'IN_USE' || item.bookingStatus === 'CONFIRMED') {
        dedup.set(item.bookingId, item)
      }
    }
    recentList.value = Array.from(dedup.values())
      .sort((a, b) => {
        if (a.bookingStatus !== b.bookingStatus) {
          return a.bookingStatus === 'IN_USE' ? -1 : 1
        }
        return dayjs(a.startTime).valueOf() - dayjs(b.startTime).valueOf()
      })
      .slice(0, RECENT_SHOW_LIMIT)
  } catch {
    recentList.value = []
    unavailable.value = true
  } finally {
    loading.value = false
  }
}

function storeAddressLine(s: StoreVO): string {
  const prefix = s.district ? `${s.city}${s.district} · ` : `${s.city} · `
  return `${prefix}${s.address}`
}

function onSearch(): void {
  const kw = searchKeyword.value.trim()
  if (kw) {
    void router.push({ path: '/stores', query: { keyword: kw } })
  } else {
    void router.push('/stores')
  }
}

function goStores(): void {
  void router.push('/stores')
}

function goStoreDetail(id: string): void {
  void router.push(`/stores/${id}`)
}

function onStoreKeyup(event: KeyboardEvent, id: string): void {
  if (event.key === 'Enter' || event.key === ' ') {
    event.preventDefault()
    goStoreDetail(id)
  }
}

function goAi(): void {
  void router.push('/ai-assistant')
}

function goOrders(): void {
  void router.push('/orders')
}

function goMineOrLogin(): void {
  if (auth.isLoggedIn) {
    void router.push('/mine')
  } else {
    void router.push({ path: '/login', query: { redirect: '/' } })
  }
}

function goLogin(): void {
  void router.push({ path: '/login', query: { redirect: '/' } })
}

function goBookingDetail(item: BookingVO): void {
  void router.push(`/bookings/${item.bookingId}`)
}

onMounted(() => {
  void loadFeaturedStores()
  void loadRecent()
})

onBeforeUnmount(() => {
  unmounted = true
  featuredSeq += 1
})
</script>

<template>
  <div class="ktv-page home-page">
    <header class="home-hero">
      <div class="home-brand">
        <span class="brand-mark" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></svg>
        </span>
        <span class="home-brand__name">{{ APP_TITLE }}</span>
        <button
          type="button"
          class="home-ava"
          aria-label="我的"
          @click="goMineOrLogin"
        >
          {{ auth.isLoggedIn ? auth.nickname.slice(0, 1) : '登' }}
        </button>
      </div>
      <p class="home-greet">{{ greeting }}</p>
      <h1 class="home-title">{{ heroTitle }}<span class="title-dot">.</span></h1>
      <form class="home-search" role="search" @submit.prevent="onSearch">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="11" cy="11" r="6.5" /><path d="m16 16 4.5 4.5" /></svg>
        <input
          v-model="searchKeyword"
          type="search"
          class="home-search__input"
          placeholder="搜索门店名称或地址"
          autocomplete="off"
          maxlength="50"
          aria-label="搜索门店名称或地址"
          @keydown.enter.prevent="onSearch"
        >
        <button type="submit" class="home-search__btn">搜索</button>
      </form>
    </header>

    <main class="home-body">
      <button
        type="button"
        class="ai-card"
        @click="goAi"
      >
        <span class="ai-card__ico" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="7.5" width="16" height="12" rx="3.5" /><path d="M12 4.2v3.3" /><circle cx="12" cy="3.4" r="1.1" /><path d="M2.4 12v3M21.6 12v3" /><circle cx="9" cy="12.6" r="0.8" fill="currentColor" /><circle cx="15" cy="12.6" r="0.8" fill="currentColor" /><path d="M9.5 16h5" /></svg>
        </span>
        <span class="ai-card__txt">
          <b>AI 智能预约助手</b>
          <em>说出门店、时间和人数，我来帮你查空档</em>
        </span>
        <span class="ai-card__go" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 6 6 6-6 6" /></svg>
        </span>
      </button>

      <section class="featured">
        <div class="home-sec">
          <h2>精选门店</h2>
          <button
            type="button"
            @click="goStores"
          >
            全部门店
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m9 6 6 6-6 6" /></svg>
          </button>
        </div>

        <div
          v-if="storesLoading"
          class="skel-card"
          aria-busy="true"
        >
          <div class="skel skel-line w40" />
          <div class="skel skel-line w80 tall" />
          <div class="skel skel-line w55" />
        </div>

        <div
          v-else-if="storesError"
          class="guide"
        >
          <b>门店加载失败</b>
          <p>可重试加载，或直接查看全部门店</p>
          <button
            type="button"
            class="k-btn k-btn--soft k-btn--sm"
            @click="loadFeaturedStores"
          >
            重试
          </button>
          <button
            type="button"
            class="k-btn k-btn--ghost k-btn--sm"
            @click="goStores"
          >
            查看全部门店
          </button>
        </div>

        <div
          v-else-if="!featuredStores.length"
          class="guide"
        >
          <b>暂无营业门店</b>
          <p>稍后再来看看，或前往门店列表查看</p>
          <button
            type="button"
            class="k-btn k-btn--primary k-btn--sm"
            @click="goStores"
          >
            查看全部门店
          </button>
        </div>

        <div
          v-else
          class="feat-list"
        >
          <article
            v-for="item in featuredStores"
            :key="item.id"
            class="feat-card"
            role="button"
            tabindex="0"
            @click="goStoreDetail(item.id)"
            @keyup="onStoreKeyup($event, item.id)"
          >
            <div class="feat-card__thumb">
              <img :src="storeThumb" alt="" class="feat-card__img">
            </div>
            <div class="feat-card__main">
              <div class="feat-card__name">
                <span class="feat-card__title">{{ item.name }}</span>
                <span class="tag tag--ok tag--dot">{{ item.status === 'OPEN' ? '营业中' : '已打烊' }}</span>
              </div>
              <p class="feat-card__addr">
                {{ storeAddressLine(item) }}
              </p>
              <p
                v-if="formatBusinessHours(item.openTime, item.closeTime)"
                class="feat-card__hours"
              >
                {{ formatBusinessHours(item.openTime, item.closeTime) }}
              </p>
            </div>
          </article>
        </div>
      </section>

      <section class="recent">
        <div class="home-sec">
          <h2>最近预约</h2>
          <button
            v-if="auth.isLoggedIn"
            type="button"
            @click="goOrders"
          >
            全部
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m9 6 6 6-6 6" /></svg>
          </button>
        </div>

        <div
          v-if="loading"
          class="skel-card"
          aria-busy="true"
        >
          <div class="skel skel-line w40" />
          <div class="skel skel-line w80 tall" />
          <div class="skel skel-line w55" />
        </div>

        <div v-else-if="recentList.length" class="recent-list">
          <article
            v-for="item in recentList"
            :key="item.bookingId"
            class="recent-card"
            role="button"
            tabindex="0"
            @click="goBookingDetail(item)"
            @keyup.enter="goBookingDetail(item)"
          >
            <div class="recent-card__top">
              <span class="tag" :class="STATUS_TAG[item.bookingStatus]">{{ STATUS_TEXT[item.bookingStatus] }}</span>
              <span class="recent-card__date">{{ dayjs(item.startTime).format('MM-DD HH:mm') }}</span>
            </div>
            <div class="recent-card__name">{{ item.storeName }}</div>
            <div class="recent-card__meta">{{ item.roomName }} · {{ item.setMealName }} · {{ formatAmount(item.packagePrice) }}</div>
            <div class="recent-card__foot">
              <span v-if="item.orderNo">订单号 {{ item.orderNo }}</span>
              <span class="go">查看详情 ›</span>
            </div>
          </article>
        </div>

        <div
          v-else-if="!auth.isLoggedIn"
          class="guide"
        >
          <span class="guide__ico" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><rect x="3.5" y="5" width="17" height="15.5" rx="2.5" /><path d="M8 3v4M16 3v4M3.5 10.5h17" /></svg>
          </span>
          <b>登录后查看预约</b>
          <p>登录即可同步你的预约与支付状态</p>
          <button
            type="button"
            class="k-btn k-btn--primary k-btn--sm"
            @click="goLogin"
          >
            去登录
          </button>
        </div>

        <div
          v-else-if="unavailable"
          class="guide"
        >
          <span class="guide__ico" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M12 7v6M12 17v.01" /><circle cx="12" cy="12" r="9" /></svg>
          </span>
          <b>预约记录暂时取不到</b>
          <p>可重试加载，或直接前往门店下单</p>
          <button
            type="button"
            class="k-btn k-btn--soft k-btn--sm"
            @click="loadRecent"
          >
            重试
          </button>
          <button
            type="button"
            class="k-btn k-btn--ghost k-btn--sm"
            @click="goStores"
          >
            去选门店
          </button>
        </div>

        <div
          v-else
          class="guide"
        >
          <span class="guide__ico" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><rect x="3.5" y="5" width="17" height="15.5" rx="2.5" /><path d="M8 3v4M16 3v4M3.5 10.5h17" /></svg>
          </span>
          <b>暂无待使用或进行中的预约</b>
          <p>去门店挑一间包厢，选个时间就能订</p>
          <button
            type="button"
            class="k-btn k-btn--primary k-btn--sm"
            @click="goStores"
          >
            去选门店
          </button>
        </div>
      </section>
    </main>
  </div>
</template>

<style scoped>
.home-page {
  padding-bottom: 20px;
}

.home-hero {
  position: relative;
  padding: calc(14px + env(safe-area-inset-top)) 16px 4px;
  background: var(--bg);
  color: var(--t1);
  box-sizing: border-box;
}

.home-brand {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0.2px;
  color: var(--t1);
}

.brand-mark {
  width: 26px;
  height: 26px;
  border-radius: 8px;
  background: var(--primary);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  flex: 0 0 26px;
}

.brand-mark svg {
  width: 15px;
  height: 15px;
}

.home-brand__name {
  min-width: 0;
}

.home-ava {
  margin-left: auto;
  width: 38px;
  height: 38px;
  border-radius: 50%;
  border: 0;
  background: var(--ink);
  color: #fff;
  font-size: 14px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  flex: 0 0 38px;
}

.home-greet {
  margin: 18px 0 0;
  font-size: 14px;
  color: var(--t2);
  max-width: 85%;
  word-break: break-word;
}

.home-title {
  margin: 6px 0 0;
  font-size: 28px;
  font-weight: 800;
  letter-spacing: 1px;
  line-height: 38px;
  min-height: 38px;
  white-space: nowrap;
  color: var(--t1);
}

.title-dot {
  color: var(--accent);
}

.home-search {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  height: 52px;
  margin-top: 16px;
  padding: 0 4px 0 14px;
  border-radius: 16px;
  border: 1px solid var(--line);
  background: #fff;
  color: var(--t3);
  font-size: 14px;
  text-align: left;
  box-sizing: border-box;
}

.home-search svg {
  width: 17px;
  height: 17px;
  flex: 0 0 17px;
}

.home-search__input {
  flex: 1 1 auto;
  min-width: 0;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--t1);
  font-size: 14px;
  font-family: inherit;
  line-height: 20px;
}

.home-search__input::placeholder {
  color: var(--t4);
}

.home-search__input::-webkit-search-cancel-button {
  -webkit-appearance: none;
}

.home-search__btn {
  border: 0;
  font-family: inherit;
  cursor: pointer;
  margin-left: auto;
  height: 44px;
  padding: 0 14px;
  border-radius: 12px;
  background: var(--primary);
  color: #fff;
  font-size: 14px;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  flex: 0 0 auto;
}

.home-body {
  padding: 12px 16px 8px;
}

.ai-card {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  border-radius: 20px;
  border: 1px solid var(--line);
  background: #fff;
  text-align: left;
  font-family: inherit;
}

.ai-card__ico {
  width: 46px;
  height: 46px;
  flex: 0 0 46px;
  border-radius: 15px;
  background: var(--ink);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
}

.ai-card__ico svg {
  width: 22px;
  height: 22px;
}

.ai-card__txt {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.ai-card__txt b {
  font-size: 16px;
  font-weight: 800;
  color: var(--t1);
}

.ai-card__txt em {
  font-style: normal;
  font-size: 12px;
  color: var(--t3);
  line-height: 1.45;
}

.ai-card__go {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: var(--primary-soft);
  color: var(--primary);
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 34px;
}

.ai-card__go svg {
  width: 16px;
  height: 16px;
}

.home-sec {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 16px 2px 10px;
}

.home-sec h2 {
  margin: 0;
  font-size: 17px;
  font-weight: 800;
  color: var(--t1);
}

.home-sec button {
  border: 0;
  background: transparent;
  font-size: 13px;
  color: var(--t3);
  display: inline-flex;
  align-items: center;
  gap: 2px;
  min-height: 44px;
  padding: 0 0 0 10px;
}

.home-sec button svg {
  width: 14px;
  height: 14px;
}

.feat-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.feat-card {
  display: flex;
  align-items: center;
  gap: 12px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 18px;
  padding: 12px;
  cursor: pointer;
  box-sizing: border-box;
}

.feat-card__thumb {
  width: 64px;
  height: 64px;
  flex: 0 0 64px;
  border-radius: 13px;
  overflow: hidden;
  background: #E6E9FA;
}

.feat-card__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.feat-card__main {
  flex: 1 1 auto;
  min-width: 0;
}

.feat-card__name {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  line-height: 1.3;
}

.feat-card__title {
  font-size: 15px;
  font-weight: 700;
  color: var(--t1);
  word-break: break-word;
}

.feat-card__addr {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.45;
  color: var(--t2);
  word-break: break-word;
}

.feat-card__hours {
  margin: 3px 0 0;
  font-family: var(--num);
  font-size: 12px;
  font-weight: 600;
  color: var(--t3);
}

.recent-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.recent-card {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 20px;
  padding: 16px;
  cursor: pointer;
}

.recent-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.recent-card__date {
  font-family: var(--num);
  font-size: 14px;
  font-weight: 600;
  color: var(--t2);
}

.recent-card__name {
  margin-top: 10px;
  font-size: 17px;
  font-weight: 800;
  color: var(--t1);
  word-break: break-word;
}

.recent-card__meta {
  margin-top: 3px;
  font-size: 12px;
  color: var(--t3);
}

.recent-card__foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--line-2);
  font-size: 12px;
  color: var(--t3);
  font-variant-numeric: tabular-nums;
}

.recent-card__foot .go {
  margin-left: auto;
  color: var(--primary);
  font-weight: 700;
  font-size: 13px;
  flex: 0 0 auto;
}

.skel-card {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 20px;
  padding: 16px;
}

.skel-line {
  height: 11px;
}

.skel-line.w40 { width: 40%; height: 14px; }
.skel-line.w80 { width: 80%; }
.skel-line.w55 { width: 55%; margin-top: 12px; }
.skel-line.tall { margin-top: 12px; }

.guide .k-btn + .k-btn {
  margin-left: 8px;
}
</style>
