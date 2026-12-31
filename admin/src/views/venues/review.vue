<template>
  <div class="venue-review-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>球馆审核</span>
          <div class="header-filters">
            <el-select v-model="filterStatus" placeholder="审核状态" clearable @change="handleFilterChange">
              <el-option label="全部" :value="-1" />
              <el-option label="待审核" :value="2" />
              <el-option label="已发布" :value="1" />
              <el-option label="已拒绝" :value="3" />
              <el-option label="隐藏" :value="0" />
            </el-select>
            <el-button @click="importVisible = true">导入 Excel</el-button>
            <el-button type="primary" @click="openCreate">新增球馆</el-button>
          </div>
        </div>
      </template>

      <el-table :data="venueList" stripe border v-loading="loading">
        <el-table-column type="index" width="60" label="序号" />
        <el-table-column prop="name" label="球馆名称" min-width="150" />
        <el-table-column prop="city" label="城市" width="100" />
        <el-table-column prop="district" label="区域" width="100" />
        <el-table-column prop="address" label="详细地址" min-width="140" show-overflow-tooltip />
        <el-table-column prop="table_count" label="球桌数" width="70" align="center" />
        <el-table-column prop="status" label="状态" width="150">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)">
              {{ getStatusLabel(row.status) }}
            </el-tag>
            <el-tag v-if="row.status === 1 && row.geo_status !== 1" type="warning" class="no-location-tag">无坐标</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="created_at" label="提交时间" width="170">
          <template #default="{ row }">{{ formatLocalDateTime(row.created_at) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 2"
              link
              type="success"
              @click="handleReview(row, 1)"
            >
              通过
            </el-button>
            <el-button
              v-if="row.status === 2"
              link
              type="danger"
              @click="handleReview(row, 3)"
            >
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

    <el-dialog v-model="detailVisible" title="球馆详情" width="640px">
      <el-descriptions :column="2" border v-if="currentVenue">
        <el-descriptions-item label="球馆名称" :span="2">{{ currentVenue.name }}</el-descriptions-item>
        <el-descriptions-item label="提交人 ID">{{ currentVenue.owner_user_id || '-' }}</el-descriptions-item>
        <el-descriptions-item label="城市">{{ currentVenue.city }}</el-descriptions-item>
        <el-descriptions-item label="区域">{{ currentVenue.district || '-' }}</el-descriptions-item>
        <el-descriptions-item label="详细地址" :span="2">{{ currentVenue.address }}</el-descriptions-item>
        <el-descriptions-item label="经纬度">
          {{ currentVenue.latitude && currentVenue.longitude ? `${currentVenue.latitude}, ${currentVenue.longitude}` : '-' }}
          <el-tag v-if="currentVenue.geo_source === 'on_site'" type="success" size="small">到店定位</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="联系电话">{{ currentVenue.phone || '-' }}</el-descriptions-item>
        <el-descriptions-item label="球桌数量">{{ currentVenue.table_count || 0 }}</el-descriptions-item>
        <el-descriptions-item label="营业时间">{{ currentVenue.business_hours || '-' }}</el-descriptions-item>
        <el-descriptions-item label="价格区间">{{ currentVenue.price_range || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="getStatusType(currentVenue.status)">
            {{ getStatusLabel(currentVenue.status) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="拒绝原因">{{ currentVenue.reject_reason || '-' }}</el-descriptions-item>
        <el-descriptions-item label="提交时间">{{ formatLocalDateTime(currentVenue.created_at) }}</el-descriptions-item>
        <el-descriptions-item label="简介" :span="2">{{ currentVenue.description || '-' }}</el-descriptions-item>
        <el-descriptions-item label="球馆图片" :span="2">
          <div v-if="detailImages.length > 0" class="image-preview-list">
            <el-image
              v-for="(url, idx) in detailImages"
              :key="idx"
              :src="url"
              :preview-src-list="detailImages"
              :initial-index="idx"
              fit="cover"
              class="preview-thumb"
            />
          </div>
          <span v-else>-</span>
        </el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button
          v-if="currentVenue"
          type="primary"
          plain
          @click="openEditFromDetail"
        >
          编辑资料
        </el-button>
        <el-button
          v-if="currentVenue && currentVenue.status === 2"
          type="success"
          @click="handleDialogReview(1)"
        >
          审核通过
        </el-button>
        <el-button
          v-if="currentVenue && currentVenue.status === 2"
          type="danger"
          @click="handleDialogReview(3)"
        >
          审核拒绝
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editVisible" :title="editForm.venue_id ? '编辑球馆资料' : '新增球馆'" width="680px" destroy-on-close>
      <el-form :model="editForm" label-width="96px">
        <el-form-item label="球馆名称" required>
          <el-input v-model="editForm.name" maxlength="128" placeholder="请输入球馆名称" />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="城市" required>
              <el-input v-model="editForm.city" maxlength="64" placeholder="如：深圳市" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="区域">
              <el-input v-model="editForm.district" maxlength="64" placeholder="如：南山区" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="详细地址" required>
          <el-input v-model="editForm.address" maxlength="256" placeholder="请输入详细街道门牌地址" />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="纬度">
              <el-input-number v-model="editForm.latitude" :precision="6" :step="0.0001" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="经度">
              <el-input-number v-model="editForm.longitude" :precision="6" :step="0.0001" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
        <div class="form-hint">
          GCJ-02 坐标系；{{ editForm.venue_id ? '填 0 表示暂不录入精确坐标。' : '填 0 表示没有坐标，用户端不显示该球馆。' }}
        </div>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="联系电话">
              <el-input v-model="editForm.phone" maxlength="32" placeholder="选填，如座机或手机号" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="球桌数量">
              <el-input-number v-model="editForm.table_count" :min="0" :max="1000" :step="1" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="营业时间">
              <el-input v-model="editForm.business_hours" maxlength="128" placeholder="如：10:00-02:00" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="价格区间">
              <el-input v-model="editForm.price_range" maxlength="64" placeholder="如：38-68 元/小时" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="上架状态">
          <template v-if="editForm.originalStatus === 0 || editForm.originalStatus === 1">
            <el-radio-group v-model="editForm.status">
              <el-radio :value="1">已发布</el-radio>
              <el-radio :value="0">隐藏</el-radio>
            </el-radio-group>
          </template>
          <template v-else>
            <el-tag :type="getStatusType(editForm.originalStatus)">
              {{ getStatusLabel(editForm.originalStatus) }}
            </el-tag>
            <span class="status-readonly-tip">
              {{ editForm.originalStatus === 2 ? '审核通过后可调整' : '已拒绝，不可修改' }}
            </span>
          </template>
        </el-form-item>
        <el-form-item label="球馆图片">
          <el-input
            v-model="editForm.imagesText"
            type="textarea"
            :rows="3"
            placeholder="每行填写一张图片 URL（https:// 或 / 开头），最多 9 张"
          />
          <div v-if="previewEditImages.length > 0" class="image-preview-list edit-preview-list">
            <el-image
              v-for="(url, idx) in previewEditImages"
              :key="idx"
              :src="url"
              :preview-src-list="previewEditImages"
              :initial-index="idx"
              fit="cover"
              class="preview-thumb"
            />
          </div>
        </el-form-item>
        <el-form-item label="球馆简介">
          <el-input
            v-model="editForm.description"
            type="textarea"
            :rows="3"
            maxlength="2000"
            show-word-limit
            placeholder="选填，介绍球馆环境、台泥配置、特色活动等"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingEdit" @click="submitEdit">保存资料</el-button>
      </template>
    </el-dialog>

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

    <venue-import-dialog v-model="importVisible" @imported="showLatest" />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  batchCreateVenues,
  getVenueList,
  getVenueRewardConfig,
  reviewVenue,
  updateVenue,
  type Venue,
  type VenueRewardConfig
} from '@/api/venue'
import { formatLocalDateTime } from '@/utils/datetime'
import {
  buildVenueApproveConfirmMessage,
  buildVenueCreateItem,
  buildVenueUpdatePayload,
  createEmptyVenueForm,
  parseImageLines,
  parseVenueImages,
  splitVenueRejectReason,
  toggleVenueRejectReason,
  validateVenueEditForm,
  venueToEditForm,
  VENUE_REJECT_REASON_MAX_LENGTH,
  VENUE_REJECT_REASONS,
  type VenueEditForm
} from '@/utils/venue-form'
import VenueImportDialog from './import-dialog.vue'

const loading = ref(false)
const venueList = ref<Venue[]>([])
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const filterStatus = ref(-1)
const detailVisible = ref(false)
const currentVenue = ref<Venue | null>(null)
const editVisible = ref(false)
const savingEdit = ref(false)
const importVisible = ref(false)
const rejectVisible = ref(false)
const rejecting = ref(false)
const rejectingVenue = ref<Venue | null>(null)
const rejectReason = ref('')
const selectedRejectReasons = computed(() => splitVenueRejectReason(rejectReason.value))
const editForm = ref<VenueEditForm>(createEmptyVenueForm())

const detailImages = computed(() => parseVenueImages(currentVenue.value?.images))
const previewEditImages = computed(() => parseImageLines(editForm.value.imagesText).filter((url) => /^(https?:\/\/|\/)/.test(url)))

const statusMap: Record<number, { label: string; type: 'success' | 'warning' | 'danger' | 'info' }> = {
  0: { label: '隐藏', type: 'info' },
  1: { label: '已发布', type: 'success' },
  2: { label: '待审核', type: 'warning' },
  3: { label: '已拒绝', type: 'danger' }
}

const getStatusLabel = (status: number) => statusMap[status]?.label || '未知'
const getStatusType = (status: number): 'success' | 'warning' | 'danger' | 'info' => statusMap[status]?.type || 'info'

const fetchVenueList = async () => {
  loading.value = true
  try {
    const params: Record<string, number> = {
      page: page.value,
      page_size: pageSize.value
    }
    if (filterStatus.value !== -1) {
      params.status = filterStatus.value
    }

    const res = await getVenueList(params)
    if (res.success) {
      venueList.value = res.list
      total.value = res.total
    }
  } catch (error: any) {
    ElMessage.error(error.message || '获取球馆列表失败')
  } finally {
    loading.value = false
  }
}

const handleFilterChange = () => {
  page.value = 1
  fetchVenueList()
}

const handleSizeChange = (val: number) => {
  pageSize.value = val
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
    fetchVenueList()
  } else {
    ElMessage.error(res.message || '操作失败')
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
  } catch (error: any) {
    ElMessage.error(error.message || '操作失败')
  } finally {
    rejecting.value = false
  }
}

const handleReview = async (venue: Venue, status: number) => {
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
  } catch (error: any) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(error.message || '操作失败')
    }
  }
}

const handleDialogReview = (status: number) => {
  if (!currentVenue.value) return
  handleReview(currentVenue.value, status)
}

const showDetail = (venue: Venue) => {
  currentVenue.value = venue
  detailVisible.value = true
}

const openEdit = (venue: Venue) => {
  editForm.value = venueToEditForm(venue)
  editVisible.value = true
}

const openCreate = () => {
  editForm.value = createEmptyVenueForm()
  editVisible.value = true
}

// 新录入的球馆排在最前面，回到第一页并清掉筛选才能看到
const showLatest = () => {
  filterStatus.value = -1
  page.value = 1
  fetchVenueList()
}

const openEditFromDetail = () => {
  if (!currentVenue.value) return
  const target = currentVenue.value
  detailVisible.value = false
  openEdit(target)
}

const submitCreate = async () => {
  savingEdit.value = true
  try {
    const res = await batchCreateVenues({ status: editForm.value.status, venues: [buildVenueCreateItem(editForm.value)] })
    if (res.failures.length > 0) {
      ElMessage.error(res.failures[0].message)
      return
    }
    ElMessage.success('球馆已录入')
    editVisible.value = false
    showLatest()
  } catch {
    // 请求层已提示原因，保留表单内容方便重试
  } finally {
    savingEdit.value = false
  }
}

const submitEdit = async () => {
  if (savingEdit.value) return
  const errorMessage = validateVenueEditForm(editForm.value)
  if (errorMessage) {
    ElMessage.warning(errorMessage)
    return
  }
  if (!editForm.value.venue_id) {
    await submitCreate()
    return
  }

  savingEdit.value = true
  try {
    const res = await updateVenue(buildVenueUpdatePayload(editForm.value))
    if (res.success) {
      ElMessage.success(res.message || '球馆资料已更新')
      editVisible.value = false
      fetchVenueList()
    } else {
      ElMessage.error(res.message || '保存失败')
    }
  } catch (error: any) {
    ElMessage.error(error.message || '保存失败')
  } finally {
    savingEdit.value = false
  }
}

onMounted(() => {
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

.header-filters {
  display: flex;
  gap: 12px;

  .el-select {
    width: 140px;
  }

  .el-button + .el-button {
    margin-left: 0;
  }
}

.pagination {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}

.no-location-tag {
  margin-left: 6px;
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

.form-hint {
  margin: -6px 0 14px 96px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.status-readonly-tip {
  margin-left: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.image-preview-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.edit-preview-list {
  margin-top: 8px;
}

.preview-thumb {
  width: 68px;
  height: 68px;
  border-radius: 6px;
  border: 1px solid var(--el-border-color-lighter);
}
</style>
