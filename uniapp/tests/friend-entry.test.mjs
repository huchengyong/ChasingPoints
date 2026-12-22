import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import {
  buildBlacklistFriendPayload,
  buildDeleteFriendPayload,
  buildFriendH2HUrl,
  buildFriendHomepageUrl,
  buildFriendOpponentRecordUrl,
  buildFriendPkReportUrl,
  buildUnblacklistConfirmCopy,
  buildUnblacklistPayload,
  normalizeFriendListItem,
  normalizeSearchResultItem,
  removeBlacklistItem,
  resolveFriendRequestUserId,
  resolveFriendUserId
} from '../utils/friend-entry.js'

test('resolveFriendUserId prefers backend friend list user_id', () => {
  assert.equal(resolveFriendUserId({ user_id: 18, friend_id: 9, id: 1 }), 18)
})

test('normalizeFriendListItem exposes one canonical friend_user_id field', () => {
  assert.deepEqual(normalizeFriendListItem({
    id: 3,
    user_id: 28,
    nickname: '球友 A',
    avatar: 'https://img.example/a.png'
  }), {
    id: 3,
    user_id: 28,
    nickname: '球友 A',
    avatar: 'https://img.example/a.png',
    friend_user_id: 28
  })
})

test('buildFriendH2HUrl carries the canonical opponent id and display name', () => {
  assert.equal(
    buildFriendH2HUrl({
      user_id: 52,
      nickname: '球友 B'
    }),
    '/subPages/user/h2hRecord?opponent_id=52&opponent_name=%E7%90%83%E5%8F%8B%20B'
  )
})

test('buildFriendOpponentRecordUrl carries target user context for friend battle history', () => {
  assert.equal(
    buildFriendOpponentRecordUrl({
      user_id: 52,
      nickname: '球友 B',
      avatar: 'https://img.example/b.png'
    }),
    '/subPages/user/opponentRecord?target_user_id=52&target_name=%E7%90%83%E5%8F%8B%20B&target_avatar=https%3A%2F%2Fimg.example%2Fb.png'
  )
})

test('buildFriendPkReportUrl keeps avatar, name, and canonical user id aligned', () => {
  assert.equal(
    buildFriendPkReportUrl({
      user_id: 99,
      nickname: '球友 C',
      avatar: 'https://img.example/c c.png'
    }),
    '/subPages/social/pkReport?opponent_id=99&opponent_name=%E7%90%83%E5%8F%8B%20C&opponent_avatar=https%3A%2F%2Fimg.example%2Fc%20c.png'
  )
})

test('buildFriendHomepageUrl carries identity fields needed by the lite homepage', () => {
  assert.equal(
    buildFriendHomepageUrl({
      user_id: 66,
      nickname: '球友 D',
      avatar: 'https://img.example/d.png',
      rank_name: '星耀'
    }),
    '/subPages/social/friendHomepage?opponent_id=66&opponent_name=%E7%90%83%E5%8F%8B%20D&opponent_avatar=https%3A%2F%2Fimg.example%2Fd.png&rank_name=%E6%98%9F%E8%80%80'
  )
})

test('buildFriendHomepageUrl carries vip_level and rank_level only for active members', () => {
  const member = buildFriendHomepageUrl({ user_id: 66, nickname: 'A', avatar: '', rank_name: '星耀', vip_level: 3, rank_level: 4 })
  assert.match(member, /&vip_level=3&rank_level=4$/)

  for (const vip_level of [0, undefined, null, 'x']) {
    assert.doesNotMatch(buildFriendHomepageUrl({ user_id: 66, vip_level, rank_level: 4 }), /vip_level|rank_level/)
  }
})

test('buildDeleteFriendPayload uses friend_user_id expected by backend contract', () => {
  assert.deepEqual(buildDeleteFriendPayload({ user_id: 77 }), { friend_user_id: 77 })
})

test('buildBlacklistFriendPayload uses friend_user_id expected by backend contract', () => {
  assert.deepEqual(buildBlacklistFriendPayload({ friend_id: 88 }), { friend_user_id: 88 })
})

test('normalizeSearchResultItem maps has_pending_request to the existing pending status', () => {
  assert.equal(normalizeSearchResultItem({ user_id: 1, status: 'friend', has_pending_request: true }).status, 'friend')
  assert.equal(normalizeSearchResultItem({ user_id: 2, has_pending_request: true }).status, 'pending')
  assert.equal(normalizeSearchResultItem({ user_id: 3, status: 'pending' }).status, 'pending')
  assert.equal(normalizeSearchResultItem({ user_id: 4 }).status, undefined)
})

test('resolveFriendRequestUserId reads the applicant id from from_user_id first', () => {
  assert.equal(resolveFriendRequestUserId({ id: 9, from_user_id: 52, user_id: 18 }), 52)
  assert.equal(resolveFriendRequestUserId({ id: 9, user_id: 18 }), 18)
})

test('blacklist removal helpers keep the canonical user id and confirmation copy', () => {
  assert.deepEqual(buildUnblacklistPayload({ user_id: 66 }), { friend_user_id: 66 })
  assert.deepEqual(
    removeBlacklistItem([
      { user_id: 66, nickname: 'A' },
      { user_id: 67, nickname: 'B' }
    ], 66),
    [{ user_id: 67, nickname: 'B' }]
  )
  assert.equal(
    buildUnblacklistConfirmCopy('球友 B'),
    '确定将「球友 B」移出黑名单吗？移出后对方可以重新搜索并添加你。'
  )
})

test('friend list and add friend icon-only controls expose accessibility labels', () => {
  const friendListSource = readFileSync(new URL('../subPages/social/friendList.vue', import.meta.url), 'utf8')
  const addFriendSource = readFileSync(new URL('../subPages/social/addFriend.vue', import.meta.url), 'utf8')

  assert.match(friendListSource, /class="action-btn"[\s\S]*?:aria-label="pendingCount > 0 \? `好友申请，\$\{pendingCount\} 条待处理` : '好友申请'"/)
  assert.match(addFriendSource, /class="clear-btn"[^>]*aria-label="清空搜索"/)
  assert.match(addFriendSource, /<input[\s\S]*?aria-label="搜索昵称或手机号"/)
})

test('friend list handles empty transition after removal, longpress fallback, and destructive confirmations', () => {
  const friendListSource = readFileSync(new URL('../subPages/social/friendList.vue', import.meta.url), 'utf8')

  assert.match(friendListSource, /:aria-hidden="!isSwipeItemActive\(item\)"/)
  assert.match(friendListSource, /@longpress="openFriendActionSheet\(item\)"/)
  assert.match(friendListSource, /itemList: \['拉黑', '删除'\]/)
  assert.match(friendListSource, /if \(!friendList\.value\.length\)[\s\S]*?resolveAsyncPageLoad\(/)
  assert.match(friendListSource, /删除后将解除好友关系，需重新申请才能添加/)
  assert.match(friendListSource, /confirmText: '删除'/)
  assert.match(friendListSource, /confirmColor: '#DC2626'/)
  assert.doesNotMatch(friendListSource, /confirmColor: '#6E6242'/)
  assert.match(friendListSource, /选择好友生成 PK 报表/)
  assert.doesNotMatch(friendListSource, /去添加好友，一起打球吧/)
  assert.match(friendListSource, /class="empty-icon" aria-hidden="true"/)
  assert.match(friendListSource, /env\(safe-area-inset-bottom\)/)
})

test('add friend guards duplicate searches and keeps disabled/pill button contracts', () => {
  const addFriendSource = readFileSync(new URL('../subPages/social/addFriend.vue', import.meta.url), 'utf8')

  assert.match(addFriendSource, /if \(searching\.value\) return/)
  assert.match(addFriendSource, /const clearSearch = \(\) => \{[\s\S]*?searching\.value = false/)
  assert.match(addFriendSource, /:disabled="searching"/)
  assert.match(addFriendSource, /\.pending\[disabled\]/)
  assert.match(addFriendSource, /\.friend\[disabled\]/)
  assert.match(addFriendSource, /#18B05B/)
  assert.match(addFriendSource, /\.retry-btn[\s\S]*?border-radius:\s*999rpx;/)
  assert.match(addFriendSource, /class="guide-icon" aria-hidden="true"/)
  assert.match(addFriendSource, /env\(safe-area-inset-bottom\)/)
})
