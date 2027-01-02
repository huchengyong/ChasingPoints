package public

import (
	"context"

	"chasing_points/internal/logic/eventnews"
	qiniuupload "chasing_points/internal/pkg/qiniu"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

const wstPlayerAvatarListLimit = 1000

type GetWstPlayerAvatarsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取已镜像到七牛的 WST 球员头像地址（客户端首启预取用）
func NewGetWstPlayerAvatarsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetWstPlayerAvatarsLogic {
	return &GetWstPlayerAvatarsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetWstPlayerAvatarsLogic) GetWstPlayerAvatars() (resp *types.GetWstPlayerAvatarsResp, err error) {
	result := &types.GetWstPlayerAvatarsResp{
		Success: true,
		Urls:    []string{},
	}
	if l.svcCtx == nil {
		return result, nil
	}
	if !l.svcCtx.Config.WSTMediaAuthorized() {
		fallbackURL := eventnews.PublicWSTPlayerAvatarFallbackURL(l.svcCtx)
		if fallbackURL != "" {
			result.Urls = []string{fallbackURL}
		}
		return result, nil
	}
	if l.svcCtx.PlayerModel == nil {
		return result, nil
	}

	prefix := qiniuupload.JoinPublicURL(l.svcCtx.Config.Qiniu.PublicDomain, "wst/players/")
	if prefix == "" {
		return result, nil
	}

	urls, err := l.svcCtx.PlayerModel.FindMirroredAvatarURLs(prefix, wstPlayerAvatarListLimit)
	if err != nil {
		l.Logger.Errorf("查询 WST 球员头像列表失败: %v", err)
		return nil, err
	}
	if urls != nil {
		result.Urls = urls
	}
	return result, nil
}
