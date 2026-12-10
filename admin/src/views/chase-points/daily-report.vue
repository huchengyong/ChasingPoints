<template>
  <div class="daily-report-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>活力值与追分值日报及风控统计</span>
          <div class="filter-bar">
            <el-date-picker
              v-model="dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              :clearable="false"
            />
            <el-button type="primary" @click="loadReport">查询</el-button>
          </div>
        </div>
      </template>

      <div class="kpi-grid" v-loading="loading">
        <div class="kpi-card">
          <div class="kpi-label">全站可用流通余额</div>
          <div class="kpi-value">{{ (report?.circulating_available_total || 0).toLocaleString() }}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">全站待核验余额</div>
          <div class="kpi-value">{{ (report?.circulating_pending_total || 0).toLocaleString() }}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">近14天掉分超300人数</div>
          <div class="kpi-value danger">{{ (report?.season_end_drop_over_300_users || 0).toLocaleString() }}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">异常复用订单数</div>
          <div class="kpi-value warning">{{ (report?.reused_orders?.length || 0).toLocaleString() }}</div>
        </div>
      </div>

      <div class="section-heading">每日活力与追分值汇总</div>
      <el-table :data="report?.rows || []" border size="small">
        <el-table-column prop="biz_date" label="业务日" width="120" />
        <el-table-column prop="depleted_users" label="活力耗尽人数" />
        <el-table-column prop="cards_issued" label="复活卡发放" />
        <el-table-column prop="cards_used" label="复活卡使用" />
        <el-table-column prop="pending_points_issued" label="新产生待核验追分" />
        <el-table-column prop="approved_points" label="核验/赛季入账追分" />
        <el-table-column prop="invalidated_points" label="驳回/超时作废追分" />
        <el-table-column prop="redeemed_points" label="兑换消耗追分" />
      </el-table>

      <div class="section-heading">同订单复用风控清单（Top 20）</div>
      <el-table :data="report?.reused_orders || []" border size="small">
        <el-table-column prop="order_no" label="订单号" min-width="180" />
        <el-table-column prop="venue_name" label="球馆名称" min-width="180" />
        <el-table-column prop="reuse_count" label="提交次数" width="120" />
        <el-table-column prop="user_count" label="涉及人数" width="120" />
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getAdminVitalityChaseDailyReport, type AdminVitalityChaseDailyReportResp } from '@/api/vitality-chase'

const formatDate = (d: Date) => {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

const today = new Date()
const weekAgo = new Date(today.getTime() - 6 * 86400 * 1000)

const dateRange = ref<[string, string]>([formatDate(weekAgo), formatDate(today)])
const loading = ref(false)
const report = ref<AdminVitalityChaseDailyReportResp | null>(null)

const loadReport = async () => {
  loading.value = true
  try {
    report.value = await getAdminVitalityChaseDailyReport({
      start_date: dateRange.value[0],
      end_date: dateRange.value[1]
    })
  } finally {
    loading.value = false
  }
}

onMounted(loadReport)
</script>

<style scoped lang="scss">
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.filter-bar {
  display: flex;
  gap: 8px;
  align-items: center;
}
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(160px, 1fr));
  gap: 14px;
  margin-bottom: 18px;
}
.kpi-card {
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 14px 16px;
  background: #fafafa;
}
.kpi-label {
  font-size: 12px;
  color: #909399;
}
.kpi-value {
  margin-top: 6px;
  font-size: 24px;
  font-weight: 700;
  color: #303133;
  &.danger {
    color: #f56c6c;
  }
  &.warning {
    color: #e6a23c;
  }
}
.section-heading {
  margin: 18px 0 10px;
  font-weight: 600;
  color: #303133;
}
</style>
