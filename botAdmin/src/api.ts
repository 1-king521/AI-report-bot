import axios from 'axios'
import type {
  Filing,
  FilingDetail,
  FilingQuery,
  NotificationRecord,
  PageResponse,
} from './types'

const request = axios.create({ baseURL: 'http://192.168.13.71:8081', timeout: 15000, withCredentials: true })

export const fetchCurrentUser = async () => (await request.get('/api/auth/me')).data
export const loginWithCasdoor = () => { window.location.href = `${request.defaults.baseURL}/api/auth/login` }
export const logout = async () => { await request.post('/api/auth/logout') }
export const fetchAdminUsers = async () => (await request.get('/api/admin-users')).data
export const addAdminUser = async (payload: { casdoorUserId: string; username: string; displayName?: string; email?: string }) => (await request.post('/api/admin-users', payload)).data
export const setAdminEnabled = async (id: number, enabled: boolean) => (await request.patch(`/api/admin-users/${id}?enabled=${enabled}`)).data
export const deleteAdminUser = async (id: number) => request.delete(`/api/admin-users/${id}`)
export const searchAdminCandidates = async (keyword: string) => (await request.get('/api/admin-users/candidates', { params: { keyword } })).data

export const fetchFilings = async (query: FilingQuery) => {
  const params = Object.fromEntries(
    Object.entries(query).filter(([, value]) => value !== '' && value !== undefined),
  )
  const { data } = await request.get<PageResponse<Filing>>('/api/filings', { params })
  return data
}

export const fetchFilingDetail = async (id: number) => {
  const { data } = await request.get<FilingDetail>(`/api/filings/${id}`)
  return data
}

export const retryNotification = async (id: number) => {
  const { data } = await request.post<NotificationRecord>(`/api/notifications/${id}/retry`)
  return data
}

export const retryOa = async (id: number) => {
  const { data } = await request.post<Filing>(`/api/filings/${id}/oa/retry`)
  return data
}
