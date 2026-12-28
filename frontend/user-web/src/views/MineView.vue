<script setup lang="ts">
import { computed, onActivated, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import PlaceholderEntry from '@/components/PlaceholderEntry.vue'
import { getBookingStatusCounts } from '@/api/booking'
import { useAuthStore } from '@/stores/auth'
import { maskPhone } from '@/utils/auth'
import type { BookingStatusCountVO } from '@/types/booking'

/**
 * 我的（原型 06 + §4.6）
 * - 版式照原型：头部 → 余额条 → 我的预定四宫格 → 邀请/社群 → 常用功能
 * - 无数据（余额/积分/券/成长值）一律显示「—」或灰条，不编数字
 * - phase 1 未实现项统一 PlaceholderEntry（灰显 + 「暂未开放」）
 */
const router = useRouter()
const auth = useAuthStore()

const phoneMasked = computed(() => (auth.phone ? maskPhone(auth.phone) : ''))

type CountKey = 'confirmed' | 'inUse' | 'completed' | 'cancelled'

const orderTabs: {
  key: string
  label: string
  icon: string
  tone: string
  countKey: CountKey
}[] = [
  { key: 'CONFIRMED', label: '待使用', icon: 'clock-o', tone: 'green', countKey: 'confirmed' },
  { key: 'IN_USE', label: '使用中', icon: 'play-circle-o', tone: 'blue', countKey: 'inUse' },
  { key: 'COMPLETED', label: '已完成', icon: 'passed', tone: 'mint', countKey: 'completed' },
  { key: 'CANCELLED', label: '已取消', icon: 'close', tone: 'grey', countKey: 'cancelled' },
]

const functions: { label: string; icon: string; tone: string }[] = [
  { label: '存取酒', icon: 'bag-o', tone: 'gold' },
  { label: '自助售货机', icon: 'shop-o', tone: 'orange' },
  { label: '智能售货柜', icon: 'apps-o', tone: 'green' },
  { label: '联系客服', icon: 'service-o', tone: 'blue' },
  { label: '分享好友', icon: 'share-o', tone: 'mint' },
  { label: '平台资质', icon: 'certificate', tone: 'grey' },
]

const counts = ref<BookingStatusCountVO | null>(null)
let loadedOnce = false

function countText(key: CountKey): string {
  if (!auth.isLoggedIn || !counts.value) {
    return '—'
  }
  const value =
    key === 'cancelled'
      ? counts.value.cancelled + counts.value.expired
      : counts.value[key]
  return value > 99 ? '99+' : String(value)
}

async function loadCounts(): Promise<void> {
  if (!auth.isLoggedIn) {
    counts.value = null
    return
  }
  try {
    counts.value = await getBookingStatusCounts()
    loadedOnce = true
  } catch {
    // 失败 / 401 保持「—」，不阻塞页面；接口已按 silent 请求
    counts.value = null
  }
}

onMounted(() => {
  void loadCounts()
})

// keep-alive 场景下每次回到「我的」重新拉取；首次激活由 onMounted 负责
onActivated(() => {
  if (loadedOnce) {
    void loadCounts()
  }
})

function later(): void {
  showToast('暂未开放')
}

function goOrders(status?: string): void {
  void router.push({ path: '/orders', query: status ? { status } : {} })
}

function goProfile(): void {
  void router.push('/mine/profile')
}

function goLogin(): void {
  void router.push({ path: '/login', query: { redirect: '/mine' } })
}

async function signOut(): Promise<void> {
  try {
    await showConfirmDialog({ title: '退出登录', message: '确定退出当前账号？' })
  } catch {
    return
  }
  auth.signOut()
  void router.replace('/')
}
</script>

<template>
  <div class="ktv-page mine">
    <header class="profile">
      <div class="profile__avatar">
        {{ auth.isLoggedIn ? auth.nickname.slice(0, 1) : '访' }}
      </div>

      <div class="profile__info">
        <div class="profile__row">
          <span class="profile__name">{{ auth.isLoggedIn ? auth.nickname : '未登录' }}</span>
          <span class="profile__level">成长值暂未开放</span>
        </div>
        <p class="profile__phone">
          {{ auth.isLoggedIn ? phoneMasked : '登录后可查看预约与订单' }}
        </p>
      </div>

      <div class="profile__actions">
        <PlaceholderEntry
          label="客服"
          icon="service-o"
          shape="icon"
        />
        <button
          type="button"
          class="profile__setting"
          @click="auth.isLoggedIn ? goProfile() : goLogin()"
        >
          <van-icon name="setting-o" />
          <span>设置</span>
        </button>
      </div>
    </header>

    <section
      v-if="!auth.isLoggedIn"
      class="login-tip"
    >
      <span>登录后查看预约与订单</span>
      <button
        type="button"
        class="login-tip__btn"
        @click="goLogin"
      >
        去登录
      </button>
    </section>

    <!-- 余额条：无数据不编数字 -->
    <section class="balance">
      <div class="balance__main">
        <span class="balance__label">账户余额</span>
        <span class="balance__value">—</span>
      </div>
      <PlaceholderEntry
        label="立即充值"
        shape="row"
        class="balance__cta"
      />
    </section>

    <section class="stats">
      <div
        v-for="item in ['积分', '优惠券', '团购券', '作品']"
        :key="item"
        class="stats__item"
      >
        <span class="stats__value">—</span>
        <span class="stats__label">{{ item }}</span>
      </div>
    </section>

    <section class="card">
      <div class="card__head">
        <h2 class="card__title">
          我的预定
        </h2>
        <button
          type="button"
          class="card__more"
          @click="goOrders()"
        >
          全部 <van-icon name="arrow" />
        </button>
      </div>
      <div class="orders-grid">
        <button
          v-for="tab in orderTabs"
          :key="tab.key"
          type="button"
          class="orders-grid__item"
          @click="goOrders(tab.key)"
        >
          <span class="orders-grid__icon" :class="`orders-grid__icon--${tab.tone}`" >
            <van-icon :name="tab.icon" />
          </span>
          <span class="orders-grid__label">{{ tab.label }}</span>
          <span class="orders-grid__count">{{ countText(tab.countKey) }}</span>
        </button>
      </div>
    </section>

    <section class="promos">
      <button
        type="button"
        class="promo"
        @click="later"
      >
        <span class="promo__figure promo__figure--green"><van-icon name="gift-o" /></span>
        <span class="promo__title">邀请有礼</span>
        <span class="promo__sub">邀请福利一起领</span>
      </button>
      <button
        type="button"
        class="promo"
        @click="later"
      >
        <span class="promo__figure promo__figure--orange"><van-icon name="friends-o" /></span>
        <span class="promo__title">社群福利</span>
        <span class="promo__sub">优惠领不停</span>
      </button>
    </section>

    <section class="card">
      <h2 class="card__title">
        常用功能
      </h2>
      <div class="functions">
        <button
          v-for="item in functions"
          :key="item.label"
          type="button"
          class="functions__item"
          @click="later"
        >
          <span class="functions__icon" :class="`functions__icon--${item.tone}`" >
            <van-icon :name="item.icon" />
          </span>
          <span class="functions__label">{{ item.label }}</span>
        </button>
      </div>
    </section>

    <div
      v-if="auth.isLoggedIn"
      class="sign-out"
    >
      <button
        type="button"
        @click="signOut"
      >
        退出登录
      </button>
    </div>
  </div>
</template>

<style scoped>
.mine {
  padding: 0 16px 24px;
  background: var(--page-bg);
}

.profile {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  margin: 0 -16px;
  padding: calc(20px + env(safe-area-inset-top)) 16px 44px;
  background: linear-gradient(150deg, var(--brand-green) 0%, var(--brand-green) 60%, var(--brand-green) 100%);
}

.profile__avatar {
  width: 56px;
  height: 56px;
  flex: 0 0 56px;
  border-radius: 50%;
  background: linear-gradient(150deg, #2f7a2c 0%, var(--brand-green) 100%);
  color: #fff;
  font-size: 22px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.profile__info {
  flex: 1 1 0;
  min-width: 0;
}

.profile__row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.profile__name {
  font-size: 18px;
  font-weight: 600;
  color: #ffffff;
}

.profile__level {
  padding: 2px 8px;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.24);
  color: #ffffff;
  font-size: 10px;
}

.profile__phone {
  margin: 4px 0 0;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.85);
}

.profile__actions {
  display: flex;
  gap: 6px;
}

.profile__setting {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  width: 48px;
  padding: 6px 0;
  border: none;
  background: transparent;
  color: #ffffff;
  font-size: 11px;
}

.profile__setting :deep(.van-icon) {
  font-size: 20px;
}

.login-tip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 12px;
  padding: 12px 16px;
  border-radius: 12px;
  background: #fff;
  font-size: 13px;
  color: #6b7280;
}

.login-tip__btn {
  padding: 6px 16px;
  border: none;
  border-radius: 999px;
  background: var(--brand-green-deep);
  color: #fff;
  font-size: 13px;
}

.balance {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: -28px;
  padding: 14px 16px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.balance__main {
  flex: 1 1 0;
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.balance__label {
  font-size: 14px;
  color: var(--text-main);
}

.balance__value {
  font-size: 20px;
  font-weight: 700;
  color: var(--text-main);
}

.balance__cta {
  flex: 0 0 auto;
  width: auto;
  padding: 8px 16px;
  border-radius: 999px;
  font-size: 13px;
}

.balance__cta :deep(.ph__text) {
  align-items: center;
}

.stats {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  margin-top: 10px;
  padding: 14px 0;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.stats__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.stats__value {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-main);
}

.stats__label {
  font-size: 11px;
  color: #8a8f99;
}

.card {
  margin-top: 12px;
  padding: 16px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card__title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--text-main);
}

.card__more {
  padding: 0;
  border: none;
  background: transparent;
  color: #8a8f99;
  font-size: 12px;
}

.orders-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
  margin-top: 14px;
}

.orders-grid__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 8px 0;
  border: none;
  background: transparent;
}


.orders-grid__icon {
  width: 38px;
  height: 38px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 19px;
}

.orders-grid__icon--green { background: var(--brand-green-soft); color: var(--brand-green); }
.orders-grid__icon--blue { background: #e6f3ff; color: #2f8fe0; }
.orders-grid__icon--mint { background: #e6f8f2; color: #23a889; }
.orders-grid__icon--grey { background: #f2f3f5; color: #9aa1a9; }

.promo {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 3px;
  padding: 12px;
  border: none;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  text-align: left;
  opacity: 0.72;
}

.promo__figure {
  width: 40px;
  height: 40px;
  margin-bottom: 6px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
}

.promo__figure--green { background: var(--brand-green-soft); color: var(--brand-green); }
.promo__figure--orange { background: var(--price-orange-soft); color: #ef8b2c; }

.promo__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-main);
}

.promo__sub {
  font-size: 10px;
  color: #8a8f99;
}

.functions {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px 4px;
  margin-top: 12px;
}

.functions__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
  border: none;
  background: transparent;
  opacity: 0.85;
}

.functions__icon {
  width: 38px;
  height: 38px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 19px;
}

.functions__icon--gold { background: var(--price-orange-soft); color: #e0a11a; }
.functions__icon--orange { background: var(--price-orange-soft); color: #ef8b2c; }
.functions__icon--green { background: var(--brand-green-soft); color: var(--brand-green); }
.functions__icon--blue { background: #e6f3ff; color: #2f8fe0; }
.functions__icon--mint { background: #e6f8f2; color: #23a889; }
.functions__icon--grey { background: #f2f3f5; color: #9aa1a9; }

.functions__label {
  font-size: 11px;
  color: #6b7280;
}

.orders-grid__icon {
  font-size: 22px;
  color: #4b5563;
}

.orders-grid__label {
  font-size: 12px;
  color: #4b5563;
}

.orders-grid__count {
  font-size: 11px;
  color: #b0b5bd;
}

.promos {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  margin-top: 12px;
}

.promos :deep(.ph--card) {
  min-height: 84px;
  align-items: flex-start;
  padding: 14px;
  text-align: left;
}

.promos :deep(.ph__text) {
  align-items: flex-start;
}

.functions {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 4px;
  margin-top: 12px;
}

.sign-out {
  margin-top: 20px;
  text-align: center;
}

.sign-out button {
  padding: 10px 24px;
  border: 1px solid #eceff1;
  border-radius: 999px;
  background: #fff;
  color: #6b7280;
  font-size: 14px;
}
</style>
