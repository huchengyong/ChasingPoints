<template>
  <div class="chase-users-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>用户活力值与追分值查询与操作</span>
          <div class="search-bar">
            <el-input v-model="userIdInput" placeholder="输入用户ID" style="width: 180px" @keyup.enter="handleQuery" />
            <el-button type="primary" @click="handleQuery">查询用户</el-button>
            <el-button type="warning" plain @click="openVoidDialog">对局作废冲正</el-button>
          </div>
        </div>
      </template>

      <div v-if="!detail" class="empty-tip">请输入用户 ID 查询其活力值、复活卡包与追分值流水。</div>

      <template v-else>
        <el-descriptions :column="3" border>
          <el-descriptions-item label="用户">{{ detail.nickname }} (ID: {{ detail.user_id }})</el-descriptions-item>
          <el-descriptions-item label="会员状态">
            <el-tag :type="detail.is_member ? 'warning' : 'info'" size="small">
              {{ detail.is_member ? '有效会员' : '非会员' }}
            </el-tag>
            <span v-if="detail.member_expires_at" class="sub-text"> 到期 {{ formatLocalDateTime(detail.member_expires_at) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="当前活力值">{{ detail.current_vitality }} / {{ detail.max_vitality }}</el-descriptions-item>
          <el-descriptions-item label="可用追分值">{{ detail.available_points }}</el-descriptions-item>
          <el-descriptions-item label="待核验追分值">{{ detail.pending_points }}</el-descriptions-item>
          <el-descriptions-item label="账户风控状态">
            <el-tag :type="detail.frozen ? 'danger' : 'success'" size="small">
              {{ detail.frozen ? '已冻结' : '正常' }}
            </el-tag>
            <span v-if="detail.frozen_reason" class="sub-text">（{{ detail.frozen_reason }}）</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="action-bar">
          <el-button type="primary" @click="openAdjustDialog">手工调整追分值</el-button>
          <el-button :type="detail.frozen ? 'success' : 'danger'" @click="handleToggleFreeze">
            {{ detail.frozen ? '解冻追分账户' : '冻结追分账户' }}
          </el-button>
        </div>

        <div class="section-heading">追分值流水</div>
        <el-table :data="detail.logs" border size="small" v-loading="loading">
          <el-table-column prop="id" label="ID" width="80" />
          <el-table-column label="业务类型" width="180">
            <template #default="{ row }">{{ formatChaseBizTypeLabel(row.biz_type) }}</template>
          </el-table-column>
          <el-table-column label="可用变动" width="110">
            <template #default="{ row }">
              <span :class="row.available_change >= 0 ? 'pos-num' : 'neg-num'">
                {{ row.available_change > 0 ? `+${row.available_change}` : row.available_change }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="待核验变动" width="110">
            <template #default="{ row }">{{ row.pending_change > 0 ? `+${row.pending_change}` : row.pending_change }}</template>
          </el-table-column>
          <el-table-column label="变动后(可用/待核)" width="150">
            <template #default="{ row }">{{ row.available_after }} / {{ row.pending_after }}</template>
          </el-table-column>
          <el-table-column prop="match_id" label="对局ID" width="90" />
          <el-table-column prop="remark" label="备注" min-width="200" />
          <el-table-column prop="created_at" label="时间" width="180">
            <template #default="{ row }">{{ formatLocalDateTime(row.created_at) }}</template>
          </el-table-column>
        </el-table>

        <div class="pagination-wrap">
          <el-pagination
            v-model:current-page="page"
            :page-size="20"
            :total="detail.log_total"
            layout="total, prev, pager, next"
            @current-change="loadUser"
          />
        </div>

        <div class="section-heading">复活卡包（最近 50 张）</div>
        <el-table :data="detail.cards" border size="small">
          <el-table-column prop="id" label="卡ID" width="80" />
          <el-table-column prop="card_type" label="类型" width="140" />
          <el-table-column prop="source_key" label="来源键" width="160" />
          <el-table-column prop="status" label="状态" width="100" />
          <el-table-column prop="expires_at" label="过期时间">
            <template #default="{ row }">{{ formatLocalDateTime(row.expires_at) }}</template>
          </el-table-column>
          <el-table-column prop="used_at" label="使用时间">
            <template #default="{ row }">{{ formatLocalDateTime(row.used_at) }}</template>
          </el-table-column>
        </el-table>

        <div class="section-heading">会员兑换记录（最近 50 条）</div>
        <el-table :data="detail.redemptions || []" border size="small">
          <el-table-column prop="id" label="记录ID" width="80" />
          <el-table-column prop="tier_name" label="兑换档位" width="140" />
          <el-table-column prop="points_cost" label="消耗追分值" width="110" />
          <el-table-column prop="member_days" label="增加天数" width="100" />
          <el-table-column prop="member_expires_before" label="兑换前到期" min-width="160">
            <template #default="{ row }">{{ formatLocalDateTime(row.member_expires_before) }}</template>
          </el-table-column>
          <el-table-column prop="member_expires_after" label="兑换后到期" min-width="160">
            <template #default="{ row }">{{ formatLocalDateTime(row.member_expires_after) }}</template>
          </el-table-column>
          <el-table-column prop="created_at" label="兑换时间" min-width="160">
            <template #default="{ row }">{{ formatLocalDateTime(row.created_at) }}</template>
          </el-table-column>
        </el-table>
      </template>
    </el-card>

    <el-dialog v-model="adjustVisible" title="手工调整追分值" width="460px">
      <el-form label-width="90px">
        <el-form-item label="调整分值">
          <el-input-number v-model="adjustForm.delta" :min="-100000" :max="100000" />
          <div class="sub-text">正数为加分，负数为扣分（允许余额为负）</div>
        </el-form-item>
        <el-form-item label="调整原因" required>
          <el-input v-model="adjustForm.reason" type="textarea" :rows="3" placeholder="必填：记录调整依据" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="adjustVisible = false">取消</el-button>
        <el-button type="primary" @click="submitAdjust">确认调整</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="voidVisible" title="对局判无效冲正" width="460px">
      <el-form label-width="90px">
        <el-form-item label="对局ID" required>
          <el-input-number v-model="voidForm.match_id" :min="1" :controls="false" style="width: 100%" />
        </el-form-item>
        <el-form-item label="作废原因" required>
          <el-input v-model="voidForm.reason" type="textarea" :rows="3" placeholder="必填：扣回追分值并返还负方活力值" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="voidVisible = false">取消</el-button>
        <el-button type="danger" @click="submitVoid">确认冲正</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  adjustAdminChasePoints,
  freezeAdminChasePoints,
  getAdminUserVitalityChase,
  voidAdminMatchChasePoints,
  type AdminGetUserVitalityChaseResp
} from '@/api/vitality-chase'
import { formatChaseBizTypeLabel } from '@/utils/vitality-chase-config'
import { formatLocalDateTime } from '@/utils/datetime'

const userIdInput = ref('')
const loading = ref(false)
const page = ref(1)
const detail = ref<AdminGetUserVitalityChaseResp | null>(null)

const adjustVisible = ref(false)
const adjustForm = reactive({ delta: 0, reason: '' })

const voidVisible = ref(false)
const voidForm = reactive({ match_id: 0, reason: '' })

const loadUser = async () => {
  const uid = Number(userIdInput.value)
  if (!Number.isFinite(uid) || uid <= 0) {
    ElMessage.warning('请输入有效的数字用户ID')
    return
  }
  loading.value = true
  try {
    detail.value = await getAdminUserVitalityChase({ user_id: uid, page: page.value, page_size: 20 })
  } finally {
    loading.value = false
  }
}

const handleQuery = () => {
  page.value = 1
  loadUser()
}

const openAdjustDialog = () => {
  adjustForm.delta = 0
  adjustForm.reason = ''
  adjustVisible.value = true
}

const submitAdjust = async () => {
  if (!detail.value || adjustForm.delta === 0 || !adjustForm.reason.trim()) {
    ElMessage.warning('请填写非0调整分值与调整原因')
    return
  }
  await adjustAdminChasePoints({
    user_id: detail.value.user_id,
    delta: adjustForm.delta,
    reason: adjustForm.reason.trim()
  })
  ElMessage.success('调整成功')
  adjustVisible.value = false
  await loadUser()
}

const handleToggleFreeze = async () => {
  if (!detail.value) return
  if (detail.value.frozen) {
    await ElMessageBox.confirm('确认解冻该用户的追分值账户？', '解冻确认')
    await freezeAdminChasePoints({ user_id: detail.value.user_id, frozen: false })
    ElMessage.success('已解冻')
  } else {
    const { value } = await ElMessageBox.prompt('冻结后将停止发放追分值并禁止兑换，但追分线仍会抬升。请输入冻结原因：', '冻结账户', {
      inputPattern: /\S+/,
      inputErrorMessage: '冻结必须填写原因'
    })
    await freezeAdminChasePoints({ user_id: detail.value.user_id, frozen: true, reason: value.trim() })
    ElMessage.success('已冻结')
  }
  await loadUser()
}

const openVoidDialog = () => {
  voidForm.match_id = 0
  voidForm.reason = ''
  voidVisible.value = true
}

const submitVoid = async () => {
  if (voidForm.match_id <= 0 || !voidForm.reason.trim()) {
    ElMessage.warning('请填写对局ID和作废原因')
    return
  }
  await voidAdminMatchChasePoints({ match_id: voidForm.match_id, reason: voidForm.reason.trim() })
  ElMessage.success('对局追分值已冲正，活力值已返还')
  voidVisible.value = false
  if (detail.value) await loadUser()
}
</script>

<style scoped lang="scss">
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.search-bar {
  display: flex;
  gap: 8px;
  align-items: center;
}
.empty-tip {
  padding: 40px 0;
  text-align: center;
  color: #909399;
}
.action-bar {
  margin: 16px 0;
  display: flex;
  gap: 12px;
}
.section-heading {
  margin: 18px 0 10px;
  font-weight: 600;
  color: #303133;
}
.sub-text {
  font-size: 12px;
  color: #909399;
}
.pos-num {
  color: #67c23a;
  font-weight: 600;
}
.neg-num {
  color: #f56c6c;
  font-weight: 600;
}
.pagination-wrap {
  margin-top: 14px;
  display: flex;
  justify-content: flex-end;
}
</style>
