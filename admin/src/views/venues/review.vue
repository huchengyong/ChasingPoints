<template>
  <div class="venue-review-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>球馆审核</span>
          <el-radio-group v-model="filterStatus" @change="handleFilterChange">
            <el-radio-button :value="2">
              {{ pendingCount !== null ? `待审核 (${pendingCount})` : '待审核' }}
            </el-radio-button>
            <el-radio-button :value="3">已拒绝</el-radio-button>
          </el-radio-group>
        </div>
      </template>

      <el-form :inline="true" class="filters" @submit.prevent="handleFilterChange">
        <el-form-item label="城市">
          <el-select
            v-model="filterCity"
            placeholder="全部城市"
            clearable
            filterable
            allow-create
            default-first-option
            style="width: 160px"
            @change="handleFilterChange"
          >
            <el-option v-for="city in cityOptions" :key="city" :label="city" :value="city" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input
            v-model="filterKeyword"
            placeholder="球馆名 / 地址 / 区域 / #ID"
            clearable
            style="width: 240px"
            @clear="handleFilterChange"
            @keyup.enter="handleFilterChange"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleFilterChange">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="venueList" stripe border v-loading="loading">
        <el-table-column prop="id" label="ID" width="90" />
        <el-table-column prop="name" label="球馆名称" min-width="160" show-overflow-tooltip />
        <el-table-column prop="city" label="城市" width="100" />
        <el-table-column prop="district" label="区域" width="100" />
        <el-table-column prop="address" label="详细地址" min-width="180" show-overflow-tooltip />
        <el-table-column label="提交人 ID" width="100" align="center">
          <template #default="{ row }">{{ row.owner_user_id || '-' }}</template>
        </el-table-column>
        <el-table-column label="定位" width="110" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.geo_source === 'on_site'" type="success">到店定位</el-tag>
            <el-tag v-else-if="row.geo_status === 1" type="info">已有坐标</el-tag>
            <el-tag v-else type="warning">无坐标</el-tag>
          </template>
        </el-table-column>
        <el-table-column
          v-if="filterStatus === 3"
          prop="reject_reason"
          label="拒绝原因"
          min-width="160"
          show-overflow-tooltip
        />
        <el-table-column prop="created_at" label="提交时间" width="170">
          <template #default="{ row }">{{ formatLocalDateTime(row.created_at) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 2" link type="success" @click="handleReview(row, 1)">
              通过
            </el-button>
            <el-button v-if="row.status === 2" link type="danger" @click="handleReview(row, 3)">
              拒绝
            </el-button>
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" @click="showDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </el-card>

    <venue-detail-dialog
      v-model="detailVisible"
      :venue="currentVenue"
      show-review-actions
      @edit="openEdit"
      @review="handleReview"
    />

    <venue-edit-dialog
      v-model="editVisible"
      :venue="editingVenue"
      @saved="handleEditSaved"
    />

    <el-dialog v-model="rejectVisible" :title="`拒绝「${rejectingVenue?.name || ''}」`" width="520px">
      <p class="reject-warning">原因会展示给提交用户，拒绝后不能在后台撤回。</p>
      <div class="reject-reasons">
        <el-check-tag
          v-for="reason in VENUE_REJECT_REASONS"
          :key="reason"
          :checked="selectedRejectReasons.includes(reason)"
          @change="rejectReason = toggleVenueRejectReason(rejectReason, reason)"
        >
          {{ reason }}
        </el-check-tag>
      </div>
      <el-input
        v-model="rejectReason"
        type="textarea"
        :rows="3"
        :maxlength="VENUE_REJECT_REASON_MAX_LENGTH"
        show-word-limit
        placeholder="请填写拒绝原因"
        aria-label="拒绝原因"
      />
      <template #footer>
        <el-button @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="rejecting" :disabled="!rejectReason.trim()" @click="submitReject">
          确认拒绝
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getVenueCities,
  getVenueList,
  getVenueRewardConfig,
  reviewVenue,
  type Venue,
  type VenueRewardConfig
} from '@/api/venue'
import { formatLocalDateTime } from '@/utils/datetime'
import {
  buildVenueApproveConfirmMessage,
  buildVenueListQueryParams,
  splitVenueRejectReason,
  toggleVenueRejectReason,
  VENUE_REJECT_REASON_MAX_LENGTH,
  VENUE_REJECT_REASONS
} from '@/utils/venue-form'
import VenueDetailDialog from './detail-dialog.vue'
import VenueEditDialog from './edit-dialog.vue'

const loading = ref(false)
const venueList = ref<Venue[]>([])
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const pendingCount = ref<number | null>(null)
const filterStatus = ref(2)
const filterCity = ref('')
const filterKeyword = ref('')
const cityOptions = ref<string[]>([])

const detailVisible = ref(false)
const currentVenue = ref<Venue | null>(null)
const editVisible = ref(false)
const editingVenue = ref<Venue | null>(null)
const rejectVisible = ref(false)
const rejecting = ref(false)
const rejectingVenue = ref<Venue | null>(null)
const rejectReason = ref('')
const selectedRejectReasons = computed(() => splitVenueRejectReason(rejectReason.value))

const hasActiveTextFilters = () => Boolean(filterCity.value.trim() || filterKeyword.value.trim())

const loadCities = async () => {
  try {
    const res = await getVenueCities()
    if (res.success) cityOptions.value = res.list
  } catch {
    // 城市下拉为辅助筛选项，失败时仍支持直接输入城市名筛选
  }
}

const refreshPendingCount = async () => {
  try {
    const res = await getVenueList(
      buildVenueListQueryParams({
        page: 1,
        pageSize: 1,
        scope: 'review',
        status: 2
      })
    )
    if (res.success) pendingCount.value = res.total
  } catch {
    // 计数刷新失败不影响主队列展示
  }
}

const fetchVenueList = async () => {
  loading.value = true
  try {
    const res = await getVenueList(
      buildVenueListQueryParams({
        page: page.value,
        pageSize: pageSize.value,
        scope: 'review',
        status: filterStatus.value,
        city: filterCity.value,
        keyword: filterKeyword.value
      })
    )
    if (res.success) {
      venueList.value = res.list
      total.value = res.total
      if (filterStatus.value === 2 && !hasActiveTextFilters()) {
        pendingCount.value = res.total
      }
    }
  } catch {
    // 请求层已统一弹出错误提示
  } finally {
    loading.value = false
  }
}

const handleFilterChange = () => {
  page.value = 1
  fetchVenueList()
}

const handleReset = () => {
  filterCity.value = ''
  filterKeyword.value = ''
  page.value = 1
  fetchVenueList()
}

const handleSizeChange = (val: number) => {
  pageSize.value = val
  page.value = 1
  fetchVenueList()
}

const handlePageChange = (val: number) => {
  page.value = val
  fetchVenueList()
}

const submitReview = async (venue: Venue, status: number, reason?: string) => {
  const res = await reviewVenue({ venue_id: venue.id, status, reject_reason: reason })
  if (res.success) {
    ElMessage.success(res.message || `审核${status === 1 ? '通过' : '拒绝'}成功`)
    detailVisible.value = false
    rejectVisible.value = false
    await fetchVenueList()
    if (filterStatus.value !== 2 || hasActiveTextFilters()) {
      void refreshPendingCount()
    }
  }
}

const openReject = (venue: Venue) => {
  rejectingVenue.value = venue
  rejectReason.value = venue.reject_reason || ''
  rejectVisible.value = true
}

const submitReject = async () => {
  const venue = rejectingVenue.value
  const reason = rejectReason.value.trim()
  if (!venue || !reason) return
  if (reason.length > VENUE_REJECT_REASON_MAX_LENGTH) {
    ElMessage.warning(`拒绝原因最多 ${VENUE_REJECT_REASON_MAX_LENGTH} 字`)
    return
  }

  rejecting.value = true
  try {
    await submitReview(venue, 3, reason)
  } catch {
    // 请求层已统一弹出错误提示
  } finally {
    rejecting.value = false
  }
}

const handleReview = async (venue: Venue, status: 1 | 3) => {
  if (status === 3) {
    openReject(venue)
    return
  }

  try {
    let rewardConfig: VenueRewardConfig | null = null
    try {
      const cfg = await getVenueRewardConfig()
      rewardConfig = cfg?.success ? cfg : null
    } catch {
      rewardConfig = null
    }

    await ElMessageBox.confirm(
      buildVenueApproveConfirmMessage(venue.name, rewardConfig),
      '确认审核',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'success'
      }
    )

    await submitReview(venue, status)
  } catch {
    // 取消确认框或请求层已提示错误
  }
}

const showDetail = (venue: Venue) => {
  currentVenue.value = venue
  detailVisible.value = true
}

const openEdit = (venue: Venue) => {
  editingVenue.value = venue
  editVisible.value = true
}

const handleEditSaved = () => {
  fetchVenueList()
}

onMounted(() => {
  void loadCities()
  fetchVenueList()
})
</script>

<style scoped lang="scss">
.venue-review-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.filters {
  margin-bottom: 4px;
}

.pagination {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}

.reject-warning {
  margin: 0 0 12px;
  color: var(--el-text-color-secondary);
}

.reject-reasons {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
</style>
