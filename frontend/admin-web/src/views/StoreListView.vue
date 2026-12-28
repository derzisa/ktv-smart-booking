<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'

import { createStore, deleteStore, getStoreList, updateStore } from '@/api/store'
import StatePanel from '@/components/StatePanel.vue'
import type { StoreSaveDTO, StoreStatus, StoreVO } from '@/types/store'

type LoadState = 'loading' | 'empty' | 'error' | 'success'

interface StoreFormModel {
  name: string
  province: string
  city: string
  district: string
  address: string
  longitude: number | undefined
  latitude: number | undefined
  businessStatus: StoreStatus
  contactNumber: string
  openTime: string
  closeTime: string
}

const state = ref<LoadState>('loading')
const errorMessage = ref('')
const records = ref<StoreVO[]>([])
const total = ref(0)

const query = reactive<{
  page: number
  size: number
  city: string
  name: string
  address: string
  status: StoreStatus | ''
}>({ page: 1, size: 10, city: '', name: '', address: '', status: '' })

const dialogVisible = ref(false)
const submitting = ref(false)
const editingId = ref<string | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<StoreFormModel>({
  name: '',
  province: '',
  city: '',
  district: '',
  address: '',
  longitude: undefined,
  latitude: undefined,
  businessStatus: 'OPEN',
  contactNumber: '',
  openTime: '10:00:00',
  closeTime: '02:00:00'
})

const dialogTitle = computed(() => (editingId.value ? '编辑门店' : '新增门店'))

const rules: FormRules<StoreFormModel> = {
  name: [{ required: true, message: '请输入门店名称', trigger: 'blur' }],
  province: [{ required: true, message: '请输入省份', trigger: 'blur' }],
  city: [{ required: true, message: '请输入城市', trigger: 'blur' }],
  district: [{ required: true, message: '请输入区县', trigger: 'blur' }],
  address: [{ required: true, message: '请输入详细地址', trigger: 'blur' }],
  longitude: [
    { required: true, message: '请输入经度', trigger: 'change' },
    { type: 'number', min: -180, max: 180, message: '经度范围 -180 ~ 180', trigger: 'change' }
  ],
  latitude: [
    { required: true, message: '请输入纬度', trigger: 'change' },
    { type: 'number', min: -90, max: 90, message: '纬度范围 -90 ~ 90', trigger: 'change' }
  ],
  businessStatus: [{ required: true, message: '请选择营业状态', trigger: 'change' }],
  contactNumber: [{ required: true, message: '请输入联系电话', trigger: 'blur' }],
  openTime: [{ required: true, message: '请选择开门时间', trigger: 'change' }],
  closeTime: [{ required: true, message: '请选择关门时间', trigger: 'change' }]
}

let requestSeq = 0

async function load(): Promise<void> {
  const seq = ++requestSeq
  state.value = 'loading'
  errorMessage.value = ''

  try {
    const page = await getStoreList({
      page: query.page,
      size: query.size,
      city: query.city.trim() || undefined,
      name: query.name.trim() || undefined,
      address: query.address.trim() || undefined,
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
    errorMessage.value = error instanceof Error ? error.message : '门店加载失败，请稍后重试'
    state.value = 'error'
  }
}

function search(): void {
  query.page = 1
  void load()
}

function resetQuery(): void {
  query.city = ''
  query.name = ''
  query.address = ''
  query.status = ''
  query.page = 1
  void load()
}

function handleSizeChange(): void {
  query.page = 1
  void load()
}

function timeText(value: string): string {
  return value ? value.slice(0, 5) : '-'
}

async function openCreate(): Promise<void> {
  editingId.value = null
  Object.assign(form, {
    name: '',
    province: '',
    city: '',
    district: '',
    address: '',
    longitude: undefined,
    latitude: undefined,
    businessStatus: 'OPEN' as StoreStatus,
    contactNumber: '',
    openTime: '10:00:00',
    closeTime: '02:00:00'
  })
  dialogVisible.value = true
  await nextTick()
  formRef.value?.clearValidate()
}

async function openEdit(row: StoreVO): Promise<void> {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    province: row.province ?? '',
    city: row.city ?? '',
    district: row.district ?? '',
    address: row.address ?? '',
    longitude: row.longitude ?? undefined,
    latitude: row.latitude ?? undefined,
    businessStatus: row.status,
    contactNumber: row.contactNumber ?? '',
    openTime: row.openTime ?? '10:00:00',
    closeTime: row.closeTime ?? '02:00:00'
  })
  dialogVisible.value = true
  await nextTick()
  formRef.value?.clearValidate()
}

async function submit(): Promise<void> {
  if (submitting.value || !formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid || form.longitude === undefined || form.latitude === undefined) {
    return
  }

  const payload: StoreSaveDTO = {
    name: form.name.trim(),
    province: form.province.trim(),
    city: form.city.trim(),
    district: form.district.trim(),
    address: form.address.trim(),
    longitude: form.longitude,
    latitude: form.latitude,
    businessStatus: form.businessStatus,
    contactNumber: form.contactNumber.trim(),
    openTime: form.openTime,
    closeTime: form.closeTime
  }

  submitting.value = true
  try {
    if (editingId.value) {
      await updateStore(editingId.value, payload)
      ElMessage.success('门店已更新')
    } else {
      await createStore(payload)
      ElMessage.success('门店已创建')
    }
    dialogVisible.value = false
    await load()
  } catch {
    // 错误提示由 request.ts 统一处理
  } finally {
    submitting.value = false
  }
}

async function remove(row: StoreVO): Promise<void> {
  try {
    await deleteStore(row.id)
    ElMessage.success('门店已删除')
    if (records.value.length === 1 && query.page > 1) {
      query.page -= 1
    }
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
  <div class="page store-page">
    <div class="page-head">
      <div>
        <h1 class="page-title">
          门店管理
        </h1>
        <p class="page-subtitle">
          维护门店基础信息、营业状态与营业时间
        </p>
      </div>
      <el-button
        type="primary"
        @click="openCreate"
      >
        新增门店
      </el-button>
    </div>

    <el-card class="store-card">
      <div class="filter-panel">
        <el-form
          :inline="true"
          class="filter-bar"
          @submit.prevent
        >
          <el-form-item label="城市">
            <el-input
              v-model="query.city"
              placeholder="按城市筛选"
              clearable
              style="width: 110px"
              @keyup.enter="search"
            />
          </el-form-item>
          <el-form-item label="门店名称">
            <el-input
              v-model="query.name"
              placeholder="按名称筛选"
              clearable
              style="width: 140px"
              @keyup.enter="search"
            />
          </el-form-item>
          <el-form-item label="详细地址">
            <el-input
              v-model="query.address"
              placeholder="区县也包含在地址中"
              clearable
              style="width: 170px"
              @keyup.enter="search"
            />
          </el-form-item>
          <el-form-item label="营业状态">
            <el-select
              v-model="query.status"
              placeholder="全部"
              clearable
              style="width: 100px"
            >
              <el-option
                label="营业中"
                value="OPEN"
              />
              <el-option
                label="已停业"
                value="CLOSED"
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
        :error-message="errorMessage || '门店加载失败，请稍后重试'"
        @retry="load"
      >
        <el-table
          class="store-table"
          :data="records"
        >
          <el-table-column
            prop="name"
            label="门店名称"
            min-width="150"
          />
          <el-table-column
            label="城市 / 区县"
            width="150"
          >
            <template #default="{ row }">
              {{ row.city }} · {{ row.district }}
            </template>
          </el-table-column>
          <el-table-column
            prop="address"
            label="详细地址"
            min-width="200"
          />
          <el-table-column
            label="营业时间"
            width="150"
            class-name="num"
          >
            <template #default="{ row }">
              {{ timeText(row.openTime) }} - {{ timeText(row.closeTime) }}
            </template>
          </el-table-column>
          <el-table-column
            prop="contactNumber"
            label="联系电话"
            width="160"
            class-name="num"
          />
          <el-table-column
            label="营业状态"
            width="100"
          >
            <template #default="{ row }">
              <span class="status">
                <i
                  class="status-dot"
                  :class="row.status === 'OPEN' ? 'dot-green' : 'dot-gray'"
                />
                {{ row.status === 'OPEN' ? '营业中' : '已停业' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="140"
            class-name="ops-col"
            fixed="right"
          >
            <template #default="{ row }">
              <el-button
                link
                type="primary"
                @click="openEdit(row as StoreVO)"
              >
                编辑
              </el-button>
              <el-popconfirm
                title="确定删除该门店？删除后不在列表展示。"
                confirm-button-text="删除"
                cancel-button-text="取消"
                confirm-button-type="danger"
                placement="bottom-end"
                teleported
                :width="240"
                @confirm="remove(row as StoreVO)"
              >
                <template #reference>
                  <el-button
                    link
                    type="danger"
                  >
                    删除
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

    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="720px"
      top="6vh"
      class="store-dialog"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="96px"
      >
        <div class="form-section">
          <h3 class="form-section-title">
            基础信息
          </h3>
          <el-form-item
            label="门店名称"
            prop="name"
          >
            <el-input
              v-model="form.name"
              placeholder="如：KTV 旗舰店"
              maxlength="50"
            />
          </el-form-item>
          <el-row :gutter="12">
            <el-col :span="8">
              <el-form-item
                label="省"
                prop="province"
              >
                <el-input
                  v-model="form.province"
                  placeholder="浙江省"
                />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item
                label="市"
                prop="city"
              >
                <el-input
                  v-model="form.city"
                  placeholder="杭州市"
                />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item
                label="区县"
                prop="district"
              >
                <el-input
                  v-model="form.district"
                  placeholder="西湖区"
                />
              </el-form-item>
            </el-col>
          </el-row>
          <el-form-item
            label="详细地址"
            prop="address"
          >
            <el-input
              v-model="form.address"
              placeholder="街道门牌号"
              maxlength="100"
            />
          </el-form-item>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item
                label="经度"
                prop="longitude"
              >
                <el-input-number
                  v-model="form.longitude"
                  class="num"
                  :min="-180"
                  :max="180"
                  :precision="6"
                  :step="0.000001"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item
                label="纬度"
                prop="latitude"
              >
                <el-input-number
                  v-model="form.latitude"
                  class="num"
                  :min="-90"
                  :max="90"
                  :precision="6"
                  :step="0.000001"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
          </el-row>
        </div>

        <div class="form-section">
          <h3 class="form-section-title">
            营业信息
          </h3>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item
                label="营业状态"
                prop="businessStatus"
              >
                <el-select
                  v-model="form.businessStatus"
                  style="width: 100%"
                >
                  <el-option
                    label="营业中"
                    value="OPEN"
                  />
                  <el-option
                    label="已停业"
                    value="CLOSED"
                  />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item
                label="联系电话"
                prop="contactNumber"
              >
                <el-input
                  v-model="form.contactNumber"
                  class="num"
                  placeholder="0571-00000000"
                />
              </el-form-item>
            </el-col>
          </el-row>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item
                label="开门时间"
                prop="openTime"
              >
                <el-time-picker
                  v-model="form.openTime"
                  class="num"
                  format="HH:mm"
                  value-format="HH:mm:ss"
                  placeholder="10:00"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item
                label="关门时间"
                prop="closeTime"
              >
                <el-time-picker
                  v-model="form.closeTime"
                  class="num"
                  format="HH:mm"
                  value-format="HH:mm:ss"
                  placeholder="02:00"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
          </el-row>
          <p class="form-tip">
            关门时间小于开门时间表示营业至次日；字段与顺序以后端 StoreSaveDTO 为准。
          </p>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="submitting"
          @click="submit"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.store-page {
  gap: 28px;
  animation: ktv-fade-up 160ms ease-out both;
}

.page-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
}

.page-title {
  margin: 0;
  font-size: 30px;
  font-weight: 600;
  letter-spacing: -0.02em;
  color: var(--text-primary);
}

.page-subtitle {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--text-secondary);
}

.store-card {
  border: none;
  box-shadow: none;
}

.filter-panel {
  margin-bottom: 20px;
  padding: 16px 16px 0;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--bg-card);
}

.filter-bar {
  margin-bottom: 0;
}

.form-section + .form-section {
  margin-top: 24px;
}

.form-section-title {
  margin: 0 0 16px;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-secondary);
}

.store-table :deep(td.el-table__cell) {
  height: 64px;
  font-size: 14px;
  line-height: 20px;
}

.store-table :deep(td.num .cell),
.store-table :deep(td.ops-col .cell) {
  white-space: nowrap;
}

.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-secondary);
}

.status-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.dot-green {
  background: var(--success);
}

.dot-gray {
  background: var(--text-tertiary);
}

:global(.store-dialog .el-dialog__title) {
  font-size: 20px;
}
</style>
