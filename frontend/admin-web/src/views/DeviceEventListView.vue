<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'

import { getDeviceEvents } from '@/api/bookingAdmin'
import { m4MockEnabled } from '@/api/mock/m4Mock'
import { getStoreList } from '@/api/store'
import StatePanel from '@/components/StatePanel.vue'
import { DEVICE_EVENT_STATUS_META } from '@/constants/trade'
import { useAuthStore } from '@/stores/auth'
import type { DeviceEventStatus, DeviceEventVO } from '@/types/bookingAdmin'
import type { StoreVO } from '@/types/store'
import { formatDateTime } from '@/utils/format'

type LoadState = 'loading' | 'empty' | 'error' | 'success'

const authStore = useAuthStore()
const state = ref<LoadState>('loading')
const errorMessage = ref('')
const records = ref<DeviceEventVO[]>([])
const storeOptions = ref<StoreVO[]>([])

const query = reactive<{ bookingId: string; storeId: string }>({ bookingId: '', storeId: '' })

let requestSeq = 0

async function loadStores(): Promise<void> {
  try {
    const page = await getStoreList({ page: 1, size: 100 })
    storeOptions.value = page.records
  } catch {
    storeOptions.value = []
  }
}

async function load(): Promise<void> {
  const seq = ++requestSeq
  state.value = 'loading'
  errorMessage.value = ''

  try {
    const list = await getDeviceEvents({
      bookingId: query.bookingId.trim() || undefined,
      storeId: query.storeId || undefined
    })
    if (seq !== requestSeq) {
      return
    }
    records.value = list
    state.value = list.length ? 'success' : 'empty'
  } catch (error) {
    if (seq !== requestSeq) {
      return
    }
    errorMessage.value = error instanceof Error ? error.message : '开门记录加载失败，请稍后重试'
    state.value = 'error'
  }
}

function search(): void {
  void load()
}

function resetQuery(): void {
  query.bookingId = ''
  query.storeId = ''
  void load()
}

function eventStatusText(status: DeviceEventStatus): string {
  return DEVICE_EVENT_STATUS_META[status]?.label ?? status
}

function eventStatusDot(status: DeviceEventStatus): string {
  return DEVICE_EVENT_STATUS_META[status]?.dot ?? 'dot-gray'
}

onMounted(() => {
  void load()
})

// 总部才需要门店筛选；门店账号由后端强制本店（前端不伪造跨店数据）
watch(
  () => authStore.role,
  (role) => {
    if (role === 1 && !storeOptions.value.length) {
      void loadStores()
    }
  },
  { immediate: true }
)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">
          开门记录
        </h1>
        <p class="page-subtitle">
          查看模拟开门事件与执行结果；门店账号仅可见本店数据
        </p>
      </div>
      <el-tag
        v-if="m4MockEnabled"
        type="info"
        effect="light"
        title="transaction-service 尚未实现，演示数据按 openapi v2.0.0 同形"
      >
        演示数据 · 后端未就绪
      </el-tag>
    </div>

    <el-card class="list-card">
      <div class="filter-panel">
        <el-form
          :inline="true"
          class="filter-bar"
          @submit.prevent
        >
          <el-form-item label="预约 ID">
            <el-input
              v-model="query.bookingId"
              placeholder="按预约 ID 筛选"
              clearable
              class="num"
              style="width: 240px"
              @keyup.enter="search"
            />
          </el-form-item>
          <el-form-item
            v-if="authStore.isHeadquarter"
            label="门店"
          >
            <el-select
              v-model="query.storeId"
              placeholder="全部门店"
              clearable
              style="width: 200px"
            >
              <el-option
                v-for="store in storeOptions"
                :key="store.id"
                :label="store.name"
                :value="store.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button @click="search">
              查询
            </el-button>
            <el-button
              text
              @click="resetQuery"
            >
              重置
            </el-button>
            <el-button
              text
              @click="load"
            >
              刷新
            </el-button>
          </el-form-item>
        </el-form>
      </div>

      <StatePanel
        :state="state"
        :error-message="errorMessage || '开门记录加载失败，请稍后重试'"
        empty-text="暂无开门记录"
        @retry="load"
      >
        <el-table
          class="trade-table"
          :data="records"
        >
          <el-table-column
            prop="bookingNo"
            label="预约号"
            width="180"
            class-name="num"
          />
          <el-table-column
            prop="roomName"
            label="包厢"
            width="110"
          />
          <el-table-column
            label="事件类型"
            width="120"
          >
            <template #default>
              开门
            </template>
          </el-table-column>
          <el-table-column
            label="结果"
            width="100"
          >
            <template #default="{ row }">
              <span class="status">
                <i
                  class="status-dot"
                  :class="eventStatusDot(row.eventStatus)"
                />
                {{ eventStatusText(row.eventStatus) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="发生时间"
            width="200"
            class-name="num"
          >
            <template #default="{ row }">
              {{ formatDateTime(row.occurredAt) }}
            </template>
          </el-table-column>
        </el-table>

        <div class="table-pager muted">
          共 {{ records.length }} 条（按发生时间倒序）
        </div>
      </StatePanel>
    </el-card>
  </div>
</template>
