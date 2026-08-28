import type { NotificationStatus, NotifyStatus } from './types'

export const filingStatusMeta: Record<NotifyStatus, { label: string; tone: string }> = {
  PENDING: { label: '待通知', tone: 'pending' },
  SUCCESS: { label: '通知成功', tone: 'success' },
  PARTIAL_FAILURE: { label: '部分失败', tone: 'warning' },
  FAILED: { label: '通知失败', tone: 'danger' },
  NO_RECIPIENT: { label: '无接收人', tone: 'neutral' },
  NOT_REQUIRED: { label: '无需通知', tone: 'neutral' },
}

export const notificationStatusMeta: Record<NotificationStatus, { label: string; tone: string }> = {
  PENDING: { label: '待发送', tone: 'pending' },
  SUCCESS: { label: '发送成功', tone: 'success' },
  FAILED: { label: '发送失败', tone: 'danger' },
}
