<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import dayjs from 'dayjs'
import axios from 'axios'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Bot,
  Building2,
  CalendarDays,
  ChevronRight,
  CircleAlert,
  FileText,
  LogOut,
  RefreshCw,
  RotateCcw,
  Search,
  Send,
  UserRound,
  X,
} from 'lucide-vue-next'
import {
  fetchFilingDetail,
  fetchFilings,
  fetchCurrentUser, loginWithCasdoor, logout,
  fetchAdminUsers, addAdminUser, setAdminEnabled, deleteAdminUser, searchAdminCandidates,
  retryNotification,
  retryOa,
} from './api'
import { filingStatusMeta, notificationStatusMeta } from './status'
import type { Filing, FilingDetail, FilingQuery, NotificationRecord, NotifyStatus, RiskLevel } from './types'

const DEFAULT_PAGE_SIZE = 20
const filings = ref<Filing[]>([])
const loading = ref(false)
const loadError = ref('')
const total = ref(0)
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<FilingDetail | null>(null)
const retryingId = ref<number | null>(null)
const retryingOa = ref(false)
const filtersExpanded = ref(false)
const dateRange = ref<[string, string] | null>(null)
const currentUser = ref<{displayName: string; username: string} | null>(null)
const authLoading = ref(true)
const authError = ref('')
const activeView = ref<'filings' | 'admins'>('filings')
const admins = ref<any[]>([])
const adminDialog = ref(false)
const adminKeyword = ref('')
const candidates = ref<any[]>([])
const selectedCandidate = ref<any | null>(null)
const adminLoading = ref(false)

const query = reactive<FilingQuery>({
  reporterName: '',
  departmentName: '',
  notifyStatus: '',
  riskLevel: '',
  startDate: '',
  endDate: '',
  page: 0,
  size: DEFAULT_PAGE_SIZE,
})

const activeFilterCount = computed(() => {
  return [query.reporterName, query.departmentName, query.notifyStatus, query.riskLevel, dateRange.value].filter(Boolean)
    .length
})

const hasFilings = computed(() => filings.value.length > 0)

const formatTime = (value: string | null) => (value ? dayjs(value).format('YYYY-MM-DD HH:mm') : '--')

const departmentNames = (filing: Filing) => {
  const departments = filing.departments || []
  if (departments.length) return departments.map((department) => department.name || department.id || '--').join('、')
  return filing.departmentName || '--'
}

const departmentIds = (filing: Filing) => {
  const departments = filing.departments || []
  if (departments.length) return departments.map((department) => department.id ?? '--').join('、')
  return filing.departmentId ?? '--'
}

const ccNames = (filing: Filing) => filing.ccRecipients?.map((recipient) => recipient.name).join('、') || '无'

const getErrorMessage = (error: unknown) => {
  if (!axios.isAxiosError(error)) return '操作失败，请稍后重试'
  if (error.response?.status === 401) return '管理接口鉴权失败，请联系管理员'
  if (error.code === 'ECONNABORTED') return '请求超时，请检查后端服务'
  if (!error.response) return '无法连接后端服务，请确认服务已启动'
  const message = error.response.data?.message || error.response.data?.error
  return message || `请求失败（${error.response.status}）`
}

const loadFilings = async () => {
  loading.value = true
  loadError.value = ''
  try {
    const result = await fetchFilings(query)
    filings.value = result.content
    total.value = result.totalElements
  } catch (error) {
    filings.value = []
    total.value = 0
    loadError.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

const applyFilters = () => {
  query.startDate = dateRange.value?.[0] || ''
  query.endDate = dateRange.value?.[1] || ''
  query.page = 0
  loadFilings()
}

const resetFilters = () => {
  query.reporterName = ''
  query.departmentName = ''
  query.notifyStatus = ''
  query.riskLevel = ''
  query.startDate = ''
  query.endDate = ''
  query.page = 0
  dateRange.value = null
  loadFilings()
}

const handlePageChange = (page: number) => {
  query.page = page - 1
  loadFilings()
}

const handleSizeChange = (size: number) => {
  query.size = size
  query.page = 0
  loadFilings()
}

const openDetail = async (filing: Filing) => {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await fetchFilingDetail(filing.id)
  } catch (error) {
    ElMessage.error(getErrorMessage(error))
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

const handleRetry = async (notification: NotificationRecord) => {
  try {
    await ElMessageBox.confirm(
      `确定重新向 ${notification.receiverName} 发送这条报备通知吗？`,
      '重新发送通知',
      { confirmButtonText: '重新发送', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }

  retryingId.value = notification.id
  try {
    const updated = await retryNotification(notification.id)
    if (detail.value) {
      detail.value.notifications = detail.value.notifications.map((item) =>
        item.id === updated.id ? updated : item,
      )
    }
    ElMessage.success(updated.status === 'SUCCESS' ? '通知发送成功' : '已重试，发送仍然失败')
    await loadFilings()
    if (detail.value) detail.value = await fetchFilingDetail(detail.value.filing.id)
  } catch (error) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    retryingId.value = null
  }
}

const handleRetryOa = async () => {
  if (!detail.value) return
  retryingOa.value = true
  try {
    await retryOa(detail.value.filing.id)
    detail.value = await fetchFilingDetail(detail.value.filing.id)
    await loadFilings()
    ElMessage.success('OA 流程已重试')
  } catch (error) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    retryingOa.value = false
  }
}

const statusOptions: Array<{ value: NotifyStatus; label: string }> = Object.entries(
  filingStatusMeta,
).map(([value, meta]) => ({ value: value as NotifyStatus, label: meta.label }))

const riskOptions: Array<{ value: RiskLevel; label: string }> = [
  { value: 'GENERAL', label: '一般风险' },
  { value: 'HIGH', label: '高风险' },
]

const riskAnswer = (value: boolean) => (value ? '风险信号' : '健康信号')
const filingNotifyMeta = (filing: Filing) => {
  const meta = filingStatusMeta[filing.notifyStatus]
  if (filing.riskLevel === 'HIGH' && filing.notifyStatus === 'NOT_REQUIRED') {
    return { ...meta, label: '无需通知，需 OA' }
  }
  return meta
}

const start = async () => {
  try { currentUser.value = await fetchCurrentUser(); await loadFilings() }
  catch (error) { if (axios.isAxiosError(error) && error.response?.status === 401) authError.value = '请先使用 Casdoor 登录' ; else authError.value = '无法验证登录状态' }
  finally { authLoading.value = false }
}
const handleLogout = async () => {
  try {
    await logout()
  } catch {
    // The local session may already have expired; clear the UI state either way.
  } finally {
    currentUser.value = null
    authError.value = '已退出登录'
  }
}
const loadAdmins = async () => { adminLoading.value = true; try { admins.value = await fetchAdminUsers() } catch (e) { ElMessage.error(getErrorMessage(e)) } finally { adminLoading.value = false } }
const searchCandidates = async () => { if (adminKeyword.value.trim().length < 2) return; try { candidates.value = await searchAdminCandidates(adminKeyword.value) } catch (e) { ElMessage.error(getErrorMessage(e)) } }
const saveAdmin = async () => { if (!selectedCandidate.value) return; try { await addAdminUser(selectedCandidate.value); adminDialog.value = false; selectedCandidate.value = null; adminKeyword.value = ''; await loadAdmins(); ElMessage.success('管理员已添加') } catch (e) { ElMessage.error(getErrorMessage(e)) } }
const toggleAdmin = async (item: any) => { if (currentUser.value?.username === item.username && item.enabled) { ElMessage.warning('不能禁用当前登录账号'); return } try { await setAdminEnabled(item.id, !item.enabled); await loadAdmins() } catch (e) { ElMessage.error(getErrorMessage(e)) } }
const removeAdmin = async (item: any) => { try { await ElMessageBox.confirm(`确定删除管理员 ${item.displayName || item.username} 吗？`, '删除确认', { type: 'warning' }); await deleteAdminUser(item.id); await loadAdmins() } catch (e) { if (e !== 'cancel') ElMessage.error(getErrorMessage(e)) } }
onMounted(start)
</script>

<template>
  <div class="app-shell">
    <div v-if="authLoading" class="feedback-state"><strong>正在验证登录状态…</strong></div>
    <div v-else-if="!currentUser" class="feedback-state error-state"><strong>{{ authError }}</strong><button class="primary-button" type="button" @click="loginWithCasdoor">使用 Casdoor 登录</button></div>
    <template v-else>
    <aside class="sidebar">
      <div class="brand-mark" aria-label="AI 报备管理">
        <div class="brand-icon"><Bot :size="20" /></div>
        <div class="brand-copy">
          <strong>AI 报备</strong>
          <span>管理控制台</span>
        </div>
      </div>

      <nav class="side-nav" aria-label="主导航">
        <button class="nav-item" :class="{ active: activeView === 'filings' }" type="button" @click="activeView = 'filings'">
          <FileText :size="18" />
          <span>报备记录</span>
        </button>
        <button class="nav-item" :class="{ active: activeView === 'admins' }" type="button" @click="activeView = 'admins'; loadAdmins()">
          <UserRound :size="18" /><span>管理员配置</span>
        </button>
      </nav>

      <div class="sidebar-account">
        <div class="account-summary">
          <span class="account-avatar">{{ currentUser.displayName.slice(0, 1) }}</span>
          <div class="account-copy">
            <strong>{{ currentUser.displayName }}</strong>
            <span>{{ currentUser.username }}</span>
          </div>
        </div>
        <button class="logout-button" type="button" @click="handleLogout">
          <LogOut :size="16" />
          <span>退出登录</span>
        </button>
      </div>

    </aside>

    <main class="main-content">
      <header v-if="activeView === 'filings'" class="page-header">
        <div>
          <p class="eyebrow">REPORTING MANAGEMENT</p>
          <h1>报备记录</h1>
          <p class="page-description">集中查看员工 AI 工具使用报备与主管通知结果</p>
        </div>
        <div class="header-actions">
          <button class="secondary-button" type="button" :disabled="loading" @click="loadFilings">
            <RefreshCw :size="17" :class="{ spinning: loading }" />
            <span>刷新</span>
          </button>
        </div>
      </header>

      <section v-if="activeView === 'filings'" class="filter-panel" aria-label="报备筛选">
        <div class="filter-row primary-filters">
          <el-input
            v-model="query.reporterName"
            class="filter-control"
            clearable
            placeholder="搜索报备人"
            @keyup.enter="applyFilters"
          >
            <template #prefix><UserRound :size="16" /></template>
          </el-input>
          <el-input
            v-model="query.departmentName"
            class="filter-control"
            clearable
            placeholder="搜索部门"
            @keyup.enter="applyFilters"
          >
            <template #prefix><Building2 :size="16" /></template>
          </el-input>
          <el-select v-model="query.notifyStatus" class="filter-control" clearable placeholder="全部通知状态">
            <el-option v-for="option in statusOptions" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
          <el-select v-model="query.riskLevel" class="filter-control" clearable placeholder="全部风险等级">
            <el-option v-for="option in riskOptions" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
          <button class="more-filter-button" type="button" @click="filtersExpanded = !filtersExpanded">
            <CalendarDays :size="16" />
            <span>日期</span>
            <span v-if="dateRange" class="filter-dot"></span>
          </button>
          <button class="primary-button" type="button" @click="applyFilters">
            <Search :size="17" />
            <span>查询</span>
          </button>
          <button v-if="activeFilterCount" class="reset-button" type="button" @click="resetFilters">
            <RotateCcw :size="16" />
            <span>重置</span>
          </button>
        </div>
        <div v-show="filtersExpanded" class="filter-row date-filter-row">
          <span class="filter-label">报备日期</span>
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            value-format="YYYY-MM-DD"
            :editable="false"
          />
        </div>
      </section>

      <section v-if="activeView === 'filings'" class="data-section">
        <div class="section-toolbar">
          <div class="result-summary">
            <span>全部报备</span>
            <strong>{{ total }}</strong>
          </div>
          <span v-if="activeFilterCount" class="active-filter-summary">已应用 {{ activeFilterCount }} 项筛选</span>
        </div>

        <div v-if="loadError && !loading" class="feedback-state error-state">
          <div class="feedback-icon"><CircleAlert :size="22" /></div>
          <strong>数据加载失败</strong>
          <p>{{ loadError }}</p>
          <div class="feedback-actions">
            <button class="primary-button" type="button" @click="loadFilings">
              <RefreshCw :size="16" />重新加载
            </button>
          </div>
        </div>

        <div v-else class="table-wrap">
          <el-table
            v-loading="loading"
            :data="filings"
            class="filing-table"
            row-key="id"
            height="100%"
            empty-text="暂无报备记录"
            @row-click="openDetail"
          >
            <el-table-column label="报备编号" min-width="168">
              <template #default="{ row }">
                <span class="filing-number">{{ row.filingNo }}</span>
              </template>
            </el-table-column>
            <el-table-column label="报备人" min-width="130">
              <template #default="{ row }">
                <div class="person-cell">
                  <span class="avatar">{{ row.reporterName.slice(0, 1) }}</span>
                  <div><strong>{{ row.reporterName }}</strong><span>{{ row.reporterId }}</span></div>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="所属部门" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">{{ departmentNames(row) }}</template>
            </el-table-column>
            <el-table-column prop="aiTool" label="AI 工具" min-width="125" show-overflow-tooltip />
            <el-table-column prop="purpose" label="使用事项" min-width="250" show-overflow-tooltip />
            <el-table-column prop="usageScenario" label="使用场景" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">{{ row.usageScenario || '历史数据未记录' }}</template>
            </el-table-column>
            <el-table-column label="风险等级" min-width="112" align="center">
              <template #default="{ row }">
                <span class="status-badge" :class="row.riskLevel === 'HIGH' ? 'danger' : 'success'">
                  <span class="status-dot"></span>{{ row.riskLevel === 'HIGH' ? '高风险' : '一般风险' }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="报备时间" min-width="152">
              <template #default="{ row }"><span class="time-cell">{{ formatTime(row.filingTime) }}</span></template>
            </el-table-column>
            <el-table-column label="通知状态" min-width="116" align="center">
              <template #default="{ row }">
                <span class="status-badge" :class="filingNotifyMeta(row).tone">
                  <span class="status-dot"></span>{{ filingNotifyMeta(row).label }}
                </span>
              </template>
            </el-table-column>
            <el-table-column width="52" align="center">
              <template #default><ChevronRight class="row-arrow" :size="18" /></template>
            </el-table-column>
          </el-table>

          <div v-if="!loading && !hasFilings && !loadError" class="empty-overlay">
            <div class="empty-illustration"><FileText :size="28" /></div>
            <strong>暂无报备记录</strong>
            <p>{{ activeFilterCount ? '没有符合当前筛选条件的记录' : '员工完成报备后，记录会显示在这里' }}</p>
            <button v-if="activeFilterCount" class="secondary-button" type="button" @click="resetFilters">
              <RotateCcw :size="16" />清除筛选
            </button>
          </div>
        </div>

        <div v-if="!loadError && (hasFilings || total > 0)" class="pagination-bar">
          <span>共 {{ total }} 条记录</span>
          <el-pagination
            background
            layout="sizes, prev, pager, next"
            :total="total"
            :page-size="query.size"
            :current-page="query.page + 1"
            :page-sizes="[10, 20, 50, 100]"
            @current-change="handlePageChange"
            @size-change="handleSizeChange"
          />
        </div>
      </section>
      <section v-else class="data-section admin-section">
        <header class="page-header"><div><p class="eyebrow">ACCESS CONTROL</p><h1>管理员配置</h1><p class="page-description">管理允许进入本系统的 Casdoor 用户</p></div><button class="primary-button" type="button" @click="adminDialog = true"><UserRound :size="16" />新增管理员</button></header>
        <el-table v-loading="adminLoading" :data="admins" empty-text="暂无管理员" row-key="id">
          <el-table-column prop="displayName" label="姓名" min-width="150" />
          <el-table-column prop="username" label="用户名" min-width="150" />
          <el-table-column prop="casdoorUserId" label="Casdoor 用户 ID" min-width="220" />
          <el-table-column prop="email" label="邮箱" min-width="200" />
          <el-table-column label="状态" width="100"><template #default="{ row }"><el-tag :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? '启用' : '禁用' }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="180"><template #default="{ row }"><el-button link type="primary" @click="toggleAdmin(row)">{{ row.enabled ? '禁用' : '启用' }}</el-button><el-button link type="danger" @click="removeAdmin(row)">删除</el-button></template></el-table-column>
        </el-table>
      </section>
    </main>
    </template>
    <el-dialog v-model="adminDialog" title="新增管理员" width="520px"><el-input v-model="adminKeyword" placeholder="输入姓名、花名或真实姓名" clearable @keyup.enter="searchCandidates"><template #append><el-button @click="searchCandidates">搜索</el-button></template></el-input><div class="candidate-list"><button v-for="item in candidates" :key="item.casdoorUserId" class="candidate-item" :class="{ selected: selectedCandidate?.casdoorUserId === item.casdoorUserId }" type="button" @click="selectedCandidate = item"><strong>{{ item.displayName || item.username }}</strong><span>{{ item.username }} · {{ item.email || '无邮箱' }}</span></button></div><template #footer><el-button @click="adminDialog = false">取消</el-button><el-button type="primary" :disabled="!selectedCandidate" @click="saveAdmin">保存</el-button></template></el-dialog>

    <el-drawer v-model="detailVisible" class="detail-drawer" size="min(620px, 100%)" :show-close="false">
      <template #header>
        <div class="drawer-header">
          <div>
            <span class="drawer-kicker">报备详情</span>
            <h2>{{ detail?.filing.filingNo || '正在加载' }}</h2>
          </div>
          <button class="icon-button" type="button" title="关闭" @click="detailVisible = false"><X :size="20" /></button>
        </div>
      </template>

      <div v-loading="detailLoading" class="drawer-content">
        <template v-if="detail">
          <section class="detail-overview">
            <div class="overview-topline">
              <div class="detail-person">
                <span class="large-avatar">{{ detail.filing.reporterName.slice(0, 1) }}</span>
                <div><strong>{{ detail.filing.reporterName }}</strong><span>{{ departmentNames(detail.filing) }}</span></div>
              </div>
              <span class="status-badge large" :class="filingNotifyMeta(detail.filing).tone">
                <span class="status-dot"></span>{{ filingNotifyMeta(detail.filing).label }}
              </span>
            </div>
            <dl class="detail-grid">
              <div><dt>用户 ID</dt><dd>{{ detail.filing.reporterId }}</dd></div>
              <div><dt>报备时间</dt><dd>{{ formatTime(detail.filing.filingTime) }}</dd></div>
              <div><dt>AI 工具</dt><dd class="tool-value"><Bot :size="15" />{{ detail.filing.aiTool }}</dd></div>
              <div><dt>所属部门</dt><dd>{{ departmentNames(detail.filing) }}</dd></div>
              <div><dt>部门 ID</dt><dd>{{ departmentIds(detail.filing) }}</dd></div>
              <div><dt>额外抄送</dt><dd>{{ ccNames(detail.filing) }}</dd></div>
              <div><dt>风险等级</dt><dd>{{ detail.filing.riskLevel === 'HIGH' ? '高风险' : '一般风险' }}</dd></div>
              <div><dt>风险信号</dt><dd>{{ detail.filing.riskSignalCount }}/5（规则 {{ detail.filing.riskRuleVersion }}）</dd></div>
              <div><dt>OA 状态</dt><dd>{{ detail.filing.oaStatus }} <button v-if="detail.filing.oaStatus === 'CREATE_FAILED'" class="retry-button" type="button" :disabled="retryingOa" @click="handleRetryOa">{{ retryingOa ? '正在重试' : '重试 OA' }}</button></dd></div>
              <div><dt>OA 流程编号</dt><dd>{{ detail.filing.oaProcessInstanceId || '--' }}</dd></div>
            </dl>
          </section>

          <section class="detail-block">
            <div class="block-title"><CircleAlert :size="17" /><h3>风险评估</h3></div>
            <dl class="risk-answer-list">
              <div><dt>Q1 用户是否可见</dt><dd>{{ riskAnswer(detail.filing.riskQ1) }}</dd></div>
              <div><dt>Q2 是否付费</dt><dd>{{ riskAnswer(detail.filing.riskQ2) }}</dd></div>
              <div><dt>Q3 是否不可撤回</dt><dd>{{ riskAnswer(detail.filing.riskQ3) }}</dd></div>
              <div><dt>Q4 是否涉及角色设定</dt><dd>{{ riskAnswer(detail.filing.riskQ4) }}</dd></div>
              <div><dt>Q5 是否需要版权登记</dt><dd>{{ riskAnswer(detail.filing.riskQ5) }}</dd></div>
            </dl>
            <p v-if="detail.filing.oaErrorMessage" class="error-message">{{ detail.filing.oaErrorMessage }}</p>
          </section>

          <section class="detail-block">
            <div class="block-title"><FileText :size="17" /><h3>使用事项</h3></div>
            <p class="purpose-content">{{ detail.filing.purpose }}</p>
          </section>

          <section class="detail-block">
            <div class="block-title"><Building2 :size="17" /><h3>使用场景</h3></div>
            <p class="purpose-content">{{ detail.filing.usageScenario || '历史数据未记录' }}</p>
          </section>

          <section class="detail-block notification-block">
            <div class="block-heading-row">
              <div class="block-title"><Send :size="17" /><h3>主管通知</h3></div>
              <span>{{ detail.notifications.length }} 位接收人</span>
            </div>

            <div v-if="detail.notifications.length" class="notification-list">
              <article v-for="item in detail.notifications" :key="item.id" class="notification-item">
                <div class="notification-main">
                  <span class="receiver-avatar">{{ item.receiverName.slice(0, 1) }}</span>
                  <div class="receiver-info">
                    <div class="receiver-line">
                      <strong>{{ item.receiverName }}</strong>
                      <span class="status-badge compact" :class="notificationStatusMeta[item.status].tone">
                        <span class="status-dot"></span>{{ notificationStatusMeta[item.status].label }}
                      </span>
                    </div>
                    <span class="receiver-id">{{ item.receiverId }}</span>
                  </div>
                </div>
                <dl class="notification-meta">
                  <div><dt>发送时间</dt><dd>{{ formatTime(item.sentTime) }}</dd></div>
                  <div><dt>重试次数</dt><dd>{{ item.retryCount }} 次</dd></div>
                </dl>
                <div v-if="item.errorMessage" class="error-message"><CircleAlert :size="15" /><span>{{ item.errorMessage }}</span></div>
                <button
                  v-if="item.status === 'FAILED'"
                  class="retry-button"
                  type="button"
                  :disabled="retryingId === item.id"
                  @click="handleRetry(item)"
                >
                  <RefreshCw :size="15" :class="{ spinning: retryingId === item.id }" />
                  {{ retryingId === item.id ? '正在发送' : '重新发送' }}
                </button>
              </article>
            </div>
            <div v-else class="no-notifications"><Send :size="20" /><span>该报备没有通知接收人</span></div>
          </section>
        </template>
      </div>
    </el-drawer>

  </div>
</template>
