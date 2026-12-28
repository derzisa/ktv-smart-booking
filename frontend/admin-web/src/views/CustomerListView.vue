<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'

import { getCustomerList, updateCustomerStatus } from '@/api/customer'
import StatePanel from '@/components/StatePanel.vue'
import type { CustomerStatus, CustomerVO } from '@/types/customer'
import { formatDateTime } from '@/utils/format'

type LoadState = 'loading' | 'empty' | 'error' | 'success'

const state = ref<LoadState>('loading')
const errorMessage = ref('')
const records = ref<CustomerVO[]>([])
const total = ref(0)

const query = reactive<{
  page: number
  size: number
  phone: string
  status: CustomerStatus | ''
}>({ page: 1, size: 10, phone: '', status: '' })

let requestSeq = 0

async function load(): Promise<void> {
  const seq = ++requestSeq
  state.value = 'loading'
  errorMessage.value = ''

  try {
    const page = await getCustomerList({
      page: query.page,
      size: query.size,
      phone: query.phone.trim() || undefined,
      status: query.status || undefined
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
    errorMessage.value = error instanceof Error ? error.message : '顾客加载失败，请稍后重试'
    state.value = 'error'
  }
}

function search(): void {
  query.page = 1
  void load()
}

function resetQuery(): void {
  query.phone = ''
  query.status = ''
  query.page = 1
  void load()
}

function handleSizeChange(): void {
  query.page = 1
  void load()
}

async function toggleStatus(row: CustomerVO): Promise<void> {
  const nextStatus: CustomerStatus = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  const actionText = nextStatus === 'DISABLED' ? '禁用' : '解禁'

  try {
    await updateCustomerStatus(row.id, nextStatus)
    ElMessage.success(`顾客已${actionText}`)
    await load()
  } catch {
    // 错误提示由 request.ts 统一处理
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">
          顾客管理
        </h1>
        <p class="page-subtitle">
          查看顾客注册信息与账号状态；顾客由用户端自注册
        </p>
      </div>
    </div>

    <el-card class="list-card">
      <div class="filter-panel">
        <el-form
          :inline="true"
          class="filter-bar"
          @submit.prevent
        >
          <el-form-item label="手机号">
            <el-input
              v-model="query.phone"
              placeholder="按手机号筛选"
              clearable
              style="width: 180px"
              @keyup.enter="search"
            />
          </el-form-item>
          <el-form-item label="状态">
            <el-select
              v-model="query.status"
              placeholder="全部"
              clearable
              style="width: 130px"
            >
              <el-option
                label="正常"
                value="ACTIVE"
              />
              <el-option
                label="已禁用"
                value="DISABLED"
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
        :error-message="errorMessage || '顾客加载失败，请稍后重试'"
        @retry="load"
      >
        <el-table :data="records">
          <el-table-column
            prop="phone"
            label="手机号"
            width="160"
            class-name="num"
          />
          <el-table-column
            label="昵称"
            min-width="160"
          >
            <template #default="{ row }">
              {{ row.nickname || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="110"
          >
            <template #default="{ row }">
              <span class="status">
                <i
                  class="status-dot"
                  :class="row.status === 'ACTIVE' ? 'dot-green' : 'dot-gray'"
                />
                {{ row.status === 'ACTIVE' ? '正常' : '已禁用' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="注册时间"
            width="190"
            class-name="num"
          >
            <template #default="{ row }">
              {{ formatDateTime(row.createdAt) }}
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="140"
            class-name="ops-col"
            fixed="right"
          >
            <template #default="{ row }">
              <el-popconfirm
                :title="row.status === 'ACTIVE' ? '确定禁用该顾客？' : '确定解禁该顾客？'"
                :confirm-button-text="row.status === 'ACTIVE' ? '禁用' : '解禁'"
                cancel-button-text="取消"
                :confirm-button-type="row.status === 'ACTIVE' ? 'danger' : 'primary'"
                placement="bottom-end"
                teleported
                :width="220"
                @confirm="toggleStatus(row as CustomerVO)"
              >
                <template #reference>
                  <el-button
                    link
                    :type="row.status === 'ACTIVE' ? 'danger' : 'success'"
                  >
                    {{ row.status === 'ACTIVE' ? '禁用' : '解禁' }}
                  </el-button>
                </template>
              </el-popconfirm>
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
  </div>
</template>
