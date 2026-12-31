package admin

import (
	"context"
	"fmt"
	"strings"
	"time"

	venuelogic "chasing_points/internal/logic/venue"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
	"gorm.io/gorm"
)

const adminVenueBatchCreateLimit = 100

type AdminBatchCreateVenueLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 录入球馆（管理员），单个录入与 Excel 导入共用
func NewAdminBatchCreateVenueLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminBatchCreateVenueLogic {
	return &AdminBatchCreateVenueLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

// AdminBatchCreateVenue 逐家校验并录入：资料有误或地址重复的跳过并返回原因，其余照常录入；
// 数据库故障时整批回滚，因此同一批可以放心重试。
func (l *AdminBatchCreateVenueLogic) AdminBatchCreateVenue(req *types.AdminVenueBatchCreateReq) (resp *types.AdminVenueBatchCreateResp, err error) {
	if req == nil || len(req.Venues) == 0 {
		return adminVenueBatchCreateError(400, "没有可录入的球馆"), nil
	}
	if len(req.Venues) > adminVenueBatchCreateLimit {
		return adminVenueBatchCreateError(400, fmt.Sprintf("每次最多录入 %d 家球馆", adminVenueBatchCreateLimit)), nil
	}
	if req.Status != model.VenueStatusHidden && req.Status != model.VenueStatusPublished {
		return adminVenueBatchCreateError(400, "无效的球馆状态"), nil
	}

	cityNames, err := l.svcCtx.AreaModel.FindCityNames()
	if err != nil {
		l.Logger.Errorf("查询城市名称失败: err=%v", err)
		return adminVenueBatchCreateError(500, "系统错误"), nil
	}
	fullCityNames := buildFullCityNames(cityNames)

	now := time.Now()
	failures := make([]types.AdminVenueBatchCreateFailure, 0)
	venues := make([]*model.Venue, len(req.Venues))
	fullAddresses := make([]string, 0, len(req.Venues))
	for i, item := range req.Venues {
		venue, buildErr := buildAdminCreatedVenue(item, req.Status, fullCityNames, now)
		if buildErr != nil {
			failures = append(failures, types.AdminVenueBatchCreateFailure{Index: i, Message: buildErr.Error()})
			continue
		}
		venues[i] = venue
		fullAddresses = append(fullAddresses, venue.FullAddress)
	}

	existing, err := l.svcCtx.VenueModel.FindActiveFullAddresses(fullAddresses)
	if err != nil {
		l.Logger.Errorf("检查球馆地址唯一性失败: count=%d err=%v", len(fullAddresses), err)
		return adminVenueBatchCreateError(500, "系统错误"), nil
	}
	// 数据库排序规则不区分大小写，这里保持一致；其余等价写法由唯一索引兜住。
	taken := make(map[string]struct{}, len(existing)+len(fullAddresses))
	for _, fullAddress := range existing {
		taken[strings.ToLower(fullAddress)] = struct{}{}
	}

	createdCount := 0
	if err := l.svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		for i, venue := range venues {
			if venue == nil {
				continue
			}
			key := strings.ToLower(venue.FullAddress)
			_, duplicated := taken[key]
			if !duplicated {
				createErr := l.svcCtx.VenueModel.CreateWithTx(tx, venue)
				if createErr != nil && !model.IsDuplicateVenueFullAddressError(createErr) {
					return createErr
				}
				duplicated = createErr != nil
			}
			if duplicated {
				failures = append(failures, types.AdminVenueBatchCreateFailure{Index: i, Message: "该地址已存在其他球馆"})
				continue
			}
			taken[key] = struct{}{}
			createdCount++
		}
		return nil
	}); err != nil {
		l.Logger.Errorf("录入球馆失败: count=%d err=%v", len(req.Venues), err)
		return adminVenueBatchCreateError(500, "录入失败，请稍后重试"), nil
	}

	if createdCount > 0 {
		if cacheErr := venuelogic.BumpVenueCacheVersion(l.ctx, l.svcCtx); cacheErr != nil {
			l.Logger.Errorf("失效球馆缓存失败: created=%d err=%v", createdCount, cacheErr)
		}
	}

	return &types.AdminVenueBatchCreateResp{
		Code:         0,
		Success:      true,
		Message:      fmt.Sprintf("已录入 %d 家球馆", createdCount),
		CreatedCount: createdCount,
		Failures:     failures,
	}, nil
}

func adminVenueBatchCreateError(code int, message string) *types.AdminVenueBatchCreateResp {
	return &types.AdminVenueBatchCreateResp{
		Code:     code,
		Success:  false,
		Message:  message,
		Failures: []types.AdminVenueBatchCreateFailure{},
	}
}

// buildAdminCreatedVenue 后台录入的球馆没有提交人，不进审核，也不参与常玩球馆奖励。
// 没有坐标时不排队做地址解析：低精度结果会让已发布的球馆直接显示在错误的位置。
func buildAdminCreatedVenue(item types.AdminVenueBatchCreateItem, status int, fullCityNames map[string]string, now time.Time) (*model.Venue, error) {
	cleaned, imagesJSON, err := validateAndNormalizeAdminVenueUpdate(&types.AdminVenueUpdateReq{
		Name:          item.Name,
		City:          item.City,
		District:      item.District,
		Address:       item.Address,
		Latitude:      item.Latitude,
		Longitude:     item.Longitude,
		Phone:         item.Phone,
		Images:        item.Images,
		BusinessHours: item.BusinessHours,
		TableCount:    item.TableCount,
		PriceRange:    item.PriceRange,
		Description:   item.Description,
	})
	if err != nil {
		return nil, err
	}

	city := cleaned.City
	if fullName, ok := fullCityNames[city]; ok {
		city = fullName
	}

	venue := &model.Venue{
		Name:          cleaned.Name,
		Address:       cleaned.Address,
		City:          city,
		District:      cleaned.District,
		FullAddress:   model.BuildVenueFullAddress(city, cleaned.District, cleaned.Address),
		Phone:         cleaned.Phone,
		Images:        imagesJSON,
		BusinessHours: cleaned.BusinessHours,
		TableCount:    cleaned.TableCount,
		PriceRange:    cleaned.PriceRange,
		Description:   cleaned.Description,
		Status:        status,
		GeoStatus:     model.VenueGeoStatusPending,
	}
	if cleaned.Latitude != 0 {
		venue.Latitude = cleaned.Latitude
		venue.Longitude = cleaned.Longitude
		venue.GeoStatus = model.VenueGeoStatusSuccess
		venue.GeoSource = "admin_manual"
		venue.GeoUpdatedAt = &now
	}
	return venue, nil
}

// buildFullCityNames 把省略「市」的写法对应到地区表里的全称，和用户端提交的城市保持一致，否则同一地址查不出重复。
func buildFullCityNames(cityNames []string) map[string]string {
	fullNames := make(map[string]string, len(cityNames))
	for _, name := range cityNames {
		if short := strings.TrimSuffix(name, "市"); short != "" && short != name {
			fullNames[short] = name
		}
	}
	return fullNames
}
