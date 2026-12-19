package com.schemaplexai.agent.engine.memory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversationFileTrackerTest {

    private static final String KEY = "sf:files:conv-1";

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ListOperations<String, String> listOps;

    private ConversationFileTracker tracker;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(redisTemplate.opsForList()).thenReturn(listOps);
        tracker = new ConversationFileTracker(redisTemplate);
    }

    @Test
    void shouldTrackFileByPushingAndTrimmingList() {
        tracker.trackFile("conv-1", "/repo/A.java");

        verify(listOps).leftPush(KEY, "/repo/A.java");
        verify(listOps).trim(KEY, 0, 19);
    }

    @Test
    void shouldReturnEmptyWhenNoRecentFiles() {
        when(listOps.size(KEY)).thenReturn(null);
        assertThat(tracker.getRecentFiles("conv-1", 5)).isEmpty();

        when(listOps.size(KEY)).thenReturn(0L);
        assertThat(tracker.getRecentFiles("conv-1", 5)).isEmpty();
    }

    @Test
    void shouldReturnRecentFilesLimitedByLimitOrSize() {
        when(listOps.size(KEY)).thenReturn(2L);
        when(listOps.range(KEY, 0, 1)).thenReturn(List.of("/a", "/b"));

        assertThat(tracker.getRecentFiles("conv-1", 5)).containsExactly("/a", "/b");

        when(listOps.size("sf:files:conv-2")).thenReturn(10L);
        when(listOps.range("sf:files:conv-2", 0, 2)).thenReturn(List.of("/x", "/y", "/z"));
        assertThat(tracker.getRecentFiles("conv-2", 3)).containsExactly("/x", "/y", "/z");
    }

    @Test
    void shouldReturnEmptyWhenRedisRangeReturnsNull() {
        when(listOps.size(KEY)).thenReturn(3L);
        when(listOps.range(KEY, 0, 2)).thenReturn(null);

        assertThat(tracker.getRecentFiles("conv-1", 5)).isEmpty();
    }
}
