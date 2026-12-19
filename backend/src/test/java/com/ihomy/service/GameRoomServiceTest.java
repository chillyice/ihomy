package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.AchievementCatalog;
import com.ihomy.common.BizException;
import com.ihomy.common.GameConst;
import com.ihomy.entity.GameRoom;
import com.ihomy.entity.GameRoomMember;
import com.ihomy.mapper.GameRoomMapper;
import com.ihomy.mapper.GameRoomMemberMapper;
import com.ihomy.mapper.GameRoomRoundMapper;
import com.ihomy.mapper.SysUserMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameRoomServiceTest {
    private final GameRoomMapper rooms = mock(GameRoomMapper.class);
    private final GameRoomMemberMapper members = mock(GameRoomMemberMapper.class);
    private final AchievementService achievements = mock(AchievementService.class);
    private final GameRoomService service = new GameRoomService(rooms, members, mock(GameRoomRoundMapper.class),
            mock(SysUserMapper.class), mock(PointsService.class), mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS),
            mock(tools.jackson.databind.ObjectMapper.class), achievements);
    private final GameRoom room = new GameRoom();
    private final GameRoomMember host = member(11L, GameConst.ROOM_ROLE_HOST);
    private final GameRoomMember guest = member(22L, GameConst.ROOM_ROLE_PLAYER);
    private final GameRoomMember watcher = member(33L, GameConst.ROOM_ROLE_SPECTATOR);

    private static GameRoomMember member(long id, String role) {
        GameRoomMember row = new GameRoomMember();
        row.setId(id);
        row.setRoomId(1L);
        row.setUserId(id);
        row.setRole(role);
        return row;
    }

    @BeforeEach
    void setup() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), GameRoom.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), GameRoomMember.class);
        room.setId(1L);
        room.setFamilyId(7L);
        room.setHostId(11L);
        room.setGameCode(GameConst.GAME_EIGHT_BALL);
        room.setStatus(GameConst.ROOM_PLAYING);
        room.setSeed(Long.MAX_VALUE);
        when(rooms.selectOne(any())).thenReturn(room);
        when(members.selectList(any())).thenReturn(List.of(host, guest, watcher));
        when(members.selectOne(any())).thenReturn(host);
    }

    @Test
    void hostCanRecordGuestVictoryAndRestoreExactRoundToken() {
        when(rooms.update(isNull(), any())).thenAnswer(call -> {
            LambdaUpdateWrapper<GameRoom> update = call.getArgument(1);
            assertTrue(update.getSqlSet().contains("winner_id"));
            assertTrue(update.getParamNameValuePairs().containsValue(guest.getUserId()));
            room.setStatus(GameConst.ROOM_FINISHED);
            room.setWinnerId(guest.getUserId());
            return 1;
        });
        when(rooms.selectById(1L)).thenReturn(room);
        var result = service.finish(11L, 7L, 1L, 0, 22L, Long.toString(Long.MAX_VALUE));
        assertEquals(Long.toString(Long.MAX_VALUE), result.get("roundToken"));
        assertEquals(2, result.get("maxSeatPlayers"));
        assertEquals(22L, result.get("winnerId"));
        assertEquals(GameConst.ROOM_FINISHED, result.get("status"));
        verify(rooms).update(isNull(), any());
    }

    @Test
    void rejectsGuestSelfReportSpectatorWinnerAndPreviousRound() {
        String token = Long.toString(Long.MAX_VALUE);
        assertThrows(BizException.class, () -> service.finish(22L, 7L, 1L, 0, 22L, token));
        assertThrows(BizException.class, () -> service.finish(11L, 7L, 1L, 0, 33L, token));
        assertThrows(BizException.class, () -> service.finish(11L, 7L, 1L, 0, 11L, "old"));
        verify(rooms, never()).update(isNull(), any());
    }

    @Test
    void bubbleCoopOnlyCurrentHostCanFinishWithoutAwardingAnIndividualWin() {
        room.setGameCode(GameConst.GAME_BUBBLE);
        room.setMode(GameConst.ROOM_MODE_COOP);
        String token = Long.toString(Long.MAX_VALUE);
        assertTrue(GameConst.H5_GAME_CODES.contains(GameConst.GAME_BUBBLE));
        assertTrue(GameConst.ROOM_GAMES.get(GameConst.GAME_BUBBLE).modes().contains(room.getMode()));
        when(members.selectOne(any())).thenReturn(guest, host);
        assertThrows(BizException.class, () -> service.finish(22L, 7L, 1L, 800, null, token));
        assertThrows(BizException.class, () -> service.finish(11L, 7L, 1L, 900, null, "previous"));
        assertThrows(BizException.class, () -> service.yieldSeat(11L, 7L, 1L, 33L));
        verify(rooms, never()).update(isNull(), any());
        expectSettlement(null);
        var result = service.finish(11L, 7L, 1L, 800, null, token);
        assertEquals(6, result.get("maxSeatPlayers"));
        assertEquals(token, result.get("roundToken"));
        assertEquals(GameConst.ROOM_FINISHED, result.get("status"));
        assertNull(result.get("winnerId"));
        verify(members, never()).update(isNull(), any());
        for (Long userId : List.of(11L, 22L)) {
            verify(achievements).recordGame(userId, 7L, GameConst.GAME_BUBBLE,
                    AchievementCatalog.SOURCE_ROOM, AchievementCatalog.RESULT_FINISH);
        }
        verifyNoMoreInteractions(achievements);
    }

    @Test
    void bubblePkWaitsForPlayersAndIgnoresSpectators() {
        room.setGameCode(GameConst.GAME_BUBBLE);
        room.setMode(GameConst.ROOM_MODE_PK);
        assertTrue(GameConst.ROOM_GAMES.get(GameConst.GAME_BUBBLE).modes().contains(room.getMode()));
        String token = Long.toString(Long.MAX_VALUE);
        when(members.selectOne(any())).thenReturn(watcher, host, guest);
        service.finish(33L, 7L, 1L, 8000, null, token);
        verify(members, never()).update(isNull(), any());
        when(members.update(isNull(), any())).thenReturn(1);
        host.setFinishedAt(LocalDateTime.now());
        host.setScore(100L);
        assertEquals(GameConst.ROOM_PLAYING, service.finish(11L, 7L, 1L, 100, null, token).get("status"));
        verify(rooms, never()).update(isNull(), any());
        guest.setFinishedAt(LocalDateTime.now());
        guest.setScore(500L);
        expectSettlement(22L);
        assertEquals(22L, service.finish(22L, 7L, 1L, 500, null, token).get("winnerId"));
        verify(achievements).recordGame(22L, 7L, GameConst.GAME_BUBBLE,
                AchievementCatalog.SOURCE_ROOM, AchievementCatalog.RESULT_WIN);
    }

    @Test
    void bubblePkSettlesWhenTheLastUnfinishedPlayerLeaves() {
        room.setGameCode(GameConst.GAME_BUBBLE);
        room.setMode(GameConst.ROOM_MODE_PK);
        host.setFinishedAt(LocalDateTime.now());
        host.setScore(120L);
        when(members.selectOne(any())).thenReturn(guest);
        when(members.selectList(any())).thenReturn(List.of(host, watcher));
        expectSettlement(11L);
        var result = service.leave(22L, 7L, 1L);
        verify(members).hardDelete(guest.getId());
        assertEquals(11L, result.get("winnerId"));
        assertEquals(GameConst.ROOM_FINISHED, result.get("status"));
    }

    private void expectSettlement(Long winner) {
        when(rooms.update(isNull(), any())).thenAnswer(call -> {
            LambdaUpdateWrapper<GameRoom> update = call.getArgument(1);
            assertTrue(update.getSqlSet().contains("winner_id"));
            assertTrue(update.getParamNameValuePairs().containsValue(winner));
            assertTrue(update.getSqlSegment().contains("seed"));
            room.setStatus(GameConst.ROOM_FINISHED);
            room.setWinnerId(winner);
            return 1;
        });
        when(rooms.selectById(1L)).thenReturn(room);
    }

    @Test
    void hostKeepsAuthorityWhileGuestCanHandOverTheOtherSeat() {
        assertThrows(BizException.class, () -> service.yieldSeat(11L, 7L, 1L, 33L));
        when(members.selectOne(any())).thenReturn(guest, watcher);
        service.yieldSeat(22L, 7L, 1L, 33L);
        verify(members, times(2)).update(isNull(), any());
        verify(rooms, never()).update(isNull(), any());
    }

    @Test
    void rematchRestoresTheHostWhoLeftBeforeTheLastRoundEnded() {
        room.setStatus(GameConst.ROOM_FINISHED);
        when(rooms.update(isNull(), any())).thenReturn(1);
        when(members.selectOne(any())).thenReturn(null);
        service.again(11L, 7L, 1L);
        verify(members).insert(argThat((GameRoomMember row) ->
                row.getUserId().equals(11L) && row.getRole().equals(GameConst.ROOM_ROLE_HOST) && row.getReady() == 1));
    }
}
