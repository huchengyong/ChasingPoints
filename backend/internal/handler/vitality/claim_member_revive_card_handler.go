package vitality

import (
	"net/http"

	"chasing_points/internal/logic/vitality"
	"chasing_points/internal/svc"
	"github.com/zeromicro/go-zero/rest/httpx"
)

// 领取会员每日复活卡
func ClaimMemberReviveCardHandler(svcCtx *svc.ServiceContext) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		l := vitality.NewClaimMemberReviveCardLogic(r.Context(), svcCtx)
		resp, err := l.ClaimMemberReviveCard()
		if err != nil {
			httpx.ErrorCtx(r.Context(), w, err)
		} else {
			httpx.OkJsonCtx(r.Context(), w, resp)
		}
	}
}
