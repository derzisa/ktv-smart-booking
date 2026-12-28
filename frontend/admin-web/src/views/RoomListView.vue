<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'

import { createRoom, deleteRoom, getRoomList, updateRoom } from '@/api/room'
import { getRoomTypeList } from '@/api/roomType'
import { getStoreList } from '@/api/store'
import StatePanel from '@/components/StatePanel.vue'
import type { RoomSaveDTO, RoomStatus, RoomVO } from '@/types/room'
import type { RoomTypeVO } from '@/types/roomType'
import type { StoreVO } from '@/types/store'

type LoadState = 'loading' | 'empty' | 'error' | 'success'

interface RoomFormModel {
  storeId: string
  name: string
  roomTypeId: string
  status: RoomStatus
}

const state = ref<LoadState>('loading')
const errorMessage = ref('')
const records = ref<RoomVO[]>([])
const total = ref(0)
const storeOptions = ref<StoreVO[]>([])
const roomTypeOptions = ref<RoomTypeVO[]>([])

const query = reactive<{
  storeId: string
  roomTypeId: string
  status: RoomStatus | ''
  capacityMin: number | undefined
  page: number
  size: number
}>({ storeId: '', roomTypeId: '', status: '', capacityMin: undefined, page: 1, size: 10 })

const dialogVisible = ref(false)
const submitting = ref(false)
const editingId = ref<string | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<RoomFormModel>({
  storeId: '',
  name: '',
  roomTypeId: '',
  status: 'ENABLED'
})

const dialogTitle = computed(() => (editingId.value ? '编辑包厢' : '新增包厢'))

const rules: FormRules<RoomFormModel> = {
  storeId: [{ required: true, message: '请选择所属门店', trigger: 'change' }],
  name: [
    { required: true, message: '请输入包厢名称', trigger: 'blur' },
    { max: 32, message: '包厢名称不能超过 32 个字符', trigger: 'blur' }
  ],
  roomTypeId: [{ required: true, message: '请选择包厢类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择包厢状态', trigger: 'change' }]
}

let requestSeq = 0

async function loadStoreOptions(): Promise<void> {
  const page = await getStoreList({ page: 1, size: 100 })
  storeOptions.value = page.records
  if (!query.storeId && page.records.length) {
    query.storeId = page.records[0].id
  }
}

async function loadRoomTypes(): Promise<void> {
  roomTypeOptions.value = await getRoomTypeList()
}

async function load(): Promise<void> {
  const seq = ++requestSeq
  errorMessage.value = ''

  if (!query.storeId) {
    records.value = []
    total.value = 0
    state.value = 'empty'
    return
  }

  state.value = 'loading'
  try {
    const page = await getRoomList({
      storeId: query.storeId,
      page: query.page,
      size: query.size,
      roomTypeId: query.roomTypeId || undefined,
      status: query.status || undefined,
      capacityMin: query.capacityMin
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
    errorMessage.value = error instanceof Error ? error.message : '包厢加载失败，请稍后重试'
    state.value = 'error'
  }
}

function handleStoreChange(): void {
  query.roomTypeId = ''
  query.page = 1
  void load()
}

function search(): void {
  query.page = 1
  void load()
}

function resetQuery(): void {
  query.roomTypeId = ''
  query.status = ''
  query.capacityMin = undefined
  query.page = 1
  void load()
}

function handleSizeChange(): void {
  query.page = 1
  void load()
}

async function openCreate(): Promise<void> {
  editingId.value = null
  Object.assign(form, {
    storeId: query.storeId || storeOptions.value[0]?.id || '',
    name: '',
    roomTypeId: '',
    status: 'ENABLED' as RoomStatus
  })
  dialogVisible.value = true
  await nextTick()
  formRef.value?.clearValidate()
}

async function openEdit(row: RoomVO): Promise<void> {
  editingId.value = row.id
  Object.assign(form, {
    storeId: row.storeId,
    name: row.name,
    roomTypeId: row.roomTypeId,
    status: row.status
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
  if (!valid) {
    return
  }

  const payload: RoomSaveDTO = {
    storeId: form.storeId,
    name: form.name.trim(),
    roomTypeId: form.roomTypeId,
    status: form.status
  }

  submitting.value = true
  try {
    if (editingId.value) {
      await updateRoom(editingId.value, payload)
      ElMessage.success('包厢已更新')
    } else {
      await createRoom(payload)
      ElMessage.success('包厢已创建')
    }
    dialogVisible.value = false
    await load()
  } catch {
    // 错误提示由 request.ts 统一处理
  } finally {
    submitting.value = false
  }
}

async function remove(row: RoomVO): Promise<void> {
  try {
    await deleteRoom(row.id)
    ElMessage.success('包厢已删除')
    if (records.value.length === 1 && query.page > 1) {
      query.page -= 1
    }
    await load()
  } catch {
    // 错误提示由 request.ts 统一处理
  }
}

onMounted(async () => {
  try {
    await Promise.all([loadStoreOptions(), loadRoomTypes()])
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '门店/类型选项加载失败'
    state.value = 'error'
    return
  }
  await load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">
          包厢管理
        </h1>
        <p class="page-subtitle">
          维护门店包厢与启用状态；容纳人数取自包厢类型
        </p>
      </div>
      <el-button
        type="primary"
        :disabled="!storeOptions.length"
        @click="openCreate"
      >
        新增包厢
      </el-button>
    </div>

    <p
      v-if="!storeOptions.length && state !== 'loading'"
      class="form-tip"
    >
      暂无门店，请先在「门店管理」创建门店。
    </p>

    <el-card class="list-card">
      <div class="filter-panel">
        <el-form
          :inline="true"
          class="filter-bar"
          @submit.prevent
        >
          <el-form-item label="门店">
            <el-select
              v-model="query.storeId"
              placeholder="请选择门店"
              style="width: 220px"
              @change="handleStoreChange"
            >
              <el-option
                v-for="store in storeOptions"
                :key="store.id"
                :label="store.name"
                :value="store.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="类型">
            <el-select
              v-model="query.roomTypeId"
              placeholder="全部"
              clearable
              style="width: 150px"
            >
              <el-option
                v-for="type in roomTypeOptions"
                :key="type.id"
                :label="type.name"
                :value="type.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="状态">
            <el-select
              v-model="query.status"
              placeholder="全部"
              clearable
              style="width: 130px"
            >
              <el-option
                label="启用"
                value="ENABLED"
              />
              <el-option
                label="停用"
                value="DISABLED"
              />
              <el-option
                label="维护中"
                value="MAINTENANCE"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="人数下限">
            <el-input-number
              v-model="query.capacityMin"
              class="num"
              :min="1"
              :max="999"
              :precision="0"
              placeholder="不限"
              style="width: 130px"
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
        :error-message="errorMessage || '包厢加载失败，请稍后重试'"
        @retry="load"
      >
        <el-table :data="records">
          <el-table-column
            prop="name"
            label="包厢名称"
            min-width="150"
          />
          <el-table-column
            prop="roomTypeName"
            label="包厢类型"
            min-width="130"
          />
          <el-table-column
            label="容纳人数"
            width="150"
            class-name="num"
          >
            <template #default="{ row }">
              {{ row.minCapacity }} - {{ row.maxCapacity }} 人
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
                  :class="row.status === 'ENABLED' ? 'dot-green' : row.status === 'MAINTENANCE' ? 'dot-orange' : 'dot-gray'"
                />
                {{ row.status === 'ENABLED' ? '启用' : row.status === 'MAINTENANCE' ? '维护中' : '停用' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column
            prop="storeId"
            label="门店 ID"
            width="210"
            class-name="num"
          />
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
                @click="openEdit(row as RoomVO)"
              >
                编辑
              </el-button>
              <el-popconfirm
                title="确定删除该包厢？删除后不在列表展示。"
                confirm-button-text="删除"
                cancel-button-text="取消"
                confirm-button-type="danger"
                placement="bottom-end"
                teleported
                :width="240"
                @confirm="remove(row as RoomVO)"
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
      class="page-dialog"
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
            label="所属门店"
            prop="storeId"
          >
            <el-select
              v-model="form.storeId"
              placeholder="请选择门店"
              style="width: 100%"
            >
              <el-option
                v-for="store in storeOptions"
                :key="store.id"
                :label="store.name"
                :value="store.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item
            label="包厢名称"
            prop="name"
          >
            <el-input
              v-model="form.name"
              placeholder="如：A01"
              maxlength="32"
            />
          </el-form-item>
          <el-form-item
            label="包厢类型"
            prop="roomTypeId"
          >
            <el-select
              v-model="form.roomTypeId"
              placeholder="请选择类型"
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

        <div class="form-section">
          <h3 class="form-section-title">
            状态设置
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
                label="启用"
                value="ENABLED"
              />
              <el-option
                label="停用"
                value="DISABLED"
              />
              <el-option
                label="维护中"
                value="MAINTENANCE"
              />
            </el-select>
          </el-form-item>
          <p class="form-tip">
            容纳人数取自包厢类型的最大人数，不在包厢上单独维护。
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
