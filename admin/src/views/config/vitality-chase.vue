<template>
  <div class="vitality-chase-config-page">
    <el-card class="config-card">
      <template #header>
        <div class="card-header">
          <div>
            <span>活力值与追分值配置</span>
            <div class="card-subtitle">控制排位活力值门槛、复活卡发放、追分值开关、赛季奖励与会员兑换档位。</div>
          </div>
          <div v-if="config.updated_at" class="update-meta">最近更新：{{ formatLocalDateTime(config.updated_at) }}</div>
        </div>
      </template>

      <el-form :model="config" label-width="150px" v-loading="loading">
        <div class="config-section-title">功能开关与上线时间</div>
        <div class="config-grid">
          <el-form-item label="活力值门槛开关">
            <el-switch v-model="config.vitality_gate_enabled" />
          </el-form-item>
          <el-form-item label="活力值上线时间">
            <el-input
              v-model="config.vitality_gate_effective_at"
              placeholder="RFC3339，留空表示立即生效，如 2026-12-10T00:00:00+08:00"
              clearable
            />
          </el-form-item>
          <el-form-item label="追分值开关">
            <el-switch v-model="config.chase_points_enabled" />
          </el-form-item>
          <el-form-item label="追分值上线时间">
            <el-input
              v-model="config.chase_points_effective_at"
              placeholder="RFC3339，留空表示立即生效，如 2026-12-10T00:00:00+08:00"
              clearable
            />
          </el-form-item>
        </div>

        <el-divider />
        <div class="config-section-title">活力值与复活卡</div>
        <div class="config-grid">
          <el-form-item label="每日活力上限">
            <el-input-number v-model="config.max_vitality" :min="1" :max="50" />
          </el-form-item>
          <el-form-item label="会员每日复活卡">
            <el-switch v-model="config.member_daily_card_enabled" />
          </el-form-item>
          <el-form-item label="连续签到发卡天数">
            <el-input-number v-model="config.checkin_streak_days" :min="1" :max="30" />
          </el-form-item>
          <el-form-item label="签到卡有效天数">
            <el-input-number v-model="config.checkin_card_valid_days" :min="1" :max="30" />
          </el-form-item>
        </div>

        <el-divider />
        <div class="config-section-title">核验与赛季追分值奖励</div>
        <div class="config-grid">
          <el-form-item label="凭证上传时限(小时)">
            <el-input-number v-model="config.voucher_upload_deadline_hours" :min="1" :max="168" />
          </el-form-item>
          <el-form-item label="原图保留天数">
            <el-input-number v-model="config.voucher_retention_days" :min="1" :max="365" />
          </el-form-item>
          <el-form-item label="赛季达标奖励">
            <el-input-number v-model="config.season_qualified_reward" :min="0" :max="999999" />
          </el-form-item>
          <el-form-item label="赛季第1名奖励">
            <el-input-number v-model="config.season_rank1_reward" :min="0" :max="999999" />
          </el-form-item>
          <el-form-item label="赛季第2名奖励">
            <el-input-number v-model="config.season_rank2_reward" :min="0" :max="999999" />
          </el-form-item>
          <el-form-item label="赛季第3名奖励">
            <el-input-number v-model="config.season_rank3_reward" :min="0" :max="999999" />
          </el-form-item>
          <el-form-item label="赛季第4-10名奖励">
            <el-input-number v-model="config.season_rank4_to_10_reward" :min="0" :max="999999" />
          </el-form-item>
        </div>

        <el-divider />
        <div class="section-row">
          <div class="config-section-title">会员兑换档位</div>
          <el-button size="small" type="primary" plain @click="addTier">新增档位</el-button>
        </div>
        <el-alert
          type="warning"
          :closable="false"
          show-icon
          class="redline-alert"
          title="定价红线：1 追分值对应的权益价值应明显低于产生该追分值所需的一场真实开台成本，防止刷分套利。"
        />
        <el-table :data="config.redeem_tiers" border style="width: 100%">
          <el-table-column label="档位编码" width="160">
            <template #default="{ row }">
              <el-input v-model="row.code" placeholder="如 vip_7d" />
            </template>
          </el-table-column>
          <el-table-column label="展示名称" min-width="160">
            <template #default="{ row }">
              <el-input v-model="row.name" placeholder="如 7天会员" />
            </template>
          </el-table-column>
          <el-table-column label="消耗追分值" width="170">
            <template #default="{ row }">
              <el-input-number v-model="row.points_cost" :min="1" :max="999999" />
            </template>
          </el-table-column>
          <el-table-column label="会员天数" width="170">
            <template #default="{ row }">
              <el-input-number v-model="row.member_days" :min="1" :max="3650" />
            </template>
          </el-table-column>
          <el-table-column label="启用" width="90" align="center">
            <template #default="{ row }">
              <el-switch v-model="row.enabled" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="90" align="center">
            <template #default="{ $index }">
              <el-button
                link
                type="danger"
                :disabled="config.redeem_tiers.length <= 1"
                @click="removeTier($index)"
              >
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="form-actions">
          <el-button @click="loadConfig">重载配置</el-button>
          <el-button type="primary" :loading="saving" @click="saveConfig">保存配置</el-button>
        </div>
      </el-form>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  createDefaultVitalityChaseConfig,
  getVitalityChaseConfig,
  updateVitalityChaseConfig,
  type VitalityChaseConfig
} from '@/api/vitality-chase'
import { validateVitalityChaseConfig } from '@/utils/vitality-chase-config'
import { formatLocalDateTime } from '@/utils/datetime'

const loading = ref(false)
const saving = ref(false)
const config = ref<VitalityChaseConfig>(createDefaultVitalityChaseConfig())

const loadConfig = async () => {
  loading.value = true
  try {
    config.value = await getVitalityChaseConfig()
  } finally {
    loading.value = false
  }
}

const addTier = () => {
  config.value.redeem_tiers.push({
    code: `vip_tier_${config.value.redeem_tiers.length + 1}`,
    name: '新兑换档位',
    points_cost: 300,
    member_days: 7,
    enabled: true
  })
}

const removeTier = (index: number) => {
  if (config.value.redeem_tiers.length <= 1) return
  config.value.redeem_tiers.splice(index, 1)
}

const saveConfig = async () => {
  const errMsg = validateVitalityChaseConfig(config.value)
  if (errMsg) {
    ElMessage.warning(errMsg)
    return
  }
  saving.value = true
  try {
    await updateVitalityChaseConfig(config.value)
    ElMessage.success('保存成功')
    await loadConfig()
  } finally {
    saving.value = false
  }
}

onMounted(loadConfig)
</script>

<style scoped lang="scss">
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
}
.card-subtitle {
  margin-top: 4px;
  font-size: 13px;
  color: #909399;
}
.update-meta {
  font-size: 12px;
  color: #909399;
}
.config-section-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 14px;
}
.config-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(280px, 1fr));
  gap: 8px 24px;
}
.section-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.redline-alert {
  margin-bottom: 14px;
}
.form-actions {
  margin-top: 24px;
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}
</style>
