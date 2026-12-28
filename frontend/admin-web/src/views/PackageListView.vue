<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'

import { createPackage, deletePackage, getPackageList, updatePackage } from '@/api/package'
import { getRoomTypeList } from '@/api/roomType'
import StatePanel from '@/components/StatePanel.vue'
import type { PackageSaveDTO, PackageStatus, PackageVO } from '@/types/package'
import type { RoomTypeVO } from '@/types/roomType'
import { formatAmount } from '@/utils/format'

type LoadState = 'loading' | 'empty' | 'error' | 'success'

interface PackageFormModel {
  name: string
  priceYuan: number | undefined
  durationMinutes: number | undefined
  status: PackageStatus
  roomTypeIds: string[]
}

const state = ref<LoadState>('loading')
const errorMessage = ref('')
const records = ref<PackageVO[]>([])
const roomTypeOptions = ref<RoomTypeVO[]>([])
const query = reactive<{ name: string; status: PackageStatus | '' }>({ name: '', status: '' })

const dialogVisible = ref(false)
const submitting = ref(false)
const editingId = ref<string | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<PackageFormModel>({
  name: '',
  priceYuan: undefined,
  durationMinutes: undefined,
  status: 'ON_SALE',
  roomTypeIds: []
})

const dialogTitle = computed(() => (editingId.value ? '编辑套餐' : '新增套餐'))

const roomTypeNameMap = computed(
  () => new Map(roomTypeOptions.value.map((item) => [item.id, item.name]))
)

function roomTypeNames(ids: string[]): string {
  if (!ids.length) {
    return '-'
  }
  return ids.map((id) => roomTypeNameMap.value.get(id) ?? id).join('、')
}

const rules: FormRules<PackageFormModel> = {
  name: [
    { required: true, message: '请输入套餐名称', trigger: 'blur' },
    { max: 64, message: '套餐名称不能超过 64 个字符', trigger: 'blur' }
  ],
  priceYuan: [
    { required: true, message: '请输入套餐价格', trigger: 'change' },
    { type: 'number', min: 0, message: '价格不能为负', trigger: 'change' }
  ],
  durationMinutes: [
    { required: true, message: '请输入套餐时长', trigger: 'change' },
    { type: 'number', min: 1, message: '时长至少 1 分钟', trigger: 'change' }
  ],
  status: [{ required: true, message: '请选择套餐状态', trigger: 'change' }],
  roomTypeIds: [
    { required: true, type: 'array', min: 1, message: '至少关联一个包厢类型', trigger: 'change' }
  ]
}

let requestSeq = 0

async function loadRoomTypes(): Promise<void> {
  roomTypeOptions.value = await getRoomTypeList()
}

async function load(): Promise<void> {
  const seq = ++requestSeq
  state.value = 'loading'
  errorMessage.value = ''

  try {
    const list = await getPackageList({
      name: query.name.trim() || undefined,
      status: query.status || undefined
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
    errorMessage.value = error instanceof Error ? error.message : '套餐加载失败，请稍后重试'
    state.value = 'error'
  }
}

function search(): void {
  void load()
}

function resetQuery(): void {
  query.name = ''
  query.status = ''
  void load()
}

async function openCreate(): Promise<void> {
  editingId.value = null
  Object.assign(form, {
    name: '',
    priceYuan: undefined,
    durationMinutes: undefined,
    status: 'ON_SALE' as PackageStatus,
    roomTypeIds: []
  })
  dialogVisible.value = true
  await nextTick()
  formRef.value?.clearValidate()
}

async function openEdit(row: PackageVO): Promise<void> {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    priceYuan: row.priceAmount / 100,
    durationMinutes: row.durationMinutes,
    status: row.status,
    roomTypeIds: [...row.roomTypeIds]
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
  if (!valid || form.priceYuan === undefined || form.durationMinutes === undefined) {
    return
  }

  const payload: PackageSaveDTO = {
    name: form.name.trim(),
    durationMinutes: form.durationMinutes,
    // 表单按元输入，提交统一转整数分（AGENTS §5.6）
    priceAmount: Math.round(form.priceYuan * 100),
    status: form.status,
    roomTypeIds: [...form.roomTypeIds]
  }

  submitting.value = true
  try {
    if (editingId.value) {
      await updatePackage(editingId.value, payload)
      ElMessage.success('套餐已更新')
    } else {
      await createPackage(payload)
      ElMessage.success('套餐已创建')
    }
    dialogVisible.value = false
    await load()
  } catch {
    // 错误提示由 request.ts 统一处理
  } finally {
    submitting.value = false
  }
}

async function remove(row: PackageVO): Promise<void> {
  try {
    await deletePackage(row.id)
    ElMessage.success('套餐已删除')
    await load()
  } catch {
    // 错误提示由 request.ts 统一处理
  }
}

onMounted(async () => {
  try {
    await loadRoomTypes()
  } catch {
    roomTypeOptions.value = []
  }
  await load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">
          套餐管理
        </h1>
        <p class="page-subtitle">
          维护套餐价格、时长与适用包厢类型；套餐为全局配置
        </p>
      </div>
      <el-button
        type="primary"
        @click="openCreate"
      >
        新增套餐
      </el-button>
    </div>

    <el-card class="list-card">
      <div class="filter-panel">
        <el-form
          :inline="true"
          class="filter-bar"
          @submit.prevent
        >
          <el-form-item label="套餐名称">
            <el-input
              v-model="query.name"
              placeholder="按名称筛选"
              clearable
              style="width: 200px"
              @keyup.enter="search"
            />
          </el-form-item>
          <el-form-item label="状态">
            <el-select
              v-model="query.status"
              placeholder="全部"
              clearable
              style="width: 140px"
            >
              <el-option
                label="在售"
                value="ON_SALE"
              />
              <el-option
                label="下架"
                value="OFF_SALE"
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
        :error-message="errorMessage || '套餐加载失败，请稍后重试'"
        @retry="load"
      >
        <el-table :data="records">
          <el-table-column
            prop="name"
            label="套餐名称"
            min-width="180"
          />
          <el-table-column
            label="价格"
            width="120"
            class-name="num"
          >
            <template #default="{ row }">
              {{ formatAmount(row.priceAmount) }}
            </template>
          </el-table-column>
          <el-table-column
            label="时长"
            width="110"
            class-name="num"
          >
            <template #default="{ row }">
              {{ row.durationMinutes }} 分钟
            </template>
          </el-table-column>
          <el-table-column
            label="适用包厢类型"
            min-width="220"
          >
            <template #default="{ row }">
              {{ roomTypeNames(row.roomTypeIds) }}
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="100"
          >
            <template #default="{ row }">
              <span class="status">
                <i
                  class="status-dot"
                  :class="row.status === 'ON_SALE' ? 'dot-green' : 'dot-gray'"
                />
                {{ row.status === 'ON_SALE' ? '在售' : '下架' }}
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
                @click="openEdit(row as PackageVO)"
              >
                编辑
              </el-button>
              <el-popconfirm
                title="确定删除该套餐？删除后不在列表展示。"
                confirm-button-text="删除"
                cancel-button-text="取消"
                confirm-button-type="danger"
                placement="bottom-end"
                teleported
                :width="240"
                @confirm="remove(row as PackageVO)"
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

        <div class="table-pager muted">
          共 {{ records.length }} 条（接口返回数组，无分页）
        </div>
      </StatePanel>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="720px"
      top="6vh"
      class="page-dialog"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="100px"
      >
        <div class="form-section">
          <h3 class="form-section-title">
            基础信息
          </h3>
          <el-form-item
            label="套餐名称"
            prop="name"
          >
            <el-input
              v-model="form.name"
              placeholder="如：欢唱 2 小时"
              maxlength="64"
            />
          </el-form-item>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item
                label="价格（元）"
                prop="priceYuan"
              >
                <el-input-number
                  v-model="form.priceYuan"
                  class="num"
                  :min="0"
                  :max="99999"
                  :precision="2"
                  :step="1"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item
                label="时长（分钟）"
                prop="durationMinutes"
              >
                <el-input-number
                  v-model="form.durationMinutes"
                  class="num"
                  :min="1"
                  :max="1440"
                  :precision="0"
                  :step="30"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
          </el-row>
          <p class="form-tip">
            价格按元输入，提交时转为整数分：{{ form.priceYuan ? Math.round(form.priceYuan * 100) : 0 }} 分。
          </p>
        </div>

        <div class="form-section">
          <h3 class="form-section-title">
            售卖信息
          </h3>
          <el-form-item
            label="状态"
            prop="status"
          >
            <el-select
              v-model="form.status"
              style="width: 100%"
            >
              <el-option
                label="在售"
                value="ON_SALE"
              />
              <el-option
                label="下架"
                value="OFF_SALE"
              />
            </el-select>
          </el-form-item>
          <el-form-item
            label="适用类型"
            prop="roomTypeIds"
          >
            <el-select
              v-model="form.roomTypeIds"
              multiple
              filterable
              collapse-tags
              placeholder="至少选择一个包厢类型"
              style="width: 100%"
            >
              <el-option
                v-for="type in roomTypeOptions"
                :key="type.id"
                :label="`${type.name}（${type.minCapacity}-${type.maxCapacity} 人）`"
                :value="type.id"
              />
            </el-select>
          </el-form-item>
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
