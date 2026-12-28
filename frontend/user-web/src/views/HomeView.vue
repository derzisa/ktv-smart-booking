<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { pageMyBookings } from '@/api/booking'
import { useAuthStore } from '@/stores/auth'
import { maskPhone } from '@/utils/auth'
import { formatDateTime } from '@/utils/format'
import type { BookingStatus, BookingVO } from '@/types/booking'

/**
 * 首页（原型 01，1:1 复刻）
 * - 装饰性文案（模块名、标签、按钮名）静态展示
 * - 业务数值（余额/优惠券/成长值）无接口 → 一律「—」，不编数字
 * - 未实现项：灰显 + 点击 toast「暂未开放」，不跳死链
 */
const router = useRouter()
const auth = useAuthStore()

const latest = ref<BookingVO | null>(null)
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

const STATUS_TYPE: Record<BookingStatus, 'success' | 'warning' | 'default' | 'primary'> = {
  PENDING_PAYMENT: 'warning',
  CONFIRMED: 'success',
  IN_USE: 'primary',
  COMPLETED: 'default',
  CANCELLED: 'default',
  EXPIRED: 'default',
}

const phoneMasked = computed(() => (auth.phone ? maskPhone(auth.phone) : ''))
const showGuide = computed(() => !loading.value && latest.value === null)

const quickEntries = [
  { label: '会员充值', icon: 'gold-coin-o', tone: 'gold' },
  { label: '积分商城', icon: 'gift-o', tone: 'orange' },
  { label: '自助验券', icon: 'coupon-o', tone: 'green' },
  { label: '联系客服', icon: 'service-o', tone: 'blue' },
]

async function loadLatest(): Promise<void> {
  if (!auth.isLoggedIn) {
    latest.value = null
    unavailable.value = false
    return
  }
  loading.value = true
  unavailable.value = false
  try {
    const result = await pageMyBookings({ page: 1, size: 1 }, { silent: true })
    latest.value = result.records[0] ?? null
  } catch {
    latest.value = null
    unavailable.value = true
  } finally {
    loading.value = false
  }
}

function goStores(): void {
  void router.push('/stores')
}

function goLogin(): void {
  void router.push({ path: '/login', query: { redirect: '/' } })
}

function goBookingDetail(): void {
  if (latest.value) {
    void router.push(`/bookings/${latest.value.bookingId}`)
  }
}

function later(): void {
  showToast('暂未开放')
}

onMounted(() => {
  void loadLatest()
})
</script>

<template>
  <div class="ktv-page home">
    <!-- Banner：16:7，渐变底 + 右侧音符装饰 -->
    <header class="hero">
      <div class="hero__text">
        <p class="hero__eyebrow">
          KTV 智能预约
        </p>
        <h1 class="hero__title">
          想唱就唱
        </h1>
        <p class="hero__sub">
          在线选门店 · 选包厢 · 任意时段
        </p>
      </div>
      <span class="hero__deco"><van-icon name="music-o" /></span>
      <span class="hero__disc" />
    </header>

    <!-- 用户卡：左信息 + 右侧两列数值 + 底部成长值 -->
    <section class="account">
      <div class="account__top">
        <div class="account__avatar">
          {{ auth.isLoggedIn ? auth.nickname.slice(0, 1) : '访' }}
        </div>
        <div class="account__info">
          <div class="account__name-row">
            <span class="account__name">{{ auth.isLoggedIn ? auth.nickname : '未登录' }}</span>
            <span class="account__level">LV—</span>
          </div>
          <p class="account__phone">
            {{ auth.isLoggedIn ? phoneMasked : '登录后可查预约、下单支付' }}
          </p>
        </div>
        <button
          v-if="!auth.isLoggedIn"
          type="button"
          class="account__login"
          @click="goLogin"
        >
          去登录
        </button>
        <div
          v-else
          class="account__numbers"
        >
          <div class="account__num">
            <span class="account__num-value">¥—</span>
            <span class="account__num-label">账户余额</span>
          </div>
          <div class="account__num">
            <span class="account__num-value">—</span>
            <span class="account__num-label">优惠券</span>
          </div>
        </div>
      </div>

      <div class="account__growth">
        <span class="account__growth-bar" />
        <span class="account__growth-text">成长值 —/—</span>
      </div>
    </section>

    <!-- 模块宫格：左大 + 右两小 + 下方一块 -->
    <section class="modules">
      <button
        type="button"
        class="module-ai"
        @click="goStores"
      >
        <span class="module-ai__badge">AI 智慧 KTV</span>
        <span class="module-ai__figure"><van-icon name="music-o" /></span>
        <span class="module-ai__foot">
          <span class="module-ai__sub">马上开唱</span>
          <span class="module-ai__go">GO</span>
        </span>
      </button>

      <div class="module-col">
        <button
          type="button"
          class="module-sm"
          @click="later"
        >
          <span class="module-sm__title">棋牌台球</span>
          <span class="module-sm__sub">不止 KTV</span>
          <span class="module-sm__icon"><van-icon name="apps-o" /></span>
        </button>
        <button
          type="button"
          class="module-sm"
          @click="later"
        >
          <span class="module-sm__title">社群福利</span>
          <span class="module-sm__sub">优惠领不停</span>
          <span class="module-sm__icon"><van-icon name="gift-o" /></span>
        </button>
      </div>

      <button
        type="button"
        class="module-wide"
        @click="later"
      >
        <span class="module-wide__title">酒水超市</span>
        <span class="module-wide__sub">好酒好滋味</span>
        <span class="module-wide__icon"><van-icon name="shop-o" /></span>
      </button>
    </section>

    <!-- 四个彩色圆底图标入口 -->
    <section class="quick">
      <button
        v-for="item in quickEntries"
        :key="item.label"
        type="button"
        class="quick__item"
        @click="later"
      >
        <span
          class="quick__icon"
          :class="`quick__icon--${item.tone}`"
        >
          <van-icon :name="item.icon" />
        </span>
        <span class="quick__label">{{ item.label }}</span>
      </button>
    </section>

    <!-- 最近预约（真实数据） -->
    <section class="recent">
      <div class="recent__head">
        <h2 class="recent__title">
          最近预约
        </h2>
        <button
          v-if="latest"
          type="button"
          class="recent__more"
          @click="goBookingDetail"
        >
          查看详情
        </button>
      </div>

      <div
        v-if="loading"
        class="panel"
      >
        <van-skeleton
          title
          :row="2"
        />
      </div>

      <div
        v-else-if="latest"
        class="panel panel--booking"
        role="button"
        @click="goBookingDetail"
      >
        <div class="panel__row">
          <span class="panel__store">{{ latest.storeName }}</span>
          <van-tag :type="STATUS_TYPE[latest.bookingStatus]">
            {{ STATUS_TEXT[latest.bookingStatus] }}
          </van-tag>
        </div>
        <p class="panel__room">
          {{ latest.roomName }} · {{ latest.setMealName }}
        </p>
        <p class="panel__time">
          {{ formatDateTime(latest.startTime) }} 起
        </p>
      </div>

      <div
        v-else-if="showGuide"
        class="panel panel--guide"
      >
        <span class="panel__guide-icon">
          <van-icon
            name="music-o"
            size="26"
          />
        </span>
        <p class="panel__guide-title">
          还没有预约，去选个门店
        </p>
        <p class="panel__guide-sub">
          {{ unavailable ? '预约记录暂时取不到，选门店后可正常下单' : '挑一间包厢，随时开唱' }}
        </p>
        <button
          type="button"
          class="panel__cta"
          @click="goStores"
        >
          去选门店
        </button>
      </div>
    </section>

    <!-- 邀请卡 -->
    <section class="invite">
      <span class="invite__figure"><van-icon name="gift-o" /></span>
      <div class="invite__text">
        <p class="invite__title">
          邀请好友得大额无门槛券
        </p>
        <p class="invite__sub">
          邀请新用户下单，无门槛券直接到手
        </p>
      </div>
      <button
        type="button"
        class="invite__btn"
        @click="later"
      >
        去邀请
      </button>
    </section>

    <!-- 品牌活动 -->
    <section class="activity">
      <div class="activity__head">
        <h2 class="activity__title">
          品牌活动
        </h2>
        <span class="activity__more">更多 <van-icon name="arrow" /></span>
      </div>
      <div class="activity__banner">
        <span class="activity__banner-text">四方朋友 · 联名活动</span>
      </div>
    </section>
  </div>
</template>

<style scoped>
.home {
  padding: 0 12px 24px;
  background: var(--page-bg);
}

/* Banner 16:7 */
.hero {
  position: relative;
  overflow: hidden;
  margin: 0 -12px;
  padding: 16px;
  aspect-ratio: 16 / 7;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  background: linear-gradient(135deg, var(--brand-green) 0%, var(--brand-green) 55%, var(--brand-green) 100%);
  color: #fff;
}

.hero__eyebrow {
  margin: 0;
  font-size: 11px;
  opacity: 0.85;
}

.hero__title {
  margin: 6px 0 2px;
  font-size: 24px;
  font-weight: 700;
  letter-spacing: 1px;
}

.hero__sub {
  margin: 0;
  font-size: 11px;
  opacity: 0.9;
}

.hero__deco {
  position: absolute;
  right: 18px;
  top: 14px;
  font-size: 40px;
  color: rgba(255, 255, 255, 0.85);
}

.hero__disc {
  position: absolute;
  right: -20px;
  bottom: -28px;
  width: 96px;
  height: 96px;
  border-radius: 50%;
  border: 8px solid rgba(255, 255, 255, 0.18);
}

/* 用户卡 */
.account {
  position: relative;
  margin-top: -14px;
  padding: 12px 14px;
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.account__top {
  display: flex;
  align-items: center;
  gap: 10px;
}

.account__avatar {
  width: 40px;
  height: 40px;
  flex: 0 0 40px;
  border-radius: 50%;
  background: var(--brand-green-soft);
  color: #2f7a2c;
  font-size: 16px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.account__info {
  flex: 1 1 0;
  min-width: 0;
}

.account__name-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.account__name {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-main);
}

.account__level {
  padding: 1px 6px;
  border-radius: 4px;
  background: #f2f3f5;
  color: #b0b5bd;
  font-size: 10px;
}

.account__phone {
  margin: 2px 0 0;
  font-size: 11px;
  color: #8a8f99;
}

.account__login {
  padding: 5px 12px;
  border: 1px solid var(--brand-green-deep);
  border-radius: 999px;
  background: #fff;
  color: var(--brand-green-deep);
  font-size: 12px;
}

.account__numbers {
  display: flex;
  gap: 16px;
}

.account__num {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 1px;
}

.account__num-value {
  font-size: 14px;
  font-weight: 700;
  color: var(--text-main);
}

.account__num-label {
  font-size: 10px;
  color: #8a8f99;
}

.account__growth {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}

.account__growth-bar {
  flex: 1 1 0;
  height: 4px;
  border-radius: 2px;
  background: #eceff1;
}

.account__growth-text {
  flex: 0 0 auto;
  font-size: 10px;
  color: #b0b5bd;
}

/* 模块宫格 */
.modules {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  margin-top: 12px;
}

.module-ai {
  grid-row: span 2;
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 12px;
  border: none;
  border-radius: 14px;
  background: linear-gradient(150deg, var(--brand-green-soft) 0%, var(--brand-green-soft) 100%);
  text-align: left;
  overflow: hidden;
}

.module-ai__badge {
  font-size: 13px;
  font-weight: 700;
  color: #1f5314;
}

.module-ai__figure {
  align-self: center;
  font-size: 46px;
  color: rgba(47, 122, 44, 0.35);
}

.module-ai__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.module-ai__sub {
  font-size: 12px;
  color: #3f8f3f;
}

.module-ai__go {
  padding: 4px 12px;
  border-radius: 999px;
  background: var(--brand-green-deep);
  color: #fff;
  font-size: 12px;
  font-weight: 700;
}

.module-col {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.module-sm {
  position: relative;
  flex: 1 1 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 10px;
  border: none;
  border-radius: 14px;
  background: #fafbfa;
  text-align: left;
  opacity: 0.55;
}

.module-sm__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-main);
}

.module-sm__sub {
  font-size: 10px;
  color: #8a8f99;
}

.module-sm__icon {
  position: absolute;
  right: 8px;
  bottom: 8px;
  font-size: 22px;
  color: #b8d8a8;
}

.module-wide {
  grid-column: span 2;
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px;
  border: none;
  border-radius: 14px;
  background: #fafbfa;
  text-align: left;
  opacity: 0.55;
}

.module-wide__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-main);
}

.module-wide__sub {
  font-size: 10px;
  color: #8a8f99;
}

.module-wide__icon {
  margin-left: auto;
  font-size: 22px;
  color: #b8d8a8;
}

/* 四个彩色圆底入口 */
.quick {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 4px;
  margin-top: 12px;
  padding: 14px 6px;
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.quick__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  border: none;
  background: transparent;
}

.quick__icon {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.quick__icon--gold {
  background: var(--price-orange-soft);
  color: #e0a11a;
}

.quick__icon--orange {
  background: var(--price-orange-soft);
  color: #ef8b2c;
}

.quick__icon--green {
  background: var(--brand-green-soft);
  color: var(--brand-green);
}

.quick__icon--blue {
  background: #e6f3ff;
  color: #2f8fe0;
}

.quick__label {
  font-size: 11px;
  color: #6b7280;
}

/* 最近预约 */
.recent {
  margin-top: 16px;
}

.recent__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 10px;
}

.recent__title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--text-main);
}

.recent__more {
  padding: 0;
  border: none;
  background: transparent;
  color: #8a8f99;
  font-size: 11px;
}

.panel {
  padding: 14px;
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.panel--booking {
  cursor: pointer;
}

.panel__row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.panel__store {
  flex: 1 1 0;
  min-width: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--text-main);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.panel__room {
  margin: 6px 0 0;
  font-size: 13px;
  color: #4b5563;
}

.panel__time {
  margin: 3px 0 0;
  font-size: 11px;
  color: #8a8f99;
}

.panel--guide {
  padding: 24px 14px 20px;
  text-align: center;
}

.panel__guide-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 48px;
  height: 48px;
  margin-bottom: 12px;
  border-radius: 50%;
  background: var(--brand-green-soft);
  color: #2f7a2c;
  font-size: 22px;
}

.panel__guide-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-main);
}

.panel__guide-sub {
  margin: 5px 0 0;
  font-size: 11px;
  color: #8a8f99;
}

.panel__cta {
  margin-top: 12px;
  min-height: 36px;
  padding: 0 22px;
  border: none;
  border-radius: 999px;
  background: var(--brand-green-deep);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

/* 邀请卡 */
.invite {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 12px;
  padding: 12px 14px;
  border-radius: 14px;
  background: linear-gradient(100deg, var(--brand-green-soft) 0%, #ffffff 70%);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  opacity: 0.72;
}

.invite__figure {
  width: 44px;
  height: 44px;
  flex: 0 0 44px;
  border-radius: 12px;
  background: var(--brand-green-soft);
  color: var(--brand-green);
  font-size: 22px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.invite__text {
  flex: 1 1 0;
  min-width: 0;
}

.invite__title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-main);
}

.invite__sub {
  margin: 2px 0 0;
  font-size: 10px;
  color: #8a8f99;
}

.invite__btn {
  flex: 0 0 auto;
  padding: 5px 12px;
  border: 1px solid #a8ef86;
  border-radius: 999px;
  background: #fff;
  color: #3f8f3f;
  font-size: 12px;
}

/* 品牌活动 */
.activity {
  margin-top: 16px;
}

.activity__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 8px;
}

.activity__title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--text-main);
}

.activity__more {
  font-size: 11px;
  color: #8a8f99;
}

.activity__banner {
  height: 88px;
  border-radius: 12px;
  background: linear-gradient(120deg, #d9f2c8 0%, #a8ef86 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  opacity: 0.72;
}

.activity__banner-text {
  font-size: 13px;
  font-weight: 600;
  color: #2f7a2c;
}
</style>
