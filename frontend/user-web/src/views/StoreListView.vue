<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import PageState from '@/components/PageState.vue'
import storeThumb from '@/assets/images/store-thumb.jpg'
import aiEntry from '@/assets/images/ai-entry.png'
import { listStores } from '@/api/store'
import { getErrorMessage } from '@/utils/request'
import { formatHm } from '@/utils/format'
import type { StoreVO } from '@/types/store'

/**
 * 门店列表（原型 02 + user-web-spec §3.3，2026-11-30 验收后修订）
 * - 整张卡片可点进详情（图片/名称/地址/空白处都生效），卡片内不再放二级链接
 * - 导航 / 电话 / 前往预定 三个按钮各自独立，click.stop 防止连带跳转
 * - 无数据的字段（标签、距离、X 分钟前有人预定）直接隐藏，不占位
 */
const PAGE_SIZE = 5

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

const isEmpty = computed(
  () => !loading.value && errorMessage.value === '' && stores.value.length === 0,
)

async function fetchPage(next: number): Promise<void> {
  const result = await listStores({
    page: next,
    size: PAGE_SIZE,
    status: 'OPEN',
    keyword: appliedKeyword.value || undefined,
  })
  stores.value = next === 1 ? result.records : [...stores.value, ...result.records]
  total.value = result.total
  page.value = result.page
  finished.value = stores.value.length >= result.total
}

async function reload(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  finished.value = false
  try {
    await fetchPage(1)
  } catch (error) {
    stores.value = []
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

async function loadMore(): Promise<void> {
  if (finished.value) {
    return
  }
  loadingMore.value = true
  try {
    await fetchPage(page.value + 1)
  } catch (error) {
    showToast(getErrorMessage(error))
  } finally {
    loadingMore.value = false
  }
}

function onSearch(): void {
  appliedKeyword.value = keyword.value.trim()
  void reload()
}

function clearSearch(): void {
  keyword.value = ''
  appliedKeyword.value = ''
  void reload()
}

function hoursRange(store: StoreVO): string {
  if (!store.openTime) {
    return ''
  }
  return `${formatHm(store.openTime)}–${formatHm(store.closeTime)}`
}

function goDetail(id: string): void {
  void router.push(`/stores/${id}`)
}

function goAi(): void {
  void router.push('/ai-assistant')
}

function onCardKeyup(event: KeyboardEvent, id: string): void {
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

onMounted(() => {
  void reload()
})
</script>

<template>
  <div class="ktv-page store-list-page">
    <header class="stores-head">
      <h1>门店</h1>
      <p>{{ loading ? '正在加载门店…' : `共 ${total} 家营业门店` }}</p>
      <div class="stores-search">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="6.5" /><path d="m16 16 4.5 4.5" /></svg>
        <input
          v-model="keyword"
          type="search"
          placeholder="搜索门店名称或地址"
          autocomplete="off"
          @keyup.enter="onSearch"
        >
        <button
          type="button"
          @click="onSearch"
        >
          搜索
        </button>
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
            v-if="appliedKeyword"
            type="button"
            class="k-btn k-btn--soft k-btn--sm"
            @click="clearSearch"
          >
            清空搜索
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
            @click="goDetail(store.id)"
            @keyup="onCardKeyup($event, store.id)"
          >
            <div class="store-card__top">
              <div class="store-thumb">
                <img :src="storeThumb" alt="" class="store-thumb__img">
              </div>
              <div class="store-card__main">
                <div class="store-card__name">
                  <span class="store-card__title">{{ store.name }}</span>
                  <span class="tag" :class="store.status === 'OPEN' ? 'tag--ok tag--dot' : 'tag--muted'">{{ store.status === 'OPEN' ? '营业中' : '已打烊' }}</span>
                </div>
                <p class="store-card__addr">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 21s6.5-5.2 6.5-10.5a6.5 6.5 0 1 0-13 0C5.5 15.8 12 21 12 21Z" /><circle cx="12" cy="10.4" r="2.2" /></svg>
                  <span>{{ store.district ? `${store.city}${store.district} · ` : `${store.city} · ` }}{{ store.address }}</span>
                </p>
                <div class="store-card__meta">
                  <b v-if="hoursRange(store)">{{ hoursRange(store) }}</b>
                  <i v-if="hoursRange(store) && store.contactNumber" />
                  <span v-if="store.contactNumber">{{ store.contactNumber }}</span>
                </div>
              </div>
            </div>
            <div class="store-card__actions">
              <button
                type="button"
                class="k-btn k-btn--ghost k-btn--sm"
                :disabled="!canNavigate(store)"
                @click.stop="openNavigate(store)"
              >
                导航
              </button>
              <button
                type="button"
                class="k-btn k-btn--ghost k-btn--sm"
                :disabled="!canCall(store)"
                @click.stop="callStore(store)"
              >
                电话
              </button>
              <button
                type="button"
                class="k-btn k-btn--primary k-btn--sm k-btn--grow"
                @click.stop="goDetail(store.id)"
              >
                前往预订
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

    <button
      type="button"
      class="ai-fab"
      aria-label="AI 智能预约助手"
      @click="goAi"
    >
      <span class="ai-fab__ico"><img :src="aiEntry" alt=""></span>
      <span>AI 助手</span>
    </button>
  </div>
</template>

<style scoped>
.store-list-page {
  padding-bottom: 20px;
  position: relative;
}

.stores-head {
  padding: calc(18px + env(safe-area-inset-top)) 16px 2px;
  box-sizing: border-box;
}

.stores-head h1 {
  margin: 0;
  font-size: 26px;
  font-weight: 800;
  letter-spacing: 0.3px;
  color: var(--t1);
}

.stores-head p {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--t3);
}

.stores-search {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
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

.stores-body {
  padding: 12px 0 8px;
}

.cards {
  margin: 0;
  padding: 0 16px;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.store-card {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 20px;
  padding: 14px 14px 12px;
  cursor: pointer;
  box-sizing: border-box;
}

.store-card__top {
  display: flex;
  gap: 12px;
}

.store-thumb {
  width: 84px;
  height: 84px;
  flex: 0 0 84px;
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

.store-card__main {
  flex: 1;
  min-width: 0;
}

.store-card__name {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  line-height: 1.3;
}

.store-card__title {
  font-size: 16px;
  font-weight: 700;
  color: var(--t1);
  word-break: break-word;
}

.store-card--closed .store-card__title {
  color: var(--t2);
}

.store-card__addr {
  display: flex;
  gap: 4px;
  margin: 5px 0 0;
  font-size: 12px;
  color: var(--t2);
  line-height: 1.45;
}

.store-card__addr svg {
  width: 13px;
  height: 13px;
  flex: 0 0 13px;
  margin-top: 2px;
  color: var(--t3);
}

.store-card__meta {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 4px;
  font-size: 12px;
  color: var(--t3);
  font-family: var(--num);
  flex-wrap: wrap;
}

.store-card__meta b {
  font-weight: 600;
  color: var(--t2);
}

.store-card__meta i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--t4);
  display: inline-block;
}

.store-card__actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--line);
}

.store-card__actions .k-btn {
  flex: 0 0 auto;
}

.store-card__actions .k-btn--grow {
  flex: 1 1 0;
}

.store-card__actions .k-btn:disabled {
  opacity: 0.55;
}

.stores-body :deep(.van-list__finished-text),
.stores-body :deep(.van-list__loading) {
  font-size: 12px;
  color: var(--t3);
  line-height: 40px;
  text-align: center;
}

.ai-fab {
  position: fixed;
  right: 14px;
  bottom: calc(80px + env(safe-area-inset-bottom));
  height: 50px;
  padding: 0 16px 0 7px;
  border-radius: 999px;
  border: 0;
  background: var(--ink);
  color: #fff;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 700;
  font-family: inherit;
  box-shadow: 0 10px 26px rgba(11, 14, 36, 0.32);
  z-index: 20;
}

.ai-fab__ico {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: var(--primary);
  overflow: hidden;
  flex: 0 0 36px;
}

.ai-fab__ico img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
</style>
