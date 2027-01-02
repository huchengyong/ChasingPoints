<template>
  <el-dialog v-model="visible" title="球馆详情" width="640px">
    <el-descriptions :column="2" border v-if="venue">
      <el-descriptions-item label="球馆 ID">{{ venue.id }}</el-descriptions-item>
      <el-descriptions-item label="提交人 ID">{{ venue.owner_user_id || '-' }}</el-descriptions-item>
      <el-descriptions-item label="球馆名称" :span="2">{{ venue.name }}</el-descriptions-item>
      <el-descriptions-item label="城市">{{ venue.city }}</el-descriptions-item>
      <el-descriptions-item label="区域">{{ venue.district || '-' }}</el-descriptions-item>
      <el-descriptions-item label="详细地址" :span="2">{{ venue.address }}</el-descriptions-item>
      <el-descriptions-item label="经纬度">
        {{ venue.latitude && venue.longitude ? `${venue.latitude}, ${venue.longitude}` : '-' }}
        <el-tag v-if="venue.geo_source === 'on_site'" type="success" size="small" class="geo-tag">到店定位</el-tag>
        <el-tag v-else-if="venue.geo_status !== 1" type="warning" size="small" class="geo-tag">无坐标</el-tag>
      </el-descriptions-item>
      <el-descriptions-item label="联系电话">{{ venue.phone || '-' }}</el-descriptions-item>
      <el-descriptions-item label="球桌数量">{{ venue.table_count || 0 }}</el-descriptions-item>
      <el-descriptions-item label="营业时间">{{ venue.business_hours || '-' }}</el-descriptions-item>
      <el-descriptions-item label="价格区间">{{ venue.price_range || '-' }}</el-descriptions-item>
      <el-descriptions-item label="状态">
        <el-tag :type="getVenueStatusType(venue.status)">
          {{ getVenueStatusLabel(venue.status) }}
        </el-tag>
      </el-descriptions-item>
      <el-descriptions-item label="拒绝原因">{{ venue.reject_reason || '-' }}</el-descriptions-item>
      <el-descriptions-item label="提交时间">{{ formatLocalDateTime(venue.created_at) }}</el-descriptions-item>
      <el-descriptions-item label="简介" :span="2">{{ venue.description || '-' }}</el-descriptions-item>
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
      <el-button @click="visible = false">关闭</el-button>
      <el-button v-if="venue" type="primary" plain @click="handleEdit">编辑资料</el-button>
      <el-button
        v-if="showReviewActions && venue && venue.status === 2"
        type="success"
        @click="emit('review', venue, 1)"
      >
        审核通过
      </el-button>
      <el-button
        v-if="showReviewActions && venue && venue.status === 2"
        type="danger"
        @click="emit('review', venue, 3)"
      >
        审核拒绝
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Venue } from '@/api/venue'
import { formatLocalDateTime } from '@/utils/datetime'
import { getVenueStatusLabel, getVenueStatusType, parseVenueImages } from '@/utils/venue-form'

const visible = defineModel<boolean>({ required: true })
const props = withDefaults(
  defineProps<{
    venue: Venue | null
    showReviewActions?: boolean
  }>(),
  {
    showReviewActions: false
  }
)

const emit = defineEmits<{
  edit: [venue: Venue]
  review: [venue: Venue, status: 1 | 3]
}>()

const detailImages = computed(() => parseVenueImages(props.venue?.images))

const handleEdit = () => {
  if (!props.venue) return
  visible.value = false
  emit('edit', props.venue)
}
</script>

<style scoped lang="scss">
.geo-tag {
  margin-left: 6px;
}

.image-preview-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.preview-thumb {
  width: 72px;
  height: 72px;
  border-radius: 6px;
  overflow: hidden;
  border: 1px solid #ebeef5;
}
</style>
