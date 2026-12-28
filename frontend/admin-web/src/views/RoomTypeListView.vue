<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'

import { createRoomType, deleteRoomType, getRoomTypeList, updateRoomType } from '@/api/roomType'
import StatePanel from '@/components/StatePanel.vue'
import type { RoomTypeSaveDTO, RoomTypeVO } from '@/types/roomType'

type LoadState = 'loading' | 'empty' | 'error' | 'success'

interface RoomTypeFormModel {
  name: string
  minCapacity: number | undefined
  maxCapacity: number | undefined
}

const state = ref<LoadState>('loading')
const errorMessage = ref('')
const records = ref<RoomTypeVO[]>([])
const query = reactive({ name: '' })

const dialogVisible = ref(false)
const submitting = ref(false)
const editingId = ref<string | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<RoomTypeFormModel>({
  name: '',
  minCapacity: undefined,
  maxCapacity: undefined
})

const dialogTitle = computed(() => (editingId.value ? '编辑包厢类型' : '新增包厢类型'))

const rules: FormRules<RoomTypeFormModel> = {
  name: [
    { required: true, message: '请输入类型名称', trigger: 'blur' },
    { max: 32, message: '类型名称不能超过 32 个字符', trigger: 'blur' }
  ],
  minCapacity: [
    { required: true, message: '请输入最小人数', trigger: 'change' },
    { type: 'number', min: 1, message: '最小人数至少为 1', trigger: 'change' }
  ],
  maxCapacity: [
    { required: true, message: '请输入最大人数', trigger: 'change' },
    { type: 'number', min: 1, message: '最大人数至少为 1', trigger: 'change' }
  ]
}

let requestSeq = 0

async function load(): Promise<void> {
  const seq = ++requestSeq
  state.value = 'loading'
  errorMessage.value = ''

  try {
    const list = await getRoomTypeList({ name: query.name.trim() || undefined })
    if (seq !== requestSeq) {
      return
    }
    records.value = list
    state.value = list.length ? 'success' : 'empty'
  } catch (error) {
    if (seq !== requestSeq) {
      return
    }
    errorMessage.value = error instanceof Error ? error.message : '包厢类型加载失败，请稍后重试'
    state.value = 'error'
  }
}

function search(): void {
  void load()
}

function resetQuery(): void {
  query.name = ''
  void load()
}

async function openCreate(): Promise<void> {
  editingId.value = null
  Object.assign(form, { name: '', minCapacity: undefined, maxCapacity: undefined })
  dialogVisible.value = true
  await nextTick()
  formRef.value?.clearValidate()
}

async function openEdit(row: RoomTypeVO): Promise<void> {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    minCapacity: row.minCapacity,
    maxCapacity: row.maxCapacity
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
  if (!valid || form.minCapacity === undefined || form.maxCapacity === undefined) {
    return
  }
  if (form.minCapacity > form.maxCapacity) {
    ElMessage.warning('最小人数不能大于最大人数')
    return
  }

  const payload: RoomTypeSaveDTO = {
    name: form.name.trim(),
    minCapacity: form.minCapacity,
    maxCapacity: form.maxCapacity
  }

  submitting.value = true
  try {
    if (editingId.value) {
      await updateRoomType(editingId.value, payload)
      ElMessage.success('包厢类型已更新')
    } else {
      await createRoomType(payload)
      ElMessage.success('包厢类型已创建')
    }
    dialogVisible.value = false
    await load()
  } catch {
    // 错误提示由 request.ts 统一处理
  } finally {
    submitting.value = false
  }
}

async function remove(row: RoomTypeVO): Promise<void> {
  try {
    await deleteRoomType(row.id)
    ElMessage.success('包厢类型已删除')
    await load()
  } catch {
    // 40902 等错误提示由 request.ts 统一处理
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
          包厢类型
        </h1>
        <p class="page-subtitle">
          维护类型名称与容纳人数；类型为全局配置，不区分门店
        </p>
      </div>
      <el-button
        type="primary"
        @click="openCreate"
      >
        新增类型
      </el-button>
    </div>

    <el-card class="list-card">
      <div class="filter-panel">
        <el-form
          :inline="true"
          class="filter-bar"
          @submit.prevent
        >
          <el-form-item label="类型名称">
            <el-input
              v-model="query.name"
              placeholder="按名称筛选"
              clearable
              style="width: 200px"
              @keyup.enter="search"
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
        :error-message="errorMessage || '包厢类型加载失败，请稍后重试'"
        @retry="load"
      >
        <el-table :data="records">
          <el-table-column
            prop="id"
            label="ID"
            width="210"
            class-name="num"
          />
          <el-table-column
            prop="name"
            label="类型名称"
            min-width="160"
          />
          <el-table-column
            prop="minCapacity"
            label="最小人数"
            width="120"
            class-name="num"
          />
          <el-table-column
            prop="maxCapacity"
            label="最大人数"
            width="120"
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
                @click="openEdit(row as RoomTypeVO)"
              >
                编辑
              </el-button>
              <el-popconfirm
                title="确定删除该包厢类型？被引用时后端会拒绝。"
                confirm-button-text="删除"
                cancel-button-text="取消"
                confirm-button-type="danger"
                placement="bottom-end"
                teleported
                :width="240"
                @confirm="remove(row as RoomTypeVO)"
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
        label-width="96px"
      >
        <div class="form-section">
          <h3 class="form-section-title">
            基础信息
          </h3>
          <el-form-item
            label="类型名称"
            prop="name"
          >
            <el-input
              v-model="form.name"
              placeholder="如：小包"
              maxlength="32"
            />
          </el-form-item>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item
                label="最小人数"
                prop="minCapacity"
              >
                <el-input-number
                  v-model="form.minCapacity"
                  class="num"
                  :min="1"
                  :max="999"
                  :precision="0"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item
                label="最大人数"
                prop="maxCapacity"
              >
                <el-input-number
                  v-model="form.maxCapacity"
                  class="num"
                  :min="1"
                  :max="999"
                  :precision="0"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
          </el-row>
          <p class="form-tip">
            容纳人数用于包厢可选范围，最小人数不能大于最大人数。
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
