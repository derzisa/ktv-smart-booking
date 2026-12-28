<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'

import { getManageBookings } from '@/api/bookingAdmin'
import { m4MockEnabled } from '@/api/mock/m4Mock'
import { getStoreList } from '@/api/store'
import StatePanel from '@/components/StatePanel.vue'
import { BOOKING_STATUS_META, PAYMENT_STATUS_META } from '@/constants/trade'
import { useAuthStore } from '@/stores/auth'
import type { BookingManageVO, BookingStatus, PaymentStatus } from '@/types/bookingAdmin'
import type { StoreVO } from '@/types/store'
import { formatAmount, formatDateTime } from '@/utils/format'

type LoadState = 'loading' | 'empty' | 'error' | 'success'

const authStore = useAuthStore()
const state = ref<LoadState>('loading')
const errorMessage = ref('')
const records = ref<BookingManageVO[]>([])
const total = ref(0)
const storeOptions = ref<StoreVO[]>([])

const query = reactive<{
  page: number
  size: number
  storeId: string
  status: BookingStatus | ''
  date: string
}>({ page: 1, size: 10, storeId: '', status: '', date: '' })

const drawerVisible = ref(false)
const current = ref<BookingManageVO | null>(null)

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
    const page = await getManageBookings({
      page: query.page,
      size: query.size,
      storeId: query.storeId || undefined,
      status: query.status || undefined,
      date: query.date || undefined
    })
    if (seq !== requestSeq) {
      return
    }
    records.value = page.records
    total.value = page.total
    state.value = page.records.length ? 'success' : 'empty'
  } catch (error) {
    if (seq !== requestSeq) {
      return
    }
    errorMessage.value = error instanceof Error ? error.message : '预约记录加载失败，请稍后重试'
    state.value = 'error'
  }
}

function search(): void {
  query.page = 1
  void load()
}

function resetQuery(): void {
  query.storeId = ''
  query.status = ''
  query.date = ''
  query.page = 1
  void load()
}

function handleSizeChange(): void {
  query.page = 1
  void load()
}

function bookingStatusText(status: BookingStatus): string {
  return BOOKING_STATUS_META[status]?.label ?? status
}

function bookingStatusDot(status: BookingStatus): string {
  return BOOKING_STATUS_META[status]?.dot ?? 'dot-gray'
}

function paymentStatusText(status: PaymentStatus | null): string {
  return status ? PAYMENT_STATUS_META[status]?.label ?? status : '-'
}

function paymentStatusDot(status: PaymentStatus | null): string {
  return status ? PAYMENT_STATUS_META[status]?.dot ?? 'dot-gray' : 'dot-gray'
}

function openDetail(row: BookingManageVO): void {
  current.value = row
  drawerVisible.value = true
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
          预约记录
        </h1>
        <p class="page-subtitle">
          查看门店预约、时段与支付状态；门店账号仅可见本店数据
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
          <el-form-item label="预约状态">
            <el-select
              v-model="query.status"
              placeholder="全部"
              clearable
              style="width: 140px"
            >
              <el-option
                v-for="(meta, key) in BOOKING_STATUS_META"
                :key="key"
                :label="meta.label"
                :value="key"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="日期">
            <el-date-picker
              v-model="query.date"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="按预约日期"
              style="width: 160px"
            />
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
        :error-message="errorMessage || '预约记录加载失败，请稍后重试'"
        @retry="load"
      >
        <el-table
          class="trade-table"
          :data="records"
        >
          <el-table-column
            prop="bookingNo"
            label="预约号"
            width="165"
            class-name="num"
          />
          <el-table-column
            prop="customerId"
            label="顾客 ID"
            width="190"
            class-name="num"
          />
          <el-table-column
            label="门店 / 包厢 / 套餐"
            width="200"
          >
            <template #default="{ row }">
              <div class="cell-stack">
                <span>{{ row.storeName }} · {{ row.roomName }}</span>
                <span class="cell-stack-sub">{{ row.setMealName }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            label="预约时段"
            width="180"
            class-name="num"
          >
            <template #default="{ row }">
              <div class="time-range">
                <span>{{ formatDateTime(row.startTime).slice(0, 16) }}</span>
                <span class="time-range-end">至 {{ formatDateTime(row.endTime).slice(0, 16) }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="84"
          >
            <template #default="{ row }">
              <span class="status">
                <i
                  class="status-dot"
                  :class="bookingStatusDot(row.bookingStatus)"
                />
                {{ bookingStatusText(row.bookingStatus) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="创建时间"
            width="160"
            class-name="num"
          >
            <template #default="{ row }">
              {{ formatDateTime(row.createdAt).slice(0, 16) }}
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="76"
            class-name="ops-col"
            fixed="right"
          >
            <template #default="{ row }">
              <el-button
                link
                type="primary"
                @click="openDetail(row as BookingManageVO)"
              >
                详情
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="table-pager">
          <el-pagination
            v-model:current-page="query.page"
            v-model:page-size="query.size"
            :total="total"
            :page-sizes="[10, 20, 50]"
            layout="total, sizes, prev, pager, next"
            @current-change="load"
            @size-change="handleSizeChange"
          />
        </div>
      </StatePanel>
    </el-card>

    <el-drawer
      v-model="drawerVisible"
      title="预约详情"
      size="480px"
      class="detail-drawer"
    >
      <div
        v-if="current"
        class="detail-head"
      >
        <div>
          <div class="detail-no num">
            {{ current.bookingNo }}
          </div>
          <div class="detail-sub">
            {{ current.storeName }} · {{ current.roomName }}
          </div>
        </div>
        <span class="status">
          <i
            class="status-dot"
            :class="bookingStatusDot(current.bookingStatus)"
          />
          {{ bookingStatusText(current.bookingStatus) }}
        </span>
      </div>

      <el-descriptions
        v-if="current"
        :column="1"
        class="detail-desc"
      >
        <el-descriptions-item label="订单号">
          {{ current.orderNo || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="订单 ID">
          {{ current.orderId || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="顾客 ID">
          {{ current.customerId }}
        </el-descriptions-item>
        <el-descriptions-item label="支付状态">
          <span class="status">
            <i
              class="status-dot"
              :class="paymentStatusDot(current.paymentStatus)"
            />
            {{ paymentStatusText(current.paymentStatus) }}
          </span>
        </el-descriptions-item>
        <el-descriptions-item label="门店">
          {{ current.storeName }}
        </el-descriptions-item>
        <el-descriptions-item label="包厢">
          {{ current.roomName }}（{{ current.roomTypeName }}）
        </el-descriptions-item>
        <el-descriptions-item label="套餐">
          {{ current.setMealName }}
        </el-descriptions-item>
        <el-descriptions-item label="套餐价格">
          {{ formatAmount(current.packagePrice) }}
        </el-descriptions-item>
        <el-descriptions-item label="时长">
          {{ current.durationMinutes }} 分钟
        </el-descriptions-item>
        <el-descriptions-item label="预约时段">
          {{ formatDateTime(current.startTime) }} 至 {{ formatDateTime(current.endTime) }}
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">
          {{ formatDateTime(current.createdAt) }}
        </el-descriptions-item>
        <el-descriptions-item label="支付截止">
          {{ current.expiresAt ? formatDateTime(current.expiresAt) : '-' }}
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </div>
</template>

<style scoped>
.time-range {
  display: flex;
  flex-direction: column;
  line-height: 20px;
}

.time-range-end {
  color: var(--text-secondary);
}

.cell-stack {
  display: flex;
  flex-direction: column;
  line-height: 20px;
}

.cell-stack-sub {
  color: var(--text-secondary);
}

.detail-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 20px;
  border-bottom: 1px solid var(--border);
  margin-bottom: 20px;
}

.detail-no {
  font-size: 17px;
  font-weight: 600;
  letter-spacing: -0.02em;
  color: var(--text-primary);
}

.detail-sub {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-secondary);
}
</style>
