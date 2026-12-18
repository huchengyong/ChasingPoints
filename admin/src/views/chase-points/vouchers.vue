<template>
  <div class="vouchers-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>开台订单凭证核验队列</span>
          <div class="filter-bar">
            <el-select v-model="filters.status" placeholder="状态" clearable style="width: 120px" @change="handleSearch">
              <el-option label="待审核" value="pending" />
              <el-option label="已通过" value="approved" />
              <el-option label="已驳回" value="rejected" />
            </el-select>
            <el-select v-model="filters.suspicious" style="width: 120px" @change="handleSearch">
              <el-option label="全部风控" :value="-1" />
              <el-option label="仅可疑" :value="1" />
              <el-option label="仅正常" :value="0" />
            </el-select>
            <el-input v-model="filters.user_id" placeholder="用户ID" clearable style="width: 120px" @keyup.enter="handleSearch" />
            <el-input v-model="filters.order_no" placeholder="订单号" clearable style="width: 160px" @keyup.enter="handleSearch" />
            <el-button type="primary" @click="handleSearch">查询</el-button>
          </div>
        </div>
      </template>

      <el-table :data="list" v-loading="loading" border>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column label="用户" width="150">
          <template #default="{ row }">
            <div>{{ row.nickname || '-' }}</div>
            <div class="sub-text">ID: {{ row.user_id }}</div>
          </template>
        </el-table-column>
        <el-table-column label="球馆 / 订单" min-width="200">
          <template #default="{ row }">
            <div>{{ row.venue_name || '未填球馆' }}</div>
            <div class="sub-text">订单号: {{ row.order_no || '未填' }} · {{ row.biz_date }}</div>
          </template>
        </el-table-column>
        <el-table-column label="关联对局与追分" min-width="180">
          <template #default="{ row }">
            <div>共 +{{ row.total_points }} 追分值</div>
            <div class="sub-text">主对局 #{{ row.match_id }}（{{ row.grants?.length || 0 }} 笔）</div>
          </template>
        </el-table-column>
        <el-table-column label="截图" width="140">
          <template #default="{ row }">
            <span v-if="row.images_purged" class="sub-text">已过期清理</span>
            <div v-else class="thumb-row">
              <el-image
                v-for="(url, idx) in row.image_urls"
                :key="idx"
                :src="url"
                :preview-src-list="row.image_urls"
                :initial-index="Number(idx)"
                preview-teleported
                fit="cover"
                class="thumb-img"
              />
            </div>
          </template>
        </el-table-column>
        <el-table-column label="风控与状态" width="160">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">{{ formatVoucherStatusLabel(row.status) }}</el-tag>
            <el-tag v-if="row.suspicious" type="danger" size="small" style="margin-left: 6px">可疑</el-tag>
            <div v-if="row.suspicious_reasons" class="danger-sub">{{ formatSuspiciousReasons(row.suspicious_reasons) }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="created_at" label="提交时间" width="180">
          <template #default="{ row }">{{ formatLocalDateTime(row.created_at) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button v-if="row.status === 'pending'" link type="success" @click="handleApprove(row)">通过</el-button>
            <el-button v-if="row.status === 'pending'" link type="danger" @click="handleReject(row)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="loadData"
        />
      </div>
    </el-card>

    <el-dialog v-model="detailVisible" title="核验凭证详情" width="680px">
      <template v-if="currentItem">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="凭证ID">{{ currentItem.id }}</el-descriptions-item>
          <el-descriptions-item label="提交用户">{{ currentItem.nickname }} ({{ currentItem.user_id }})</el-descriptions-item>
          <el-descriptions-item label="球馆名称">{{ currentItem.venue_name || '-' }}</el-descriptions-item>
          <el-descriptions-item label="订单号">{{ currentItem.order_no || '-' }}</el-descriptions-item>
          <el-descriptions-item label="订单开始">{{ formatLocalDateTime(currentItem.order_start_at) }}</el-descriptions-item>
          <el-descriptions-item label="订单结束">{{ formatLocalDateTime(currentItem.order_end_at) }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ formatVoucherStatusLabel(currentItem.status) }}</el-descriptions-item>
          <el-descriptions-item label="可疑提示">{{ formatSuspiciousReasons(currentItem.suspicious_reasons || '') || '无' }}</el-descriptions-item>
          <el-descriptions-item v-if="currentItem.reject_reason" label="驳回原因" :span="2">{{ currentItem.reject_reason }}</el-descriptions-item>
        </el-descriptions>

        <div class="section-heading">关联对局明细</div>
        <el-table :data="currentItem.grants" size="small" border>
          <el-table-column prop="match_id" label="对局ID" width="90" />
          <el-table-column prop="opponent_name" label="对手" />
          <el-table-column prop="points" label="追分值" width="90" />
          <el-table-column label="追分线变化" width="140">
            <template #default="{ row }">{{ row.chase_line_before }} → {{ row.chase_line_after }}</template>
          </el-table-column>
          <el-table-column prop="status" label="状态" width="130" />
        </el-table>

        <div class="section-heading">开台订单截图</div>
        <div v-if="currentItem.images_purged" class="sub-text">原图已超过保留期并清理</div>
        <div v-else class="preview-grid">
          <el-image
            v-for="(url, idx) in currentItem.image_urls"
            :key="idx"
            :src="url"
            :preview-src-list="currentItem.image_urls"
            :initial-index="idx"
            fit="contain"
            class="preview-img"
          />
        </div>
      </template>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button v-if="currentItem?.status === 'pending'" type="danger" @click="handleReject(currentItem!)">驳回</el-button>
        <el-button v-if="currentItem?.status === 'pending'" type="success" @click="handleApprove(currentItem!)">通过入账</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  listAdminChaseVouchers,
  reviewAdminChaseVoucher,
  type AdminChaseVoucherItem
} from '@/api/vitality-chase'
import { formatSuspiciousReasons, formatVoucherStatusLabel } from '@/utils/vitality-chase-config'
import { formatLocalDateTime } from '@/utils/datetime'

const loading = ref(false)
const list = ref<AdminChaseVoucherItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const detailVisible = ref(false)
const currentItem = ref<AdminChaseVoucherItem | null>(null)

const filters = reactive({
  status: 'pending',
  suspicious: -1,
  user_id: '',
  order_no: ''
})

const statusTagType = (status: string) => {
  if (status === 'approved') return 'success'
  if (status === 'rejected') return 'danger'
  return 'warning'
}

const loadData = async () => {
  loading.value = true
  try {
    const uid = Number(filters.user_id)
    const res = await listAdminChaseVouchers({
      page: page.value,
      page_size: pageSize.value,
      status: filters.status || undefined,
      suspicious: filters.suspicious,
      user_id: Number.isFinite(uid) && uid > 0 ? uid : undefined,
      order_no: filters.order_no.trim() || undefined
    })
    list.value = res.list || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}

const handleSearch = () => {
  page.value = 1
  loadData()
}

const openDetail = (row: AdminChaseVoucherItem) => {
  currentItem.value = row
  detailVisible.value = true
}

const handleApprove = async (row: AdminChaseVoucherItem) => {
  await ElMessageBox.confirm(`确认通过凭证 #${row.id} 并向用户发放 +${row.total_points} 追分值？`, '通过确认', {
    type: 'warning'
  })
  await reviewAdminChaseVoucher({ voucher_id: row.id, action: 'approve' })
  ElMessage.success('核验通过，已入账')
  detailVisible.value = false
  await loadData()
}

const handleReject = async (row: AdminChaseVoucherItem) => {
  const { value } = await ElMessageBox.prompt('请输入驳回原因（用户将在战报页看到该原因）', '驳回凭证', {
    confirmButtonText: '确认驳回',
    cancelButtonText: '取消',
    inputPattern: /\S+/,
    inputErrorMessage: '驳回必须填写原因'
  })
  await reviewAdminChaseVoucher({ voucher_id: row.id, action: 'reject', reject_reason: value.trim() })
  ElMessage.success('已驳回，对应待核验追分值已作废')
  detailVisible.value = false
  await loadData()
}

onMounted(loadData)
</script>

<style scoped lang="scss">
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.filter-bar {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}
.sub-text {
  font-size: 12px;
  color: #909399;
}
.danger-sub {
  font-size: 12px;
  color: #f56c6c;
  margin-top: 4px;
}
.thumb-row {
  display: flex;
  gap: 4px;
}
.thumb-img {
  width: 36px;
  height: 36px;
  border-radius: 4px;
}
.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
.section-heading {
  margin: 16px 0 8px;
  font-weight: 600;
  color: #303133;
}
.preview-grid {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}
.preview-img {
  width: 180px;
  height: 180px;
  border: 1px solid #ebeef5;
  border-radius: 6px;
}
</style>
