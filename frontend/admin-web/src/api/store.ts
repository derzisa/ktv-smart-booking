import type { PageResult } from '@/types/api'
import type { StoreQuery, StoreSaveDTO, StoreUpdateDTO, StoreVO } from '@/types/store'
import { del, get, patch, post } from '@/utils/request'

export function getStoreList(params: StoreQuery = {}): Promise<PageResult<StoreVO>> {
  return get<PageResult<StoreVO>>('/stores', { ...params })
}

export function getStore(id: string): Promise<StoreVO> {
  return get<StoreVO>(`/stores/${id}`)
}

export function createStore(data: StoreSaveDTO): Promise<null> {
  return post<null>('/stores', data)
}

/** 局部更新（后端 PATCH /api/stores/{id}） */
export function updateStore(id: string, data: StoreUpdateDTO): Promise<null> {
  return patch<null>(`/stores/${id}`, data)
}

export function deleteStore(id: string): Promise<null> {
  return del<null>(`/stores/${id}`)
}
