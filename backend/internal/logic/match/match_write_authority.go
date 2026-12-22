package match

import (
	"errors"

	"chasing_points/internal/model"
)

var (
	errMatchWriteForbiddenByReferee = errors.New("本场已由裁判接管记分")
	errMatchViewerNotParticipant    = errors.New("用户不是对局参与者")
	errMatchFinishPending           = errors.New("本场正在等待结束确认")
)

func validateMatchWriteAuthority(match *model.Match, userId int64) (matchViewerCapabilities, error) {
	capabilities := resolveMatchViewerCapabilities(match, userId)
	if capabilities.ViewerRole == matchViewerRoleUnknown {
		return capabilities, errMatchViewerNotParticipant
	}
	if capabilities.RefereeBound && capabilities.ViewerRole != matchViewerRoleReferee {
		return capabilities, errMatchWriteForbiddenByReferee
	}
	if match.FinishState == model.FinishStatePendingConfirmation && capabilities.ViewerRole != matchViewerRoleReferee {
		return capabilities, errMatchFinishPending
	}
	return capabilities, nil
}

// viewerMayTargetActor 要求选手只能记录对手，裁判可记录双方。
// 犯规时九球追分传犯规方，斯诺克 V2 传获得罚分的一方。
func viewerMayTargetActor(viewerRole string, actor int) bool {
	switch viewerRole {
	case matchViewerRoleReferee:
		return actor == 1 || actor == 2
	case matchViewerRolePlayer1:
		return actor == 2
	case matchViewerRolePlayer2:
		return actor == 1
	default:
		return false
	}
}
