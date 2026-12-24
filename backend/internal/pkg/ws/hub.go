package ws

import (
	"encoding/json"
	"fmt"
	"sync"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/pkg/matchtext"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/gorilla/websocket"
	"github.com/zeromicro/go-zero/core/logx"
)

// Client WebSocket客户端
type Client struct {
	Hub     *Hub
	Conn    *websocket.Conn
	SvcCtx  *svc.ServiceContext
	MatchId int64
	UserId  int64
	Send    chan []byte

	// sendMu 保护 Send 的关闭状态：Hub、读协程和快照协程都会向 Send 写入，
	// 关闭与写入必须互斥，避免向已关闭的 channel 发送而 panic。
	sendMu     sync.Mutex
	sendClosed bool
}

// trySend 非阻塞地投递消息；连接已关闭或发送缓冲已满时返回 false。
func (c *Client) trySend(payload []byte) bool {
	c.sendMu.Lock()
	defer c.sendMu.Unlock()
	if c.sendClosed {
		return false
	}
	select {
	case c.Send <- payload:
		return true
	default:
		return false
	}
}

// closeSend 关闭发送通道，可重复调用。
func (c *Client) closeSend() {
	c.sendMu.Lock()
	defer c.sendMu.Unlock()
	if c.sendClosed {
		return
	}
	c.sendClosed = true
	close(c.Send)
}

// Message WebSocket消息结构
type Message struct {
	Type string      `json:"type"` // score_update, round_end, match_end, sync
	Data interface{} `json:"data"`
}

// ScoreUpdateData 分数更新数据
type ScoreUpdateData struct {
	MatchId                       int64  `json:"match_id"`
	ServerRevision                int64  `json:"server_revision"`
	MyScore                       int    `json:"my_score"`
	OpponentScore                 int    `json:"opponent_score"`
	Player1Score                  int    `json:"player1_score"`
	Player2Score                  int    `json:"player2_score"`
	CurrentFramePlayer1Score      int    `json:"current_frame_player1_score"`
	CurrentFramePlayer2Score      int    `json:"current_frame_player2_score"`
	CurrentFrameStarted           bool   `json:"current_frame_started"`
	CurrentRound                  int    `json:"current_round"`
	TotalRounds                   int    `json:"total_rounds"`
	RoundNumber                   int    `json:"round_number"`
	RoundPlayer1Score             int    `json:"round_player1_score"`
	RoundPlayer2Score             int    `json:"round_player2_score"`
	RoundWinType                  string `json:"round_win_type,omitempty"`
	Winner                        int    `json:"winner"`
	ActionType                    string `json:"action_type"` // score, foul, win, undo
	Actor                         string `json:"actor"`       // me, opponent
	RedBallCount                  int    `json:"red_ball_count"`
	SnookerClearanceStarted       bool   `json:"snooker_clearance_started"`
	SnookerClearedColors          []int  `json:"snooker_cleared_colors,omitempty"`
	SnookerExpectedClearanceScore int    `json:"snooker_expected_clearance_score,omitempty"`
	SnookerClearanceCompleted     bool   `json:"snooker_clearance_completed,omitempty"`
	SnookerRulesVersion           int    `json:"snooker_rules_version,omitempty"`
	BestOfFrames                  int    `json:"best_of_frames,omitempty"`
	SnookerFormat                 string `json:"snooker_format,omitempty"`
	SnookerTargetWins             int    `json:"snooker_target_wins,omitempty"`
	CanChangeSnookerFormat        bool   `json:"can_change_snooker_format"`
	MatchFormat                   string `json:"match_format,omitempty"`
	TargetWins                    int    `json:"target_wins,omitempty"`
	CanChangeMatchFormat          bool   `json:"can_change_match_format"`
	StartingActor                 int    `json:"starting_actor,omitempty"`
	SnookerPhase                  string `json:"snooker_phase,omitempty"`
	SnookerBallOn                 string `json:"snooker_ball_on,omitempty"`
	SnookerStriker                int    `json:"snooker_striker,omitempty"`
	SnookerVisitNo                int    `json:"snooker_visit_no,omitempty"`
	SnookerCurrentBreak           int    `json:"snooker_current_break,omitempty"`
	SnookerBreakBalls             []types.SnookerBreakBall `json:"snooker_break_balls,omitempty"`
	SnookerRedsRemaining          int    `json:"snooker_reds_remaining,omitempty"`
	SnookerFreeBallAvailable      bool   `json:"snooker_free_ball_available,omitempty"`
	SnookerCueBallInHand          bool   `json:"snooker_cue_ball_in_hand,omitempty"`
	SnookerMissWarningActive      bool   `json:"snooker_miss_warning_active,omitempty"`
	SnookerRespottedBlackPending  bool   `json:"snooker_respotted_black_pending,omitempty"`
	SnookerPendingConcessionActor int    `json:"snooker_pending_concession_actor,omitempty"`
	SnookerPendingConcessionScope string `json:"snooker_pending_concession_scope,omitempty"`
	SnookerFrameEndReason         string                 `json:"snooker_frame_end_reason,omitempty"`
	LastAction                    *types.MatchLastAction `json:"last_action"`
	CanUndo                       *bool                  `json:"can_undo,omitempty"`
	CanFinish                     *bool                  `json:"can_finish,omitempty"`
	CanRequestFinish              *bool                  `json:"can_request_finish,omitempty"`
	Status                        int                    `json:"status"`
}

type MatchSyncRound struct {
	RoundNumber  int    `json:"round_number"`
	Player1Score int    `json:"player1_score"`
	Player2Score int    `json:"player2_score"`
	Winner       int    `json:"winner"`
	WinType      string `json:"win_type,omitempty"`
}

type MatchSyncData struct {
	MatchId                       int64                  `json:"match_id"`
	ChallengeId                   int64                  `json:"challenge_id,optional"`
	Status                        int                    `json:"status"`
	ServerRevision                int64                  `json:"server_revision"`
	Player1Score                  int                    `json:"player1_score"`
	Player2Score                  int                    `json:"player2_score"`
	CurrentFramePlayer1Score      int                    `json:"current_frame_player1_score"`
	CurrentFramePlayer2Score      int                    `json:"current_frame_player2_score"`
	CurrentFrameStarted           bool                   `json:"current_frame_started"`
	RedBallCount                  int                    `json:"red_ball_count"`
	SnookerClearanceStarted       bool                   `json:"snooker_clearance_started"`
	SnookerClearedColors          []int                  `json:"snooker_cleared_colors,omitempty"`
	SnookerExpectedClearanceScore int                    `json:"snooker_expected_clearance_score,omitempty"`
	SnookerClearanceCompleted     bool                   `json:"snooker_clearance_completed,omitempty"`
	SnookerRulesVersion           int                    `json:"snooker_rules_version,omitempty"`
	BestOfFrames                  int                    `json:"best_of_frames,omitempty"`
	SnookerFormat                 string                 `json:"snooker_format,omitempty"`
	SnookerTargetWins             int                    `json:"snooker_target_wins,omitempty"`
	CanChangeSnookerFormat        bool                   `json:"can_change_snooker_format"`
	MatchFormat                   string                 `json:"match_format,omitempty"`
	TargetWins                    int                    `json:"target_wins,omitempty"`
	CanChangeMatchFormat          bool                   `json:"can_change_match_format"`
	StartingActor                 int                    `json:"starting_actor,omitempty"`
	SnookerPhase                  string                 `json:"snooker_phase,omitempty"`
	SnookerBallOn                 string                 `json:"snooker_ball_on,omitempty"`
	SnookerStriker                int                    `json:"snooker_striker,omitempty"`
	SnookerVisitNo                int                    `json:"snooker_visit_no,omitempty"`
	SnookerCurrentBreak           int                    `json:"snooker_current_break,omitempty"`
	SnookerBreakBalls             []types.SnookerBreakBall `json:"snooker_break_balls,omitempty"`
	SnookerRedsRemaining          int                    `json:"snooker_reds_remaining,omitempty"`
	SnookerFreeBallAvailable      bool                   `json:"snooker_free_ball_available,omitempty"`
	SnookerCueBallInHand          bool                   `json:"snooker_cue_ball_in_hand,omitempty"`
	SnookerMissWarningActive      bool                   `json:"snooker_miss_warning_active,omitempty"`
	SnookerRespottedBlackPending  bool                   `json:"snooker_respotted_black_pending,omitempty"`
	SnookerPendingConcessionActor int                    `json:"snooker_pending_concession_actor,omitempty"`
	SnookerPendingConcessionScope string                 `json:"snooker_pending_concession_scope,omitempty"`
	SnookerFrameEndReason         string                 `json:"snooker_frame_end_reason,omitempty"`
	CurrentRound                  int                    `json:"current_round"`
	TotalRounds                   int                    `json:"total_rounds"`
	Rounds                        []MatchSyncRound       `json:"rounds"`
	MatchMode                     string                 `json:"match_mode,optional"`
	Visibility                    string                 `json:"visibility,optional"`
	FinishState                   string                 `json:"finish_state,optional"`
	FinishRequestedBy             int64                  `json:"finish_requested_by,optional"`
	FinishRequestExpiresAt        string                 `json:"finish_request_expires_at,optional"`
	FinishRequestRemainingSeconds int                    `json:"finish_request_remaining_seconds,optional"`
	ViewerRole                    string                 `json:"viewer_role,optional"`
	RefereeBound                  bool                   `json:"referee_bound,optional"`
	RefereeUserId                 int64                  `json:"referee_user_id,optional"`
	RefereeName                   string                 `json:"referee_name,optional"`
	RefereeAvatar                 string                 `json:"referee_avatar,optional"`
	RefereeJoinedAt               string                 `json:"referee_joined_at,optional"`
	RefereeDurationSeconds        int64                  `json:"referee_duration_seconds,optional"`
	CompletedByUserId             int64                  `json:"completed_by_user_id,optional"`
	CompletionSource              string                 `json:"completion_source,optional"`
	CanScore                      bool                   `json:"can_score,optional"`
	CanUndo                       bool                   `json:"can_undo,optional"`
	CanFinish                     bool                   `json:"can_finish,optional"`
	CanRequestFinish              bool                   `json:"can_request_finish,optional"`
	CanConfirmFinish              bool                   `json:"can_confirm_finish,optional"`
	CanDisputeFinish              bool                   `json:"can_dispute_finish,optional"`
	CanWithdrawFinish             bool                   `json:"can_withdraw_finish,optional"`
	LastAction                    *types.MatchLastAction `json:"last_action,optional"`
	MyScore                       int                    `json:"my_score"`
	OpponentScore                 int                    `json:"opponent_score"`
	CurrentFrameMyScore           int                    `json:"current_frame_my_score,optional"`
	CurrentFrameOpponentScore     int                    `json:"current_frame_opponent_score,optional"`
}

// Hub WebSocket连接管理器
type Hub struct {
	// 按MatchId分组的客户端连接
	rooms map[int64]map[*Client]bool

	// 按UserId分组的客户端连接（用于匹配通知）
	userRooms map[int64]map[*Client]bool

	// 注册新连接（按MatchId）
	Register chan *Client

	// 注销连接（按MatchId）
	Unregister chan *Client

	// 注册用户连接（按UserId）
	RegisterUser chan *Client

	// 注销用户连接（按UserId）
	UnregisterUser chan *Client

	// 广播消息到指定房间
	Broadcast chan *BroadcastMessage

	// 发送消息到指定用户
	SendUser chan *UserMessage

	// 互斥锁
	mu sync.RWMutex
}

// BroadcastMessage 广播消息
type BroadcastMessage struct {
	MatchId        int64
	Message        []byte
	ViewerMessages map[int64][]byte
}

// UserMessage 用户消息
type UserMessage struct {
	UserId  int64
	Message []byte
}

// 全局Hub实例
var GlobalHub *Hub

// NewHub 创建新的Hub
func NewHub() *Hub {
	return &Hub{
		rooms:          make(map[int64]map[*Client]bool),
		userRooms:      make(map[int64]map[*Client]bool),
		Register:       make(chan *Client, 64),
		Unregister:     make(chan *Client, 64),
		RegisterUser:   make(chan *Client, 64),
		UnregisterUser: make(chan *Client, 64),
		Broadcast:      make(chan *BroadcastMessage, 256), // 带缓冲，避免阻塞
		SendUser:       make(chan *UserMessage, 256),      // 带缓冲，避免阻塞
	}
}

// Run 启动Hub
func (h *Hub) Run() {
	for {
		select {
		case client := <-h.Register:
			h.mu.Lock()
			if h.rooms[client.MatchId] == nil {
				h.rooms[client.MatchId] = make(map[*Client]bool)
			}
			h.rooms[client.MatchId][client] = true
			h.mu.Unlock()
			logx.Infof("客户端连接: MatchId=%d, UserId=%d", client.MatchId, client.UserId)

		case client := <-h.Unregister:
			h.mu.Lock()
			if room, ok := h.rooms[client.MatchId]; ok {
				if _, ok := room[client]; ok {
					delete(room, client)
					client.closeSend()
					// 如果房间为空，删除房间
					if len(room) == 0 {
						delete(h.rooms, client.MatchId)
					}
				}
			}
			h.mu.Unlock()
			logx.Infof("客户端断开: MatchId=%d, UserId=%d", client.MatchId, client.UserId)

		case message := <-h.Broadcast:
			// 慢连接会被踢出房间（修改 map），需要写锁
			h.mu.Lock()
			if room, ok := h.rooms[message.MatchId]; ok {
				if len(message.ViewerMessages) > 0 {
					for client := range room {
						payload, ok := message.ViewerMessages[client.UserId]
						if !ok {
							payload, ok = message.ViewerMessages[0]
						}
						if !ok {
							continue
						}
						if !client.trySend(payload) {
							client.closeSend()
							delete(room, client)
						}
					}
				} else {
					for client := range room {
						if !client.trySend(message.Message) {
							client.closeSend()
							delete(room, client)
						}
					}
				}
				if len(room) == 0 {
					delete(h.rooms, message.MatchId)
				}
			}
			h.mu.Unlock()

		case client := <-h.RegisterUser:
			h.mu.Lock()
			if h.userRooms[client.UserId] == nil {
				h.userRooms[client.UserId] = make(map[*Client]bool)
			}
			h.userRooms[client.UserId][client] = true
			h.mu.Unlock()
			logx.Infof("用户连接注册: UserId=%d", client.UserId)

		case client := <-h.UnregisterUser:
			h.mu.Lock()
			if room, ok := h.userRooms[client.UserId]; ok {
				if _, ok := room[client]; ok {
					delete(room, client)
					client.closeSend()
					if len(room) == 0 {
						delete(h.userRooms, client.UserId)
					}
				}
			}
			h.mu.Unlock()
			logx.Infof("用户连接断开: UserId=%d", client.UserId)

		case message := <-h.SendUser:
			// 慢连接会被踢出用户房间（修改 map），需要写锁
			h.mu.Lock()
			if room, ok := h.userRooms[message.UserId]; ok {
				for client := range room {
					if !client.trySend(message.Message) {
						client.closeSend()
						delete(room, client)
					}
				}
				if len(room) == 0 {
					delete(h.userRooms, message.UserId)
				}
			}
			h.mu.Unlock()
		}
	}
}

// BroadcastToMatch 向指定对局广播消息
func (h *Hub) BroadcastToMatch(matchId int64, msg *Message) {
	data, err := json.Marshal(msg)
	if err != nil {
		logx.Errorf("序列化消息失败: %v", err)
		return
	}

	logx.Infof("广播对局消息: MatchId=%d, Type=%s, RoomSize=%d", matchId, msg.Type, h.GetRoomClientCount(matchId))

	h.Broadcast <- &BroadcastMessage{
		MatchId: matchId,
		Message: data,
	}
}

func (h *Hub) BroadcastToMatchForUsers(matchId int64, messages map[int64]*Message) {
	if len(messages) == 0 {
		return
	}
	payloads := make(map[int64][]byte, len(messages))
	var firstPayload []byte
	for userId, msg := range messages {
		data, err := json.Marshal(msg)
		if err != nil {
			logx.Errorf("序列化用户视角消息失败: matchId=%d, userId=%d, err=%v", matchId, userId, err)
			continue
		}
		payloads[userId] = data
		if firstPayload == nil {
			firstPayload = data
		}
	}
	if len(payloads) == 0 {
		return
	}
	h.Broadcast <- &BroadcastMessage{MatchId: matchId, Message: firstPayload, ViewerMessages: payloads}
}

// GetRoomClientCount 获取房间客户端数量
func (h *Hub) GetRoomClientCount(matchId int64) int {
	h.mu.RLock()
	defer h.mu.RUnlock()

	if room, ok := h.rooms[matchId]; ok {
		return len(room)
	}
	return 0
}

// SendToUser 向指定用户发送消息
func (h *Hub) SendToUser(userId int64, msg *Message) {
	data, err := json.Marshal(msg)
	if err != nil {
		logx.Errorf("序列化消息失败: %v", err)
		return
	}

	logx.Infof("向用户发送消息: UserId=%d, Type=%s", userId, msg.Type)

	h.SendUser <- &UserMessage{
		UserId:  userId,
		Message: data,
	}
}

// DisconnectUser closes every user and match channel owned by an account after
// its session becomes invalid (for example, after account deletion).
func (h *Hub) DisconnectUser(userID int64) {
	if h == nil || userID <= 0 {
		return
	}
	payload, err := json.Marshal(&Message{
		Type: "session_invalid",
		Data: map[string]string{"reason": "SESSION_INVALID"},
	})
	if err != nil {
		return
	}

	h.mu.Lock()
	clients := make(map[*Client]struct{})
	for matchID, room := range h.rooms {
		for client := range room {
			if client.UserId == userID {
				delete(room, client)
				clients[client] = struct{}{}
			}
		}
		if len(room) == 0 {
			delete(h.rooms, matchID)
		}
	}
	if room, ok := h.userRooms[userID]; ok {
		for client := range room {
			delete(room, client)
			clients[client] = struct{}{}
		}
		delete(h.userRooms, userID)
	}
	for client := range clients {
		client.trySend(payload)
		client.closeSend()
	}
	h.mu.Unlock()
}

const (
	// 写超时
	writeWait = 10 * time.Second

	// Pong超时
	pongWait = 60 * time.Second

	// Ping周期
	pingPeriod = (pongWait * 9) / 10

	// 最大消息大小
	maxMessageSize = 512
)

// ReadPump 读取客户端消息
func (c *Client) ReadPump() {
	defer func() {
		c.Hub.Unregister <- c
		c.Conn.Close()
	}()

	c.Conn.SetReadLimit(maxMessageSize)
	c.Conn.SetReadDeadline(time.Now().Add(pongWait))
	c.Conn.SetPongHandler(func(string) error {
		c.Conn.SetReadDeadline(time.Now().Add(pongWait))
		return nil
	})

	for {
		_, message, err := c.Conn.ReadMessage()
		if err != nil {
			if websocket.IsUnexpectedCloseError(err, websocket.CloseGoingAway, websocket.CloseAbnormalClosure) {
				logx.Errorf("WebSocket读取错误: %v", err)
			}
			break
		}

		c.handleMatchMessage(message)
	}
}

// handleMatchMessage 处理对局连接的客户端消息（心跳、同步请求）
func (c *Client) handleMatchMessage(message []byte) {
	var msg Message
	if err := json.Unmarshal(message, &msg); err != nil {
		return
	}
	switch msg.Type {
	case "ping":
		// 响应心跳；连接已被踢出或缓冲已满时丢弃，不阻塞读协程
		pongMsg, _ := json.Marshal(Message{Type: "pong"})
		c.trySend(pongMsg)
	case "sync":
		logx.Infof("收到对局同步请求: MatchId=%d, UserId=%d", c.MatchId, c.UserId)
		c.sendMatchSync()
	}
}

// WritePump 发送消息到客户端
func (c *Client) WritePump() {
	ticker := time.NewTicker(pingPeriod)
	defer func() {
		ticker.Stop()
		c.Conn.Close()
	}()

	for {
		select {
		case message, ok := <-c.Send:
			c.Conn.SetWriteDeadline(time.Now().Add(writeWait))
			if !ok {
				c.Conn.WriteMessage(websocket.CloseMessage, []byte{})
				return
			}

			w, err := c.Conn.NextWriter(websocket.TextMessage)
			if err != nil {
				return
			}
			w.Write(message)

			if err := w.Close(); err != nil {
				return
			}

		case <-ticker.C:
			c.Conn.SetWriteDeadline(time.Now().Add(writeWait))
			if err := c.Conn.WriteMessage(websocket.PingMessage, nil); err != nil {
				return
			}
		}
	}
}

// InitGlobalHub 初始化全局Hub
func InitGlobalHub() {
	GlobalHub = NewHub()
	go GlobalHub.Run()
	logx.Info("WebSocket Hub 已启动")
}

func buildMatchSyncData(match *model.Match, completedRoundCount int64, snookerState model.SnookerRoundState, rounds []model.MatchRound) MatchSyncData {
	return buildMatchSyncDataForViewer(match, 0, completedRoundCount, snookerState, rounds)
}

func buildMatchSyncDataForViewer(match *model.Match, userId int64, completedRoundCount int64, snookerState model.SnookerRoundState, rounds []model.MatchRound) MatchSyncData {
	currentRound := int(completedRoundCount) + 1
	if match != nil && match.Status != 1 && !match.CurrentFrameStarted {
		currentRound = int(completedRoundCount)
	}
	viewerRole, refereeBound, refereeUserId, canScore, canUndo, canFinish, canRequestFinish, canConfirmFinish, canDisputeFinish, canWithdrawFinish := resolveMatchSyncCapabilities(match, userId)
	myScore := match.MyScore
	opponentScore := match.OpponentScore
	currentFrameMyScore := match.CurrentFrameMyScore
	currentFrameOpponentScore := match.CurrentFrameOpponentScore
	if viewerRole == "player2" {
		myScore, opponentScore = opponentScore, myScore
		currentFrameMyScore, currentFrameOpponentScore = currentFrameOpponentScore, currentFrameMyScore
	}
	finishRequestExpiresAt, finishRequestRemainingSeconds := match.FinishRequestCountdown(time.Now())
	refereeJoinedAt := ""
	refereeDurationSeconds := int64(0)
	if match.RefereeJoinedAt != nil {
		refereeJoinedAt = match.RefereeJoinedAt.UTC().Format(time.RFC3339)
		end := time.Now()
		if match.EndTime != nil {
			end = *match.EndTime
		}
		refereeDurationSeconds = int64(end.Sub(*match.RefereeJoinedAt).Seconds())
		if refereeDurationSeconds < 0 {
			refereeDurationSeconds = 0
		}
	}
	completedByUserId := int64(0)
	completionSource := model.CompletionSourceUnknown
	if match.Status == 2 {
		if match.CompletedByUserId != nil {
			completedByUserId = *match.CompletedByUserId
		}
		if match.CompletionSource != "" {
			completionSource = match.CompletionSource
		}
	}
	snookerFormat, snookerTargetWins, _ := model.NormalizeSnookerFormat(match.SnookerFormat, match.SnookerTargetWins, match.BestOfFrames)
	matchFormat, targetWins := "", 0
	if model.IsPoolMatchFormatGameType(match.GameType) {
		matchFormat, targetWins, _ = model.NormalizePoolMatchFormat(match.GameType, match.MatchFormat, match.TargetWins)
	}
	challengeID := int64(0)
	if match.ChallengeId != nil && *match.ChallengeId > 0 {
		challengeID = *match.ChallengeId
	}
	return MatchSyncData{
		MatchId:                       match.Id,
		ChallengeId:                   challengeID,
		Status:                        match.Status,
		ServerRevision:                match.SyncRevision,
		Player1Score:                  match.MyScore,
		Player2Score:                  match.OpponentScore,
		CurrentFramePlayer1Score:      match.CurrentFrameMyScore,
		CurrentFramePlayer2Score:      match.CurrentFrameOpponentScore,
		CurrentFrameStarted:           match.CurrentFrameStarted,
		RedBallCount:                  snookerState.RedBallCount,
		SnookerClearanceStarted:       snookerState.ClearanceStarted,
		SnookerClearedColors:          snookerState.ClearedColors,
		SnookerExpectedClearanceScore: snookerState.ExpectedClearanceScore,
		SnookerClearanceCompleted:     snookerState.ClearanceCompleted,
		SnookerRulesVersion:           match.SnookerRulesVersion,
		BestOfFrames:                  match.BestOfFrames,
		SnookerFormat:                 snookerFormat,
		SnookerTargetWins:             snookerTargetWins,
		MatchFormat:                   matchFormat,
		TargetWins:                    targetWins,
		StartingActor:                 match.StartingActor,
		SnookerPhase:                  snookerState.Phase,
		SnookerBallOn:                 snookerState.BallOn,
		SnookerStriker:                snookerState.Striker,
		SnookerVisitNo:                snookerState.VisitNo,
		SnookerCurrentBreak:           snookerState.CurrentBreak,
		SnookerBreakBalls:             matchtext.SnookerBreakBalls(snookerState),
		SnookerRedsRemaining:          snookerState.RedsRemaining,
		SnookerFreeBallAvailable:      snookerState.FreeBallAvailable,
		SnookerCueBallInHand:          snookerState.CueBallInHand,
		SnookerMissWarningActive:      snookerState.MissWarningActive,
		SnookerRespottedBlackPending:  snookerState.Phase == model.SnookerPhaseRespottedBlackPending,
		SnookerPendingConcessionActor: snookerState.PendingConcessionActor,
		SnookerPendingConcessionScope: snookerState.PendingConcessionScope,
		SnookerFrameEndReason:         snookerState.FrameEndReason,
		CurrentRound:                  currentRound,
		TotalRounds:                   int(completedRoundCount),
		Rounds:                        buildMatchSyncRounds(rounds),
		MatchMode:                     model.NormalizeMatchMode(match.MatchMode),
		Visibility:                    model.NormalizeMatchVisibility(match.Visibility, match.MatchMode),
		FinishState:                   model.NormalizeFinishState(match.FinishState),
		FinishRequestedBy:             resolveFinishRequestedBy(match),
		FinishRequestExpiresAt:        finishRequestExpiresAt,
		FinishRequestRemainingSeconds: finishRequestRemainingSeconds,
		ViewerRole:                    viewerRole,
		RefereeBound:                  refereeBound,
		RefereeUserId:                 refereeUserId,
		RefereeJoinedAt:               refereeJoinedAt,
		RefereeDurationSeconds:        refereeDurationSeconds,
		CompletedByUserId:             completedByUserId,
		CompletionSource:              completionSource,
		CanScore:                      canScore,
		CanUndo:                       canUndo,
		CanFinish:                     canFinish,
		CanRequestFinish:              canRequestFinish,
		CanConfirmFinish:              canConfirmFinish,
		CanDisputeFinish:              canDisputeFinish,
		CanWithdrawFinish:             canWithdrawFinish,
		MyScore:                       myScore,
		OpponentScore:                 opponentScore,
		CurrentFrameMyScore:           currentFrameMyScore,
		CurrentFrameOpponentScore:     currentFrameOpponentScore,
	}
}

func hydrateMatchSyncRefereeProfile(svcCtx *svc.ServiceContext, data *MatchSyncData) {
	if svcCtx == nil || svcCtx.UserModel == nil || data == nil || !data.RefereeBound || data.RefereeUserId <= 0 {
		return
	}
	if referee, err := svcCtx.UserModel.FindById(data.RefereeUserId); err == nil && referee != nil {
		data.RefereeName = referee.Nickname
		data.RefereeAvatar = referee.Avatar
	}
}

// applySnookerAutoFrameCapabilities 与 logic/match 的 resolveLiveMatchViewerCapabilities 保持一致：
// 认输后自动开始的一局还没有记录时按局间判断能否结束，且不提供普通撤销。
func applySnookerAutoFrameCapabilities(svcCtx *svc.ServiceContext, match *model.Match, userId int64, data *MatchSyncData) {
	untouched, err := svcCtx.MatchModel.IsSnookerAutoFrameUntouchedWithTx(nil, match)
	if err != nil {
		logx.Errorf("获取斯诺克自动开局状态失败: matchId=%d, err=%v", match.Id, err)
		return
	}
	if !untouched {
		return
	}
	betweenFrames := *match
	betweenFrames.CurrentFrameStarted = false
	_, _, _, _, _, data.CanFinish, data.CanRequestFinish, _, _, _ = resolveMatchSyncCapabilities(&betweenFrames, userId)
	data.CanUndo = false
}

func resolveMatchSyncCapabilities(match *model.Match, userId int64) (string, bool, int64, bool, bool, bool, bool, bool, bool, bool) {
	if match == nil || userId <= 0 {
		return "", false, 0, false, false, false, false, false, false, false
	}
	refereeBound := match.RefereeUserId != nil && *match.RefereeUserId > 0
	refereeUserId := int64(0)
	if refereeBound {
		refereeUserId = *match.RefereeUserId
	}
	viewerRole := ""
	switch {
	case refereeBound && refereeUserId == userId:
		viewerRole = "referee"
	case match.UserId == userId:
		viewerRole = "player1"
	case match.OpponentId != nil && *match.OpponentId == userId:
		viewerRole = "player2"
	}
	if viewerRole == "" {
		return "", refereeBound, refereeUserId, false, false, false, false, false, false, false
	}
	if viewerRole == "referee" {
		canFinish := true
		if match.GameType == 1 && match.SnookerRulesVersion == model.SnookerRulesVersionWPBSA {
			canFinish = snookerNormalFinishEligibleForSync(match)
		}
		pending := model.NormalizeFinishState(match.FinishState) == model.FinishStatePendingConfirmation
		// 灵活赛制未到合法结束点时，裁判与参赛者同样不可结束（与 HTTP 快照一致）。
		if model.IsFlexiblePoolMatch(match) && !pending && !poolNormalFinishEligibleForSync(match) {
			canFinish = false
		}
		if match.GameType == 2 && !pending && !nineBallNormalFinishEligibleForSync(match) {
			canFinish = false
		}
		return viewerRole, refereeBound, refereeUserId, true, true, canFinish, false, false, false, false
	}
	mode := model.NormalizeMatchMode(match.MatchMode)
	pending := model.NormalizeFinishState(match.FinishState) == model.FinishStatePendingConfirmation
	// 约球创建且绑定裁判时参赛方仍可直接结束；未绑定裁判的约球排位与扫码排位一样走结束确认。
	challengeMatch := match.ChallengeId != nil && *match.ChallengeId > 0
	canScore := !refereeBound && !pending
	canUndo := !refereeBound && !pending
	canFinish := match.Status == 1 && !pending &&
		((!refereeBound && (mode == model.MatchModePractice || !match.FinishConfirmationRequired)) || (challengeMatch && refereeBound))
	canRequestFinish := !refereeBound && match.FinishConfirmationRequired && mode == model.MatchModeRanked && !pending && match.Status == 1
	requestedBy := resolveFinishRequestedBy(match)
	// 确认期满后只等服务端按冻结比分结束，不再提供撤回、确认或异议。
	answerable := !refereeBound && pending && !match.FinishRequestExpired(time.Now())
	canConfirmFinish := answerable && requestedBy > 0 && requestedBy != userId
	canDisputeFinish := canConfirmFinish
	canWithdrawFinish := answerable && requestedBy == userId
	if match.GameType == 1 && match.SnookerRulesVersion == model.SnookerRulesVersionWPBSA && !pending && !snookerNormalFinishEligibleForSync(match) {
		canFinish = false
		canRequestFinish = false
	}
	// 灵活赛制未到合法结束点时不得放行结束/发起确认（与 HTTP 快照一致）。
	if model.IsFlexiblePoolMatch(match) && !pending && !poolNormalFinishEligibleForSync(match) {
		canFinish = false
		canRequestFinish = false
	}
	if match.GameType == 2 && !pending && !nineBallNormalFinishEligibleForSync(match) {
		canFinish = false
		canRequestFinish = false
	}
	return viewerRole, refereeBound, refereeUserId, canScore, canUndo, canFinish, canRequestFinish, canConfirmFinish, canDisputeFinish, canWithdrawFinish
}

func nineBallNormalFinishEligibleForSync(match *model.Match) bool {
	return match != nil && match.GameType == 2 && match.Status == 1 && match.MyScore+match.OpponentScore >= 1
}

// poolNormalFinishEligibleForSync 与 logic/match 的 poolNormalFinishEligible 保持一致；
// pkg/ws 不能反向导入 logic 层，这里按同一模型规则复算。
func poolNormalFinishEligibleForSync(match *model.Match) bool {
	if match == nil || !model.IsFlexiblePoolMatch(match) || match.Status != 1 {
		return false
	}
	format, targetWins, ok := model.NormalizePoolMatchFormat(match.GameType, match.MatchFormat, match.TargetWins)
	if !ok {
		format = model.MatchFormatLegacy
	}
	switch format {
	case model.MatchFormatFree:
		return match.MyScore+match.OpponentScore >= 1
	case model.MatchFormatRaceTo:
		return targetWins > 0 && (match.MyScore >= targetWins || match.OpponentScore >= targetWins)
	default:
		return true
	}
}

func snookerNormalFinishEligibleForSync(match *model.Match) bool {
	if match == nil || match.Status != 1 || match.CurrentFrameStarted {
		return false
	}
	format, targetWins, ok := model.NormalizeSnookerFormat(match.SnookerFormat, match.SnookerTargetWins, match.BestOfFrames)
	if !ok {
		return false
	}
	if format == model.SnookerFormatFree {
		return match.MyScore+match.OpponentScore >= 1
	}
	return format == model.SnookerFormatRaceTo && targetWins > 0 && (match.MyScore >= targetWins || match.OpponentScore >= targetWins)
}

func resolveFinishRequestedBy(match *model.Match) int64 {
	if match == nil || match.FinishRequestedBy == nil {
		return 0
	}
	return *match.FinishRequestedBy
}

func buildMatchSyncLastAction(svcCtx *svc.ServiceContext, match *model.Match, userId int64) *types.MatchLastAction {
	if svcCtx == nil || svcCtx.MatchModel == nil || match == nil {
		return nil
	}
	action, err := svcCtx.MatchModel.GetLastAction(match.Id)
	if err != nil || action == nil {
		return nil
	}
	role, _, _, _, _, _, _, _, _, _ := resolveMatchSyncCapabilities(match, userId)
	actorName := "对手"
	if role == "referee" {
		actorName = "选手2"
		if action.Actor == 1 {
			actorName = "选手1"
		}
	} else if (role == "player1" && action.Actor == 1) || (role == "player2" && action.Actor == 2) {
		actorName = "我方"
	}
	description := action.ActionType
	switch action.ActionType {
	case "score", "round_start", "match_end", "foul", "win":
		description = matchtext.LastActionDescription(role, match.GameType, action)
	case "undo":
		description = "撤销了最近一次操作"
	case "finish_request":
		description = fmt.Sprintf("%s发起结束确认", actorName)
	case "finish_confirm":
		description = fmt.Sprintf("%s确认结束", actorName)
	case "finish_dispute":
		description = fmt.Sprintf("%s提出异议", actorName)
	case "finish_withdraw":
		description = fmt.Sprintf("%s撤回结束请求", actorName)
	case "finish_expired":
		description = "结束请求已过期，对局恢复进行中"
	case "finish_timeout":
		description = "确认超时，对局自动结束"
	case model.MatchActionTypeSnookerStroke:
		if event, err := model.DecodeSnookerEvent(action.ExtraData); err == nil {
			switch event.Outcome {
			case model.SnookerOutcomePot:
				description = fmt.Sprintf("%s本杆得%d分", actorName, action.ScoreChange)
			case model.SnookerOutcomeNoScore:
				description = fmt.Sprintf("%s未进球，上手结束", actorName)
			case model.SnookerOutcomeFoul:
				description = matchtext.SnookerFoulDescription(role, action, event.FrameEndReason)
			}
		}
	case model.MatchActionTypeSnookerFrameAction:
		description = "斯诺克局状态已更新"
	}
	return &types.MatchLastAction{
		ActionType:     action.ActionType,
		Actor:          action.Actor,
		ScoreChange:    action.ScoreChange,
		ServerRevision: action.ServerRevision,
		Description:    description,
	}
}

func buildMatchSyncRounds(rounds []model.MatchRound) []MatchSyncRound {
	list := make([]MatchSyncRound, 0, len(rounds))
	for _, round := range rounds {
		if round.Winner == nil || round.WinType == "start" {
			continue
		}
		list = append(list, MatchSyncRound{
			RoundNumber:  round.RoundNo,
			Player1Score: round.MyScore,
			Player2Score: round.OpponentScore,
			Winner:       *round.Winner,
			WinType:      round.WinType,
		})
	}
	return list
}

func (c *Client) sendMatchSync() {
	if c.SvcCtx == nil || c.MatchId == 0 {
		return
	}

	match, err := c.SvcCtx.MatchModel.FindById(c.MatchId)
	if err != nil || match == nil {
		logx.Errorf("获取对局同步快照失败: matchId=%d, err=%v", c.MatchId, err)
		return
	}

	roundCount, err := c.SvcCtx.MatchModel.GetRoundCount(c.MatchId)
	if err != nil {
		logx.Errorf("获取对局局数失败: matchId=%d, err=%v", c.MatchId, err)
		return
	}

	rounds, err := c.SvcCtx.MatchModel.ListCompletedRounds(c.MatchId)
	if err != nil {
		logx.Errorf("获取对局局记录失败: matchId=%d, err=%v", c.MatchId, err)
		return
	}

	snookerState := model.SnookerRoundState{}
	if match.GameType == 1 {
		if actions, actionsErr := c.SvcCtx.MatchModel.ListActiveActions(c.MatchId); actionsErr == nil {
			roundNo := int(roundCount) + 1
			if !match.CurrentFrameStarted && roundCount > 0 {
				roundNo = int(roundCount)
			}
			if match.SnookerRulesVersion == model.SnookerRulesVersionWPBSA {
				starter := model.SnookerStartingActor(match.StartingActor, roundNo)
				if state, replayErr := model.ReplaySnookerRoundV2(actions, roundNo, starter); replayErr == nil {
					snookerState = state
				} else {
					logx.Errorf("回放斯诺克版本2当前局失败: matchId=%d, err=%v", c.MatchId, replayErr)
				}
			} else {
				snookerState = model.BuildSnookerRoundState(actions, roundNo)
			}
		} else {
			logx.Errorf("获取斯诺克当前局操作失败: matchId=%d, err=%v", c.MatchId, actionsErr)
		}
	}
	msg := &Message{
		Type: "sync",
		Data: func() MatchSyncData {
			data := buildMatchSyncDataForViewer(match, c.UserId, roundCount, snookerState, rounds)
			applySnookerAutoFrameCapabilities(c.SvcCtx, match, c.UserId, &data)
			actionCount, _ := c.SvcCtx.MatchModel.CountActiveActionsWithTx(nil, match.Id)
			data.CanChangeSnookerFormat = match.GameType == 1 && match.SnookerRulesVersion == model.SnookerRulesVersionWPBSA &&
				match.UserId == c.UserId && match.Status == 1 && model.NormalizeFinishState(match.FinishState) == model.FinishStateNone &&
				match.RefereeUserId == nil && roundCount == 0 && actionCount == 0
			data.CanChangeMatchFormat = model.IsFlexiblePoolMatch(match) &&
				match.UserId == c.UserId && match.Status == 1 && model.NormalizeFinishState(match.FinishState) == model.FinishStateNone &&
				match.RefereeUserId == nil && roundCount == 0 && actionCount == 0
			hydrateMatchSyncRefereeProfile(c.SvcCtx, &data)
			data.LastAction = buildMatchSyncLastAction(c.SvcCtx, match, c.UserId)
			return data
		}(),
	}

	logx.Infof("发送对局同步快照: MatchId=%d, UserId=%d, CurrentRound=%d, TotalRounds=%d, Status=%d",
		match.Id, c.UserId, int(roundCount)+1, int(roundCount), match.Status)

	payload, err := json.Marshal(msg)
	if err != nil {
		logx.Errorf("序列化对局同步快照失败: matchId=%d, err=%v", c.MatchId, err)
		return
	}

	if !c.trySend(payload) {
		logx.Errorf("发送对局同步快照失败: matchId=%d, userId=%d", c.MatchId, c.UserId)
	}
}
