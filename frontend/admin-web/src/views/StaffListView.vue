<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'

import { createStaff, getStaffList, updateStaff } from '@/api/staff'
import { getStoreList } from '@/api/store'
import StatePanel from '@/components/StatePanel.vue'
import { useAuthStore } from '@/stores/auth'
import type { AccountStatus, StaffRole, StaffSaveDTO, StaffVO } from '@/types/staff'
import type { StoreVO } from '@/types/store'
import { formatDateTime } from '@/utils/format'

type LoadState = 'loading' | 'empty' | 'error' | 'success'

interface StaffCreateFormModel {
  phone: string
  password: string
  name: string
  role: StaffRole
  storeId: string
}

interface StaffEditFormModel {
  name: string
  status: AccountStatus
  storeId: string
}

const authStore = useAuthStore()
const state = ref<LoadState>('loading')
const errorMessage = ref('')
const records = ref<StaffVO[]>([])
const total = ref(0)
const storeOptions = ref<StoreVO[]>([])

const query = reactive<{
  page: number
  size: number
  phone: string
  role: StaffRole | ''
  status: AccountStatus | ''
}>({ page: 1, size: 10, phone: '', role: '', status: '' })

const createVisible = ref(false)
const createSubmitting = ref(false)
const createFormRef = ref<FormInstance>()
const createForm = reactive<StaffCreateFormModel>({
  phone: '',
  password: '',
  name: '',
  role: 2,
  storeId: ''
})

const editVisible = ref(false)
const editSubmitting = ref(false)
const editFormRef = ref<FormInstance>()
const editing = ref<StaffVO | null>(null)
const editForm = reactive<StaffEditFormModel>({ name: '', status: 'ACTIVE', storeId: '' })

const createRules: FormRules<StaffCreateFormModel> = {
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1\d{10}$/, message: '请输入 11 位手机号', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度 6-32 位', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
  storeId: [
    {
      validator: (_rule, value, callback) => {
        if (createForm.role === 2 && !value) {
          callback(new Error('门店角色必须选择门店'))
          return
        }
        callback()
      },
      trigger: 'change'
    }
  ]
}

const editRules: FormRules<StaffEditFormModel> = {
  name: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }]
}

const editRoleLabel = computed(() => {
  if (!editing.value) {
    return '-'
  }
  return editing.value.role === 1 ? '总部' : '门店'
})

let requestSeq = 0

async function loadStores(): Promise<void> {
  const page = await getStoreList({ page: 1, size: 100 })
  storeOptions.value = page.records
}

async function load(): Promise<void> {
  const seq = ++requestSeq
  state.value = 'loading'
  errorMessage.value = ''

  try {
    const page = await getStaffList({
      page: query.page,
      size: query.size,
      phone: query.phone.trim() || undefined,
      role: query.role || undefined,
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
    errorMessage.value = error instanceof Error ? error.message : '员工加载失败，请稍后重试'
    state.value = 'error'
  }
}

function search(): void {
  query.page = 1
  void load()
}

function resetQuery(): void {
  query.phone = ''
  query.role = ''
  query.status = ''
  query.page = 1
  void load()
}

function handleSizeChange(): void {
  query.page = 1
  void load()
}

function storeName(storeId: string | null): string {
  if (!storeId) {
    return '-'
  }
  return storeOptions.value.find((store) => store.id === storeId)?.name ?? storeId
}

async function openCreate(): Promise<void> {
  Object.assign(createForm, {
    phone: '',
    password: '',
    name: '',
    role: 2 as StaffRole,
    storeId: storeOptions.value[0]?.id ?? ''
  })
  createVisible.value = true
  await nextTick()
  createFormRef.value?.clearValidate()
}

async function submitCreate(): Promise<void> {
  if (createSubmitting.value || !createFormRef.value) {
    return
  }
  const valid = await createFormRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }

  const payload: StaffSaveDTO = {
    phone: createForm.phone.trim(),
    password: createForm.password,
    name: createForm.name.trim(),
    role: createForm.role,
    storeId: createForm.role === 2 ? createForm.storeId : null
  }

  createSubmitting.value = true
  try {
    await createStaff(payload)
    ElMessage.success('员工已创建')
    createVisible.value = false
    await load()
  } catch {
    // 403/40904 等提示由 request.ts 统一处理
  } finally {
    createSubmitting.value = false
  }
}

async function openEdit(row: StaffVO): Promise<void> {
  editing.value = row
  Object.assign(editForm, {
    name: row.name,
    status: row.status,
    storeId: row.storeId ?? storeOptions.value[0]?.id ?? ''
  })
  editVisible.value = true
  await nextTick()
  editFormRef.value?.clearValidate()
}

async function submitEdit(): Promise<void> {
  if (editSubmitting.value || !editFormRef.value || !editing.value) {
    return
  }
  const valid = await editFormRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }

  const payload: { name?: string; status?: AccountStatus; storeId?: string | null } = {
    name: editForm.name.trim(),
    status: editForm.status
  }
  if (editing.value.role === 2) {
    payload.storeId = editForm.storeId
  }

  editSubmitting.value = true
  try {
    await updateStaff(editing.value.id, payload)
    ElMessage.success('员工已更新')
    editVisible.value = false
    await load()
  } catch {
    // 403 等提示由 request.ts 统一处理
  } finally {
    editSubmitting.value = false
  }
}

async function toggleStatus(row: StaffVO): Promise<void> {
  const nextStatus: AccountStatus = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  const actionText = nextStatus === 'DISABLED' ? '禁用' : '启用'

  try {
    await updateStaff(row.id, { status: nextStatus })
    ElMessage.success(`员工已${actionText}`)
    await load()
  } catch {
    // 40902（最后一个总部）等提示由 request.ts 统一处理
  }
}

onMounted(async () => {
  try {
    await loadStores()
  } catch {
    storeOptions.value = []
  }
  await load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">
          员工管理
        </h1>
        <p class="page-subtitle">
          维护员工账号、角色与状态；门店账号仅可查看本店员工
        </p>
      </div>
      <el-button
        v-if="authStore.isHeadquarter"
        type="primary"
        @click="openCreate"
      >
        新增员工
      </el-button>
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
          <el-form-item label="角色">
            <el-select
              v-model="query.role"
              placeholder="全部"
              clearable
              style="width: 130px"
            >
              <el-option
                label="总部"
                :value="1"
              />
              <el-option
                label="门店"
                :value="2"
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
                value="ACTIVE"
              />
              <el-option
                label="禁用"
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
        :error-message="errorMessage || '员工加载失败，请稍后重试'"
        @retry="load"
      >
        <el-table :data="records">
          <el-table-column
            prop="name"
            label="姓名"
            min-width="130"
          />
          <el-table-column
            prop="phone"
            label="手机号"
            width="150"
            class-name="num"
          />
          <el-table-column
            label="角色"
            width="100"
          >
            <template #default="{ row }">
              <el-tag
                type="info"
                effect="light"
              >
                {{ row.role === 1 ? '总部' : '门店' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            label="所属门店"
            min-width="170"
          >
            <template #default="{ row }">
              {{ storeName(row.storeId) }}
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
                  :class="row.status === 'ACTIVE' ? 'dot-green' : 'dot-gray'"
                />
                {{ row.status === 'ACTIVE' ? '启用' : '禁用' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="创建时间"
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
              <el-button
                link
                type="primary"
                @click="openEdit(row as StaffVO)"
              >
                编辑
              </el-button>
              <el-popconfirm
                :title="row.status === 'ACTIVE' ? '确定禁用该员工？' : '确定启用该员工？'"
                :confirm-button-text="row.status === 'ACTIVE' ? '禁用' : '启用'"
                cancel-button-text="取消"
                :confirm-button-type="row.status === 'ACTIVE' ? 'danger' : 'primary'"
                placement="bottom-end"
                teleported
                :width="220"
                @confirm="toggleStatus(row as StaffVO)"
              >
                <template #reference>
                  <el-button
                    link
                    :type="row.status === 'ACTIVE' ? 'danger' : 'success'"
                  >
                    {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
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
      v-model="createVisible"
      title="新增员工"
      width="720px"
      top="6vh"
      class="page-dialog"
    >
      <el-form
        ref="createFormRef"
        :model="createForm"
        :rules="createRules"
        label-width="96px"
      >
        <div class="form-section">
          <h3 class="form-section-title">
            基础信息
          </h3>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item
                label="姓名"
                prop="name"
              >
                <el-input
                  v-model="createForm.name"
                  placeholder="员工姓名"
                />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item
                label="手机号"
                prop="phone"
              >
                <el-input
                  v-model="createForm.phone"
                  class="num"
                  maxlength="11"
                  placeholder="11 位手机号"
                />
              </el-form-item>
            </el-col>
          </el-row>
        </div>

        <div class="form-section">
          <h3 class="form-section-title">
            账号与权限
          </h3>
          <el-form-item
            label="初始密码"
            prop="password"
          >
            <el-input
              v-model="createForm.password"
              type="password"
              show-password
              placeholder="6-32 位"
            />
          </el-form-item>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item
                label="角色"
                prop="role"
              >
                <el-select
                  v-model="createForm.role"
                  style="width: 100%"
                >
                  <el-option
                    label="总部"
                    :value="1"
                  />
                  <el-option
                    label="门店"
                    :value="2"
                  />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item
                v-if="createForm.role === 2"
                label="所属门店"
                prop="storeId"
              >
                <el-select
                  v-model="createForm.storeId"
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
            </el-col>
          </el-row>
          <p class="form-tip">
            员工写操作仅总部账号可执行；门店账号只能查看本店员工，权限由后端校验。
          </p>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="createSubmitting"
          @click="submitCreate"
        >
          创建
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="editVisible"
      title="编辑员工"
      width="720px"
      top="6vh"
      class="page-dialog"
    >
      <el-form
        ref="editFormRef"
        :model="editForm"
        :rules="editRules"
        label-width="96px"
      >
        <div class="form-section">
          <h3 class="form-section-title">
            基础信息
          </h3>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item label="手机号">
                <el-input
                  :model-value="editing?.phone"
                  class="num"
                  disabled
                />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item
                label="姓名"
                prop="name"
              >
                <el-input v-model="editForm.name" />
              </el-form-item>
            </el-col>
          </el-row>
        </div>

        <div class="form-section">
          <h3 class="form-section-title">
            账号与权限
          </h3>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item label="角色">
                <el-input
                  :model-value="editRoleLabel"
                  disabled
                />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item
                v-if="editing?.role === 2"
                label="所属门店"
              >
                <el-select
                  v-model="editForm.storeId"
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
            </el-col>
          </el-row>
          <el-form-item
            label="状态"
            prop="status"
          >
            <el-select
              v-model="editForm.status"
              style="width: 100%"
            >
              <el-option
                label="启用"
                value="ACTIVE"
              />
              <el-option
                label="禁用"
                value="DISABLED"
              />
            </el-select>
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="editSubmitting"
          @click="submitEdit"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>
