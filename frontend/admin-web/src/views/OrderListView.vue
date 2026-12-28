<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'

import { getManageOrders } from '@/api/bookingAdmin'
import { m4MockEnabled } from '@/api/mock/m4Mock'
import { getStoreList } from '@/api/store'
import StatePanel from '@/components/StatePanel.vue'
import { PAYMENT_CHANNEL_LABEL, PAYMENT_STATUS_META } from '@/constants/trade'
import { useAuthStore } from '@/stores/auth'
import type { OrderManageVO, PaymentStatus } from '@/types/bookingAdmin'
import type { StoreVO } from '@/types/store'
import { formatAmount, formatDateTime } from '@/utils/format'

type LoadState = 'loading' | 'empty' | 'error' | 'success'

const authStore = useAuthStore()
const state = ref<LoadState>('loading')
const errorMessage = ref('')
const records = ref<OrderManageVO[]>([])
const total = ref(0)
const storeOptions = ref<StoreVO[]>([])

const query = reactive<{
  page: number
  size: number
  storeId: string
  paymentStatus: PaymentStatus | ''
}>({ page: 1, size: 10, storeId: '', paymentStatus: '' })

const drawerVisible = ref(false)
const current = ref<OrderManageVO | null>(null)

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
    const page = await getManageOrders({
      page: query.page,
      size: query.size,
      storeId: query.storeId || undefined,
      paymentStatus: query.paymentStatus || undefined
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
    errorMessage.value = error instanceof Error ? error.message : '订单加载失败，请稍后重试'
    state.value = 'error'
  }
}

function search(): void {
  query.page = 1
  void load()
}

function resetQuery(): void {
  query.storeId = ''
  query.paymentStatus = ''
  query.page = 1
  void load()
}

function handleSizeChange(): void {
  query.page = 1
  void load()
}

function paymentStatusText(status: PaymentStatus): string {
  return PAYMENT_STATUS_META[status]?.label ?? status
}

function paymentStatusDot(status: PaymentStatus): string {
  return PAYMENT_STATUS_META[status]?.dot ?? 'dot-gray'
}

function paymentChannelText(channel: string): string {
  return PAYMENT_CHANNEL_LABEL[channel] ?? channel
}

function openDetail(row: OrderManageVO): void {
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
          订单管理
        </h1>
        <p class="page-subtitle">
          查看预约订单、应付金额与支付状态；门店账号仅可见本店数据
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
          <el-form-item label="支付状态">
            <el-select
              v-model="query.paymentStatus"
              placeholder="全部"
              clearable
              style="width: 140px"
            >
              <el-option
                v-for="(meta, key) in PAYMENT_STATUS_META"
                :key="key"
                :label="meta.label"
                :value="key"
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
        :error-message="errorMessage || '订单加载失败，请稍后重试'"
        @retry="load"
      >
        <el-table
          class="trade-table"
          :data="records"
        >
          <el-table-column
            prop="orderNo"
            label="订单号"
            width="180"
            class-name="num"
          />
          <el-table-column
            prop="bookingNo"
            label="预约号"
            width="180"
            class-name="num"
          />
          <el-table-column
            prop="storeName"
            label="门店"
            width="130"
          />
          <el-table-column
            prop="roomName"
            label="包厢"
            width="90"
          />
          <el-table-column
            label="应付金额"
            width="105"
            class-name="num"
          >
            <template #default="{ row }">
              {{ formatAmount(row.payableAmount) }}
            </template>
          </el-table-column>
          <el-table-column
            label="支付状态"
            width="100"
          >
            <template #default="{ row }">
              <span class="status">
                <i
                  class="status-dot"
                  :class="paymentStatusDot(row.paymentStatus)"
                />
                {{ paymentStatusText(row.paymentStatus) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="支付时间"
            width="175"
            class-name="num"
          >
            <template #default="{ row }">
              {{ row.paidAt ? formatDateTime(row.paidAt).slice(0, 16) : '-' }}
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
                @click="openDetail(row as OrderManageVO)"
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
      title="订单详情"
      size="480px"
      class="detail-drawer"
    >
      <div
        v-if="current"
        class="detail-head"
      >
        <div>
          <div class="detail-no num">
            {{ current.orderNo }}
          </div>
          <div class="detail-sub">
            {{ current.storeName }} · {{ current.roomName }}
          </div>
        </div>
        <span class="status">
          <i
            class="status-dot"
            :class="paymentStatusDot(current.paymentStatus)"
          />
          {{ paymentStatusText(current.paymentStatus) }}
        </span>
      </div>

      <el-descriptions
        v-if="current"
        :column="1"
        class="detail-desc"
      >
        <el-descriptions-item label="预约号">
          {{ current.bookingNo }}
        </el-descriptions-item>
        <el-descriptions-item label="门店">
          {{ current.storeName }}
        </el-descriptions-item>
        <el-descriptions-item label="包厢">
          {{ current.roomName }}
        </el-descriptions-item>
        <el-descriptions-item label="套餐">
          {{ current.setMealName }}
        </el-descriptions-item>
        <el-descriptions-item label="预约时段">
          {{ formatDateTime(current.startTime) }} 至 {{ formatDateTime(current.endTime) }}
        </el-descriptions-item>
        <el-descriptions-item label="订单总额">
          {{ formatAmount(current.totalAmount) }}
        </el-descriptions-item>
        <el-descriptions-item label="应付金额">
          {{ formatAmount(current.payableAmount) }}
        </el-descriptions-item>
        <el-descriptions-item label="已付金额">
          {{ formatAmount(current.paidAmount) }}
        </el-descriptions-item>
        <el-descriptions-item label="支付渠道">
          {{ paymentChannelText(current.paymentChannel) }}
        </el-descriptions-item>
        <el-descriptions-item label="支付时间">
          {{ current.paidAt ? formatDateTime(current.paidAt) : '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="支付截止">
          {{ formatDateTime(current.expiresAt) }}
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">
          {{ formatDateTime(current.createdAt) }}
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </div>
</template>

<style scoped>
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
