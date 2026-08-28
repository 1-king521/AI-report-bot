import axios from 'axios'
import type {
  Filing,
  FilingDetail,
  FilingQuery,
  NotificationRecord,
  PageResponse,
} from './types'

const DEFAULT_API_BASE_URL = 'http://localhost:8080'

export const getApiSettings = () => ({
  baseURL: sessionStorage.getItem('apiBaseURL') || DEFAULT_API_BASE_URL,
  adminKey: sessionStorage.getItem('adminApiKey') || '',
})

export const saveApiSettings = (baseURL: string, adminKey: string) => {
  sessionStorage.setItem('apiBaseURL', baseURL.replace(/\/$/, ''))
  sessionStorage.setItem('adminApiKey', adminKey)
}

const request = axios.create({ timeout: 15000 })

request.interceptors.request.use((config) => {
  const settings = getApiSettings()
  config.baseURL = settings.baseURL
  if (settings.adminKey) {
    config.headers['X-Admin-Key'] = settings.adminKey
  }
  return config
})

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
