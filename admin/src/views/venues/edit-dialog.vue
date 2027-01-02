<template>
  <el-dialog
    v-model="visible"
    :title="editForm.venue_id ? '编辑球馆资料' : '新增球馆'"
    width="680px"
    destroy-on-close
  >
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
          <el-tag :type="getVenueStatusType(editForm.originalStatus)">
            {{ getVenueStatusLabel(editForm.originalStatus) }}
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
      <el-button :disabled="saving" @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存资料</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { batchCreateVenues, updateVenue, type Venue } from '@/api/venue'
import {
  buildVenueCreateItem,
  buildVenueUpdatePayload,
  createEmptyVenueForm,
  getVenueStatusLabel,
  getVenueStatusType,
  parseImageLines,
  validateVenueEditForm,
  venueToEditForm,
  type VenueEditForm
} from '@/utils/venue-form'

const visible = defineModel<boolean>({ required: true })
const props = defineProps<{
  venue: Venue | null
}>()
const emit = defineEmits<{
  saved: [payload: { created: boolean; status: number }]
}>()

const saving = ref(false)
const editForm = ref<VenueEditForm>(createEmptyVenueForm())

const previewEditImages = computed(() =>
  parseImageLines(editForm.value.imagesText).filter((url) => /^(https?:\/\/|\/)/.test(url))
)

watch(visible, (open) => {
  if (!open) return
  editForm.value = props.venue ? venueToEditForm(props.venue) : createEmptyVenueForm()
})

const submitCreate = async () => {
  saving.value = true
  try {
    const res = await batchCreateVenues({
      status: editForm.value.status,
      venues: [buildVenueCreateItem(editForm.value)]
    })
    if (res.failures.length > 0) {
      ElMessage.error(res.failures[0].message)
      return
    }
    ElMessage.success('球馆已录入')
    visible.value = false
    emit('saved', { created: true, status: editForm.value.status })
  } catch {
    // 请求层已提示原因，保留表单内容方便重试
  } finally {
    saving.value = false
  }
}

const submit = async () => {
  if (saving.value) return
  const errorMessage = validateVenueEditForm(editForm.value)
  if (errorMessage) {
    ElMessage.warning(errorMessage)
    return
  }
  if (!editForm.value.venue_id) {
    await submitCreate()
    return
  }

  saving.value = true
  try {
    const res = await updateVenue(buildVenueUpdatePayload(editForm.value))
    if (res.success) {
      ElMessage.success(res.message || '球馆资料已更新')
      visible.value = false
      emit('saved', { created: false, status: editForm.value.status })
    }
  } catch {
    // 请求层已提示原因，保留表单内容方便重试
  } finally {
    saving.value = false
  }
}
</script>

<style scoped lang="scss">
.form-hint {
  margin: -10px 0 12px 96px;
  font-size: 12px;
  color: #909399;
}

.status-readonly-tip {
  margin-left: 8px;
  font-size: 12px;
  color: #909399;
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
  width: 72px;
  height: 72px;
  border-radius: 6px;
  overflow: hidden;
  border: 1px solid #ebeef5;
}
</style>
