import type { PageResult } from '@/types/api'
import type { StaffQuery, StaffSaveDTO, StaffUpdateDTO, StaffVO } from '@/types/staff'
import { get, patch, post } from '@/utils/request'

export function getStaffList(params: StaffQuery = {}): Promise<PageResult<StaffVO>> {
  return get<PageResult<StaffVO>>('/staff', { ...params })
}

export function getStaff(id: string): Promise<StaffVO> {
  return get<StaffVO>(`/staff/${id}`)
}

export function createStaff(data: StaffSaveDTO): Promise<string> {
  return post<string>('/staff', data)
}

/** 局部更新：禁用 = status: DISABLED；role 不可改（后端规则） */
export function updateStaff(id: string, data: StaffUpdateDTO): Promise<null> {
  return patch<null>(`/staff/${id}`, data)
}
