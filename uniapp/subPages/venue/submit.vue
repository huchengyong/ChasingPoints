<template>
	<view class="submit-page" :class="{ 'dark-mode': isDarkMode }">
		<scroll-view class="submit-scroll" scroll-y>
			<view class="submit-content">
				<view class="page-intro">
					<view class="intro-copy">
						<text v-if="introCopy.title" class="intro-title">{{ introCopy.title }}</text>
						<text class="intro-desc">{{ introCopy.desc }}</text>
					</view>
				</view>

		<view class="form-section">
			<view class="form-group" :class="getFieldClass('name')">
				<view class="label-row">
					<text class="form-label">球馆名称</text>
					<text v-if="!requiredFieldStatus.name" class="label-required">必填</text>
				</view>
				<input class="form-input" :class="{ 'input-missing': showValidation && !requiredFieldStatus.name }" v-model="form.name" placeholder-style="color: #9A8C67" placeholder="例如：星轨台球俱乐部" maxlength="50" />
				<view class="field-meta">
					<text class="field-count">{{ form.name.length }}/50</text>
				</view>
			</view>

			<view class="form-group" :class="getFieldClass('region')">
				<view class="label-row">
					<text class="form-label">地区</text>
					<text v-if="!requiredFieldStatus.region" class="label-required">必填</text>
				</view>
				<picker
					mode="multiSelector"
					:range="areaColumns"
					range-key="name"
					:value="areaColumnIndexes"
					:disabled="submitting || (areaLoading && !areaReady)"
					@change="handleAreaConfirm"
					@columnchange="handleAreaColumnChange"
				>
					<view class="form-input form-picker" :class="{ 'input-missing': showValidation && !requiredFieldStatus.region, 'is-placeholder': !form.regionText }">
						<text class="picker-value">{{ form.regionText || (areaLoading && !areaReady ? '地区加载中...' : '请选择省 / 市 / 区') }}</text>
						<text class="picker-arrow">›</text>
					</view>
				</picker>
				<text v-if="regionFieldHint" class="field-hint">{{ regionFieldHint }}</text>
			</view>

			<view class="form-group" :class="getFieldClass('address')">
				<view class="label-row">
					<text class="form-label">详细地址</text>
					<text v-if="!requiredFieldStatus.address" class="label-required">必填</text>
				</view>
				<input class="form-input" :class="{ 'input-missing': showValidation && !requiredFieldStatus.address }" v-model="form.address" placeholder-style="color: #9A8C67" placeholder="请输入门牌号、楼层等详细地址" maxlength="100" />
				<view class="field-meta">
					<text class="field-count">{{ form.address.length }}/100</text>
				</view>
			</view>
		</view>
			</view>
		</scroll-view>

		<view class="submit-bar">
			<view class="submit-copy">
				<text v-if="submitBarCopy.title" class="submit-title">{{ submitBarCopy.title }}</text>
				<text v-if="submitBarCopy.tip" class="submit-tip">{{ submitBarCopy.tip }}</text>
			</view>
			<view class="submit-btn" :class="{ disabled: submitting, pending: missingRequiredKeys.length > 0 }" @tap="handleSubmit">
				<text>{{ submitting ? '提交中...' : '添加球馆' }}</text>
			</view>
		</view>
	</view>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { createVenue, getVenueAreaOptions, getVenueRegionByLocation } from '@/api/venue.js'
import { usePublicReadStore } from '@/store/publicRead.js'
import { useUserOverviewStore } from '@/store/userOverview.js'
import { useUserStore } from '@/store/user.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { getLocationIfAuthorized, locateOnSite } from '@/utils/permission-helper.js'
import {
	MAX_VENUE_LOCATION_ERROR_METERS,
	buildVenueRegionSelection,
	buildVenueSubmitPayload,
	resolveRegionIndexesByNames,
	resolveVenueSubmitCopy,
	resolveVenueSubmitIntro
} from '@/utils/venue-submit.js'

const { isDarkMode } = usePageTheme()
const publicReadStore = usePublicReadStore()
const userOverviewStore = useUserOverviewStore()
const userStore = useUserStore()

const getReadIdentity = () => ({
	userId: userStore.userId,
	authGeneration: userStore.authGeneration
})

const createAreaPlaceholderOption = (name = '暂无数据') => ({
	area_id: 0,
	parent_id: 0,
	name,
	disabled: true
})

const areaOptionsCache = new Map()
let areaHydrateToken = 0
let regionFillToken = 0

const form = ref({
	name: '',
	regionText: '',
	areaIds: [],
	city: '',
	district: '',
	address: ''
})

const submitting = ref(false)
const showValidation = ref(false)
const areaLoading = ref(false)
const areaReady = ref(false)
const regionAutoFillSource = ref('')
const areaColumns = ref([
	[createAreaPlaceholderOption('地区加载中...')],
	[createAreaPlaceholderOption('请选择城市')],
	[createAreaPlaceholderOption('请选择区域')]
])
const areaColumnIndexes = ref([0, 0, 0])
const requiredFieldOrder = ['name', 'region', 'address']
const requiredFieldLabelMap = {
	name: '球馆名称',
	region: '地区',
	address: '详细地址'
}
const requiredFieldStatus = computed(() => ({
	name: !!form.value.name.trim(),
	region: !!form.value.regionText.trim(),
	address: !!form.value.address.trim()
}))
const missingRequiredKeys = computed(() => requiredFieldOrder.filter(key => !requiredFieldStatus.value[key]))
const missingRequiredLabels = computed(() => missingRequiredKeys.value.map(key => requiredFieldLabelMap[key]))
const rewardStatus = computed(() => userOverviewStore.favoriteVenueRewardStatus || {})
const introCopy = computed(() => resolveVenueSubmitIntro(rewardStatus.value, { requiresOnSite: true }))
const submitBarCopy = computed(() => resolveVenueSubmitCopy(missingRequiredLabels.value, rewardStatus.value))
const regionFieldHint = computed(() => {
	if (regionAutoFillSource.value === 'current-location') return '已按当前位置自动填写，可点击修改。'
	return ''
})

const getFieldClass = (key) => ({
	'is-complete': requiredFieldStatus.value[key],
	'is-missing': showValidation.value && !requiredFieldStatus.value[key]
})

const validate = () => {
	showValidation.value = true
	if (!requiredFieldStatus.value.name) return '请输入球馆名称'
	if (!requiredFieldStatus.value.region) return '请选择地区'
	if (!requiredFieldStatus.value.address) return '请输入详细地址'
	return ''
}

const normalizeAreaOptions = (list, emptyLabel) => {
	if (Array.isArray(list) && list.length > 0) {
		const normalizedList = list
			.map(item => ({
				area_id: Number(item.area_id || 0),
				parent_id: Number(item.parent_id || 0),
				name: typeof item.name === 'string' ? item.name.trim() : ''
			}))
			.filter(item => item.area_id > 0 && item.name)

		if (normalizedList.length > 0) {
			return normalizedList
		}
	}

	return [createAreaPlaceholderOption(emptyLabel)]
}

const clampAreaIndex = (index, options) => {
	if (!Array.isArray(options) || options.length === 0) return 0

	const normalizedIndex = Number(index)
	if (!Number.isInteger(normalizedIndex) || normalizedIndex < 0) {
		return 0
	}

	return Math.min(normalizedIndex, options.length - 1)
}

const fetchAreaOptions = async (parentId = 0) => {
	const cacheKey = String(parentId)
	if (areaOptionsCache.has(cacheKey)) {
		return areaOptionsCache.get(cacheKey)
	}

	const res = await publicReadStore.loadStatic(`areas:${parentId}`, () => getVenueAreaOptions({ parent_id: parentId }))
	const list = normalizeAreaOptions(res?.list, parentId === 0 ? '暂无地区数据' : '暂无下级地区')
	areaOptionsCache.set(cacheKey, list)
	return list
}

const getCurrentAreaPath = (indexes = areaColumnIndexes.value) => indexes
	.map((index, column) => areaColumns.value[column]?.[index])
	.filter(item => item && item.area_id > 0)

const applyAreaSelection = (selection) => {
	form.value.regionText = selection.regionText
	form.value.areaIds = selection.areaIds
	form.value.city = selection.city
	form.value.district = selection.district
}

const hydrateAreaColumns = async (indexes = [0, 0, 0]) => {
	const currentToken = ++areaHydrateToken
	areaLoading.value = true

	try {
		const provinces = await fetchAreaOptions(0)
		const provinceIndex = clampAreaIndex(indexes[0], provinces)
		const province = provinces[provinceIndex]

		const cities = province?.area_id > 0
			? await fetchAreaOptions(province.area_id)
			: [createAreaPlaceholderOption('请选择城市')]
		const cityIndex = clampAreaIndex(indexes[1], cities)
		const city = cities[cityIndex]

		const districts = city?.area_id > 0
			? await fetchAreaOptions(city.area_id)
			: [createAreaPlaceholderOption('请选择区域')]
		const districtIndex = clampAreaIndex(indexes[2], districts)

		if (currentToken !== areaHydrateToken) return

		areaColumns.value = [provinces, cities, districts]
		areaColumnIndexes.value = [provinceIndex, cityIndex, districtIndex]
		areaReady.value = provinces.some(item => item.area_id > 0)
	} catch (error) {
		if (currentToken !== areaHydrateToken) return

		areaReady.value = false
		uni.showToast({ title: '地区数据加载失败', icon: 'none' })
	} finally {
		if (currentToken === areaHydrateToken) {
			areaLoading.value = false
		}
	}
}

const handleAreaColumnChange = async (event) => {
	const nextIndexes = [...areaColumnIndexes.value]
	nextIndexes[event.detail.column] = event.detail.value

	if (event.detail.column === 0) {
		nextIndexes[1] = 0
		nextIndexes[2] = 0
	}
	if (event.detail.column === 1) {
		nextIndexes[2] = 0
	}

	await hydrateAreaColumns(nextIndexes)
}

const handleAreaConfirm = async (event) => {
	++regionFillToken
	await hydrateAreaColumns(event.detail.value)
	const selection = buildVenueRegionSelection(getCurrentAreaPath())

	if (!selection.city) {
		return uni.showToast({ title: '请选择完整地区', icon: 'none' })
	}

	applyAreaSelection(selection)
	regionAutoFillSource.value = ''
}

// #ifdef MP-WEIXIN
// 已授权定位时按当前位置预填地区；不弹授权框，任何一步失败都保留手动选择。
const autoFillRegionFromLocation = async () => {
	if (!userStore.isLoggedIn) return
	const token = ++regionFillToken
	const identity = getReadIdentity()
	const canApply = () => token === regionFillToken
		&& !form.value.regionText
		&& userStore.userId === identity.userId
		&& userStore.authGeneration === identity.authGeneration
	const location = await getLocationIfAuthorized({ uniApi: uni })
	if (!location || !canApply()) return
	const res = await getVenueRegionByLocation(location, { silent: true }).catch(() => null)
	if (!res?.success || !canApply()) return
	const indexes = await resolveRegionIndexesByNames(res, fetchAreaOptions)
	if (!indexes || !canApply()) return
	await hydrateAreaColumns(indexes)
	if (areaColumnIndexes.value.join(',') !== indexes.join(',') || !canApply()) return
	const selection = buildVenueRegionSelection(getCurrentAreaPath())
	if (!selection.city) return
	applyAreaSelection(selection)
	regionAutoFillSource.value = 'current-location'
}
// #endif

const askInVenue = () => new Promise((resolve) => {
	uni.showModal({
		title: '你在球馆里吗？',
		content: '提交后会把你现在的位置保存为球馆坐标。',
		confirmText: '我在店里',
		cancelText: '还没到店',
		success: ({ confirm }) => resolve(confirm),
		fail: () => resolve(false)
	})
})

const preciseLocationTip = () => {
	// #ifdef MP-WEIXIN
	return '并确认系统设置里微信的「精确位置」已打开。'
	// #endif
	// #ifndef MP-WEIXIN
	return '并确认系统设置里的「精确位置」已打开。'
	// #endif
}

// 用户不在店里或取不到可用位置时返回 null，并已说明原因。
const locateVenue = async () => {
	if (!await askInVenue()) return null
	const located = await locateOnSite({ uniApi: uni, action: '添加球馆' })
	if (!located) return null
	if (located.accuracy > MAX_VENUE_LOCATION_ERROR_METERS) {
		uni.showModal({
			title: '定位不够准',
			content: `误差约 ${Math.round(located.accuracy)} 米。请到门口或窗边再试，${preciseLocationTip()}`,
			showCancel: false
		})
		return null
	}
	return located.location
}

const handleSubmit = async () => {
	if (submitting.value) return
	const errorMessage = validate()
	if (errorMessage) return uni.showToast({ title: errorMessage, icon: 'none' })

	if (!userStore.isLoggedIn) {
		uni.navigateTo({ url: '/pages/login/login' })
		return
	}

	submitting.value = true
	try {
		const location = await locateVenue()
		if (!location) return
		const data = buildVenueSubmitPayload(form.value, location)
		const res = await createVenue(data)
		if (res.success) {
			userOverviewStore.markDirty()
			uni.showToast({ title: '已提交，待审核', icon: 'success' })
			setTimeout(() => {
				uni.navigateBack()
			}, 1500)
		} else {
			uni.showToast({ title: res.message || res.msg || '提交失败', icon: 'none' })
		}
	} catch (e) {
		uni.showToast({ title: '提交失败', icon: 'none' })
	} finally {
		submitting.value = false
	}
}

onMounted(() => {
	hydrateAreaColumns().catch(() => {})
	userOverviewStore.fetch(getReadIdentity(), { silent: true }).catch(() => {})
	// #ifdef MP-WEIXIN
	autoFillRegionFromLocation().catch(() => {})
	// #endif
})
</script>

<style lang="scss" scoped>
@import './submit.scss';
</style>
