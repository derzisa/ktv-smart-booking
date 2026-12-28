<script setup lang="ts">
import { computed, onActivated, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog } from 'vant'
import { getBookingStatusCounts } from '@/api/booking'
import { useAuthStore } from '@/stores/auth'
import { maskPhone } from '@/utils/auth'
import type { BookingStatusCountVO } from '@/types/booking'

/**
 * 我的（Night Signal）：浅色身份卡 + 预约四宫格真实计数 + 个人信息/AI 入口 + 退出登录
 * 删除余额/积分/优惠券/邀请/存取酒/售货机/客服/分享/资质等占位模块
 */
const router = useRouter()
const auth = useAuthStore()

const phoneMasked = computed(() => (auth.phone ? maskPhone(auth.phone) : ''))

type CountKey = 'confirmed' | 'inUse' | 'completed' | 'cancelled'

const orderTabs: {
  key: string
  label: string
  icon: string
  countKey: CountKey
}[] = [
  { key: 'CONFIRMED', label: '待使用', icon: 'clock-o', countKey: 'confirmed' },
  { key: 'IN_USE', label: '使用中', icon: 'play-circle-o', countKey: 'inUse' },
  { key: 'COMPLETED', label: '已完成', icon: 'passed', countKey: 'completed' },
  { key: 'CANCELLED', label: '已取消', icon: 'close', countKey: 'cancelled' },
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

function isZeroCount(key: CountKey): boolean {
  return countText(key) === '0'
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
    counts.value = null
  }
}

onMounted(() => {
  void loadCounts()
})

onActivated(() => {
  if (loadedOnce) {
    void loadCounts()
  }
})

function goOrders(status?: string): void {
  void router.push({ path: '/orders', query: status ? { status } : {} })
}

function goProfile(): void {
  void router.push('/mine/profile')
}

function goAi(): void {
  void router.push('/ai-assistant')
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
  <div class="ktv-page mine-page">
    <header class="mine-top">
      <h1>我的</h1>
      <p>账号信息与我的预约</p>
    </header>

    <main class="mine-body">
      <section class="k-card mine-id">
        <div
          v-if="!auth.isLoggedIn"
          class="mine-id__row"
        >
          <div class="mine-ava mine-ava--guest">访</div>
          <div class="mine-id__info">
            <div class="mine-name">未登录</div>
            <div class="mine-phone">登录后查看预约与订单</div>
          </div>
          <button
            type="button"
            class="k-btn k-btn--primary k-btn--sm"
            @click="goLogin"
          >
            去登录
          </button>
        </div>
        <div
          v-else
          class="mine-id__row"
        >
          <div class="mine-ava">{{ auth.nickname.slice(0, 1) }}</div>
          <div class="mine-id__info">
            <div class="mine-name-row">
              <span class="mine-name">{{ auth.nickname }}</span>
              <span class="mine-mark" aria-hidden="true"><i /><i /><i /></span>
            </div>
            <div class="mine-phone">
              <span class="mine-phone__label">手机号</span>{{ phoneMasked }}
            </div>
          </div>
          <button
            type="button"
            class="mine-edit"
            aria-label="个人信息"
            @click="goProfile"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9" /><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z" /></svg>
          </button>
        </div>
      </section>

      <section class="k-card mine-orders">
        <div class="mine-orders__head">
          <h2>我的预约</h2>
          <button
            type="button"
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
            @click="goOrders(tab.key)"
          >
            <span class="tile"><van-icon :name="tab.icon" /></span>
            <span class="cnt" :class="{ 'is-zero': isZeroCount(tab.countKey) }">{{ countText(tab.countKey) }}</span>
            <span class="lab">{{ tab.label }}</span>
          </button>
        </div>
      </section>

      <section class="k-card mine-menu">
        <button
          type="button"
          class="menu-row"
          @click="auth.isLoggedIn ? goProfile() : goLogin()"
        >
          <span class="menu-row__ico"><van-icon name="user-o" /></span>
          个人信息
          <van-icon name="arrow" class="chev" />
        </button>
        <button
          type="button"
          class="menu-row"
          @click="auth.isLoggedIn ? goAi() : goLogin()"
        >
          <span class="menu-row__ico"><van-icon name="chat-o" /></span>
          AI 智能助手
          <span class="tag tag--ok">AI</span>
          <van-icon name="arrow" class="chev" />
        </button>
      </section>

      <button
        v-if="auth.isLoggedIn"
        type="button"
        class="k-btn k-btn--ghost k-btn--block mine-logout"
        @click="signOut"
      >
        退出登录
      </button>
    </main>
  </div>
</template>

<style scoped>
.mine-page {
  padding-bottom: 16px;
}

.mine-top {
  padding: calc(18px + env(safe-area-inset-top)) 16px 2px;
  box-sizing: border-box;
}

.mine-top h1 {
  margin: 0;
  font-size: 26px;
  font-weight: 800;
  letter-spacing: 0.3px;
  color: var(--t1);
}

.mine-top p {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--t3);
}

.mine-body {
  padding: 14px 16px 20px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.mine-id {
  padding: 16px;
}

.mine-id__row {
  display: flex;
  align-items: center;
  gap: 14px;
}

.mine-ava {
  width: 56px;
  height: 56px;
  flex: 0 0 56px;
  border-radius: 50%;
  background: var(--ink);
  color: #fff;
  font-size: 22px;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
}

.mine-ava--guest {
  background: var(--surface-2);
  color: var(--t3);
  border: 1px solid var(--line);
}

.mine-id__info {
  flex: 1;
  min-width: 0;
}

.mine-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mine-name {
  font-size: 20px;
  font-weight: 800;
  color: var(--t1);
  line-height: 1.3;
  word-break: break-all;
}

.mine-mark {
  display: inline-flex;
  align-items: flex-end;
  gap: 2px;
  height: 14px;
  flex: 0 0 auto;
}

.mine-mark i {
  width: 3px;
  border-radius: 2px;
  background: var(--primary);
  display: block;
}

.mine-mark i:nth-child(1) { height: 7px; }
.mine-mark i:nth-child(2) { height: 13px; }
.mine-mark i:nth-child(3) { height: 9px; background: var(--accent); }

.mine-phone {
  margin-top: 4px;
  font-size: 13px;
  color: var(--t3);
  font-family: var(--num);
  letter-spacing: 0.2px;
}

.mine-phone__label {
  font-family: var(--font);
  font-size: 12px;
  color: var(--t3);
  margin-right: 4px;
}

.mine-edit {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 1px solid var(--line);
  background: var(--surface-2);
  color: var(--t2);
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 44px;
  padding: 0;
}

.mine-edit svg {
  width: 18px;
  height: 18px;
}

.mine-edit:active {
  background: var(--primary-soft);
  border-color: var(--primary-soft);
  color: var(--primary-deep);
}

.mine-orders {
  padding: 14px 16px 10px;
}

.mine-orders__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.mine-orders__head h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 800;
  color: var(--t1);
}

.mine-orders__head button {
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

.orders-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 4px;
  margin-top: 2px;
}

.orders-grid button {
  border: 0;
  background: transparent;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
  padding: 8px 0 6px;
  min-height: 92px;
  border-radius: 14px;
}

.orders-grid button:active {
  background: var(--surface-2);
}

.orders-grid .tile {
  width: 44px;
  height: 44px;
  border-radius: 15px;
  background: var(--primary-soft);
  color: var(--primary-deep);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 21px;
}

.orders-grid .cnt {
  font-family: var(--num);
  font-size: 19px;
  font-weight: 700;
  color: var(--t1);
  line-height: 1;
}

.orders-grid .cnt.is-zero {
  color: var(--t3);
}

.orders-grid .lab {
  font-size: 12px;
  color: var(--t2);
  font-weight: 500;
}

.mine-menu {
  padding: 0 16px;
}

.menu-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  min-height: 58px;
  border: 0;
  background: transparent;
  padding: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--t1);
  text-align: left;
}

.menu-row + .menu-row {
  border-top: 1px solid var(--line);
}

.menu-row:active {
  color: var(--primary-deep);
}

.menu-row__ico {
  width: 36px;
  height: 36px;
  border-radius: 12px;
  background: var(--surface-2);
  border: 1px solid var(--line);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--t2);
  font-size: 18px;
  flex: 0 0 36px;
}

.menu-row .chev {
  margin-left: auto;
  width: 16px;
  font-size: 15px;
  color: var(--t3);
}

.menu-row .tag + .chev {
  margin-left: 4px;
}

.mine-logout {
  margin-top: 2px;
  color: var(--danger);
  border-color: #F0C2C7;
  height: 48px;
  font-size: 15px;
}
</style>
