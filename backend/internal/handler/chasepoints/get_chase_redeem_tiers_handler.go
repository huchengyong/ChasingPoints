package chasepoints

import (
	"net/http"

	"chasing_points/internal/logic/chasepoints"
	"chasing_points/internal/svc"
	"github.com/zeromicro/go-zero/rest/httpx"
)

// 获取会员兑换档位
func GetChaseRedeemTiersHandler(svcCtx *svc.ServiceContext) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		l := chasepoints.NewGetChaseRedeemTiersLogic(r.Context(), svcCtx)
		resp, err := l.GetChaseRedeemTiers()
		if err != nil {
			httpx.ErrorCtx(r.Context(), w, err)
		} else {
			httpx.OkJsonCtx(r.Context(), w, resp)
		}
	}
}
