package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.Album;
import com.ihomy.entity.Photo;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FamilyVisibilityTest {
    @Test void appliesToCurrentFamilyWithoutChangingSharedLists() {
        var security=mock(SecurityHelper.class);
        var privacy=mock(StorePrivacyMapper.class);
        var cases=mock(StoreCaseMapper.class);
        var visibility=new FamilyVisibility(security,privacy,cases);
        when(security.current()).thenReturn(new LoginUser(1L,"a","OWNER",5L));
        when(privacy.hidden(1,5)).thenReturn(List.of(2L));
        when(cases.sources(5)).thenReturn(List.of(Map.of("kind","REMINDER","id",7L,"author",2L),
                Map.of("kind","PLAN","id",9L,"author",2L)));
        List<Map<String,Object>> agenda=List.of(Map.of("kind","TASK","id",7L),
                Map.of("kind","PLAN_TASK","planId",9L),Map.of("kind","ANNIVERSARY","id",7L));
        assertEquals(List.of(agenda.getLast()),visibility.upcoming(agenda));
        assertEquals(Map.of("today",List.of(agenda.getLast())),visibility.calendar(Map.of("days",Map.of("today",agenda))).get("days"));
        assertTrue(visibility.tasks(List.of(Map.of("assigneeId",2L))).isEmpty());
        List<Map<String,Object>> albums=List.of(Map.of("createdBy",2L),Map.of("createdBy",3L,"cover","private"));
        assertEquals(List.of(Map.of("createdBy",3L)),visibility.albums(albums));
        var album=new Album();
        album.setCreatedBy(2L);
        assertThrows(BizException.class,()->visibility.album(Map.of("album",album)));
        album.setCreatedBy(1L);
        var photo=new Photo();
        photo.setAuthorId(2L);
        album.setCoverPhotoUrl("cover-a");
        album.setCoverUrl("cover-b");
        var original=Map.<String,Object>of("album",album,"photos",List.of(photo),
                "children",List.of(Map.of("createdBy",3L,"coverPhotoUrl","cover-c")));
        var filtered=visibility.album(original);
        assertEquals(List.of(),filtered.get("photos"));
        assertEquals(List.of(Map.of("createdBy",3L)),filtered.get("children"));
        var shown=(Album)filtered.get("album");
        assertNotSame(album,shown);
        assertEquals(1L,shown.getCreatedBy());
        assertNull(shown.getCoverPhotoUrl());
        assertNull(shown.getCoverUrl());
        assertEquals("cover-a",album.getCoverPhotoUrl());
        assertEquals("cover-b",album.getCoverUrl());
        when(security.current()).thenReturn(new LoginUser(1L,"a","MEMBER",6L));
        assertSame(albums,visibility.albums(albums));
        assertSame(original,visibility.album(original));
        assertEquals(3,agenda.size());
    }
}
