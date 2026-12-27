package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.dto.WishDTO;
import com.ihomy.entity.Wish;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.mapper.WishMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class WishServiceTest {
    private final WishMapper mapper = mock(WishMapper.class);
    private final AudienceService audience = mock(AudienceService.class);
    private final WishService service = new WishService(mapper, mock(SysUserMapper.class),
            new ContentAccessService(), audience);

    private Wish stored(String visibility) {
        Wish wish = new Wish();
        wish.setId(7L);
        wish.setFamilyId(1L);
        wish.setCategory("购物清单");
        wish.setStatus(DictConst.WISH_PENDING);
        wish.setVisibility(visibility);
        when(mapper.selectById(7L)).thenReturn(wish);
        return wish;
    }

    @Test
    void makingShoppingWishPrivateRevokesAudienceWithoutSecondRequest() {
        Wish wish = stored(DictConst.VIS_CIRCLE);
        var dto = new WishDTO();
        dto.setVisibility("PRIVATE");
        service.update(7L, 1L, dto);

        assertThat(wish.getVisibility()).isEqualTo(DictConst.VIS_PRIVATE);
        var order = inOrder(mapper, audience);
        order.verify(mapper).updateById(wish);
        order.verify(audience).revokeContent(ContentKind.WISH, 7L);
    }

    @Test
    void historicalPrivateAudienceDoesNotReappearWhenWishBecomesFamilyVisible() {
        stored(DictConst.VIS_PRIVATE);
        var dto = new WishDTO();
        dto.setVisibility("FAMILY");
        service.update(7L, 1L, dto);
        verify(audience).revokeContent(ContentKind.WISH, 7L);
    }

    @Test
    void statusChangeKeepsExplicitFamilyShares() {
        Wish wish = stored(DictConst.VIS_FAMILY);
        var dto = new WishDTO();
        dto.setStatus("ACHIEVED");
        service.update(7L, 1L, dto);
        assertThat(wish.getVisibility()).isEqualTo(DictConst.VIS_FAMILY);
        assertThat(wish.getAchievedAt()).isNotNull();
        verifyNoInteractions(audience);
    }

    @Test
    void wrongFamilyCannotRevokeAndRevocationFailurePropagates() {
        stored(DictConst.VIS_CIRCLE);
        var dto = new WishDTO();
        dto.setVisibility("0");
        assertThatThrownBy(() -> service.update(7L, 2L, dto)).isInstanceOf(BizException.class);
        verifyNoInteractions(audience);
        doThrow(new IllegalStateException()).when(audience).revokeContent(ContentKind.WISH, 7L);
        assertThatThrownBy(() -> service.update(7L, 1L, dto)).isInstanceOf(IllegalStateException.class);
    }
}
