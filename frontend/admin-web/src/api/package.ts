import type { PackageQuery, PackageSaveDTO, PackageUpdateDTO, PackageVO } from '@/types/package'
import { del, get, patch, post } from '@/utils/request'

/** 套餐为全局配置，返回数组、不分页（backend SetMealQueryDTO：name/status 筛选） */
export function getPackageList(params: PackageQuery = {}): Promise<PackageVO[]> {
  return get<PackageVO[]>('/packages', { ...params })
}

export function getPackage(id: string): Promise<PackageVO> {
  return get<PackageVO>(`/packages/${id}`)
}

export function createPackage(data: PackageSaveDTO): Promise<null> {
  return post<null>('/packages', data)
}

export function updatePackage(id: string, data: PackageUpdateDTO): Promise<null> {
  return patch<null>(`/packages/${id}`, data)
}

export function deletePackage(id: string): Promise<null> {
  return del<null>(`/packages/${id}`)
}
