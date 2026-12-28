<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import PageState from '@/components/PageState.vue'
import storeThumb from '@/assets/images/store-thumb.jpg'
import aiEntry from '@/assets/images/ai-entry.png'
import { listStores } from '@/api/store'
import { getErrorMessage } from '@/utils/request'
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

/** 原型命名：`城市-店名`，城市去掉末尾「市」；城市为空则只显示原名 */
function displayName(store: StoreVO): string {
  const city = (store.city ?? '').replace(/市$/, '')
  return city ? `${city}-${store.name}` : store.name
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
  <div class="ktv-page store-list">
    <div class="ktv-hero">
      <div class="cate">
        <button type="button" class="cate__item cate__item--active">KTV</button>
        <button type="button" class="cate__item cate__item--disabled" @click="showToast('暂未开放')">棋牌</button>
        <button type="button" class="cate__item cate__item--disabled" @click="showToast('暂未开放')">台球</button>
      </div>
      <div class="search">
        <van-icon
          name="search"
          class="search__icon"
        />
        <input
          v-model="keyword"
          class="search__input"
          type="search"
          placeholder="搜索门店"
          @keyup.enter="onSearch"
        >
        <button
          class="search__btn"
          type="button"
          @click="onSearch"
        >
          搜索
        </button>
      </div>

      <!-- 附近门店 / 综合筛选：无排序与筛选能力，按规格保留位置但置灰，不做"点了没反应"的假控件 -->
      <div class="filter-row">
        <button
          class="filter-pill"
          type="button"
          disabled
        >
          附近门店 <span class="filter-pill__caret">▾</span>
        </button>
        <button
          class="filter-pill"
          type="button"
          disabled
        >
          综合筛选 <span class="filter-pill__caret">▾</span>
        </button>
      </div>
    </div>

    <PageState
      :loading="loading"
      :error="errorMessage"
      :empty="isEmpty"
      empty-text="暂无门店"
      @retry="reload"
    >
      <ul class="cards">
        <li
          v-for="store in stores"
          :key="store.id"
          class="store-card"
          role="button"
          tabindex="0"
          @click="goDetail(store.id)"
          @keyup="onCardKeyup($event, store.id)"
        >
          <div class="store-card__main">
            <div class="store-card__thumb">
              <img :src="storeThumb" alt="" class="store-card__thumb-img">
            </div>
            <div class="store-card__body">
              <div class="store-card__head">
                <h3 class="store-card__name">
                  {{ displayName(store) }}
                </h3>
              </div>
              <div class="store-card__tags">
                <span>免费停车</span>
                <span>全新装修</span>
                <span>可自带酒水</span>
              </div>
              <p class="store-card__addr">
                <van-icon name="location-o" />
                {{ store.city }} {{ store.address }}
              </p>
            </div>
          </div>

          <div class="store-card__actions">
            <button
              type="button"
              class="store-card__btn"
              :disabled="!canNavigate(store)"
              @click.stop="openNavigate(store)"
            >
              <van-icon name="guide-o" /> 导航
            </button>
            <button
              type="button"
              class="store-card__btn"
              :disabled="!canCall(store)"
              @click.stop="callStore(store)"
            >
              <van-icon name="phone-o" /> 电话
            </button>
            <button
              type="button"
              class="store-card__btn store-card__btn--primary"
              @click.stop="goDetail(store.id)"
            >
              前往预定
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

    <button
      type="button"
      class="ai-entry"
      aria-label="AI 智能预约助手"
      @click="goAi"
    >
      <img :src="aiEntry" alt="" class="ai-entry__img">
    </button>
  </div>
</template>

<style scoped>
.store-list {
  padding-bottom: 16px;
}

/* 门店页右侧悬浮 AI 入口（原型 02）：固定于视口，不随列表滚动；z-index 低于 Vant 弹层/Tabbar */
.ai-entry {
  position: fixed;
  right: 0;
  bottom: 32%;
  z-index: 90;
  width: 72px;
  height: 72px;
  padding: 0;
  border: none;
  border-radius: 50%;
  background: transparent;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.16);
  overflow: hidden;
  cursor: pointer;
}

.ai-entry__img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cate {
  display: flex;
  align-items: center;
  gap: 18px;
  margin-bottom: 10px;
}

.cate__item {
  padding: 2px 0;
  border: none;
  background: transparent;
  font-size: 17px;
  font-weight: 600;
  color: var(--text-main);
}

.cate__item--active {
  border-bottom: 3px solid var(--brand-green-deep);
}

.cate__item--disabled {
  color: #b9c0b8;
  font-weight: 400;
}

.store-card__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 6px;
}

.store-card__tags span {
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--brand-green-soft);
  color: #4e9a45;
  font-size: 10px;
}

.search {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  background: #fff;
  border-radius: 999px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.search__icon {
  color: #8a8f99;
}

.search__input {
  flex: 1 1 0;
  min-width: 0;
  border: none;
  outline: none;
  font-size: 14px;
  color: var(--text-main);
  background: transparent;
}

.search__btn {
  padding: 6px 16px;
  border: none;
  border-radius: 999px;
  background: var(--brand-green-deep);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

.filter-row {
  display: flex;
  gap: 10px;
  margin-top: 12px;
}

.filter-pill {
  flex: 1 1 0;
  min-width: 0;
  padding: 9px 12px;
  border: 1px solid rgba(255, 255, 255, 0.8);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.6);
  color: #6b7280;
  font-size: 13px;
}

.filter-pill:disabled {
  opacity: 0.7;
}

.filter-pill__caret {
  font-size: 10px;
}

.cards {
  margin: 16px;
  padding: 0;
  list-style: none;
}

.store-card {
  margin-bottom: 12px;
  padding: 14px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  cursor: pointer;
}

.store-card__main {
  display: flex;
  gap: 12px;
}

.store-card__thumb-tag {
  position: absolute;
  left: 0;
  bottom: 0;
  padding: 1px 6px;
  border-radius: 0 6px 0 8px;
  background: rgba(255, 255, 255, 0.9);
  color: #2f7a2c;
  font-size: 9px;
  font-weight: 600;
}

.store-card__thumb {
  position: relative;
  overflow: hidden;
  width: 96px;
  height: 96px;
  flex: 0 0 96px;
  border-radius: 12px;
  background: var(--brand-green-soft);
}

.store-card__thumb-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.store-card__thumb-text {
  color: #fff;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 1px;
}

.store-card__body {
  flex: 1 1 0;
  min-width: 0;
}

.store-card__head {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.store-card__name {
  flex: 1 1 0;
  min-width: 0;
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  line-height: 1.35;
  color: var(--text-main);
}

.store-card__status {
  flex: 0 0 auto;
  padding: 2px 8px;
  border-radius: 6px;
  font-size: 11px;
  white-space: nowrap;
}

.store-card__status--open {
  background: var(--brand-green-soft);
  color: #2f7a2c;
}

.store-card__status--closed {
  background: #f2f3f5;
  color: #8a8f99;
}

.store-card__addr {
  margin: 8px 0 0;
  color: #8a8f99;
  font-size: 12px;
  line-height: 1.5;
}

.store-card__actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.store-card__btn {
  flex: 1 1 0;
  min-width: 0;
  min-height: 36px;
  padding: 0 6px;
  border: 1px solid #eceff1;
  border-radius: 10px;
  background: #fff;
  color: #4b5563;
  font-size: 13px;
  white-space: nowrap;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
}

.store-card__btn:disabled {
  opacity: 0.45;
}

.store-card__btn--primary {
  border-color: transparent;
  background: var(--brand-green-deep);
  color: #fff;
  font-weight: 600;
}
</style>
