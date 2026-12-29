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
    void shoppingConfirmationIsOneWayAndKeepsFirstTimestamp() {
        Wish wish = stored(DictConst.VIS_FAMILY);
        wish.setTitle("牛奶");
        wish.setCategory("超市, 购物清单");
        when(mapper.selectOne(any())).thenReturn(wish);
        service.purchase(7L, 1L, "牛奶");
        var first = wish.getAchievedAt();
        service.purchase(7L, 1L, "牛奶");
        assertThat(wish.getStatus()).isEqualTo(DictConst.WISH_ACHIEVED);
        assertThat(wish.getAchievedAt()).isNotNull().isEqualTo(first);
        verify(mapper, times(1)).updateById(wish);
        verifyNoInteractions(audience);
    }

    @Test
    void staleOrInvisibleItemsCannotBePurchased() {
        Wish wish = stored(DictConst.VIS_FAMILY);
        wish.setTitle("牛奶");
        when(mapper.selectOne(any())).thenReturn(wish);
        assertThatThrownBy(() -> service.purchase(7L, null, "牛奶")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.purchase(7L, 2L, "牛奶")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.purchase(7L, 1L, "过期标题")).isInstanceOf(BizException.class);
        for (String visibility : new String[]{"PRIVATE", "PUBLIC", "CIRCLE"}) {
            wish.setVisibility(visibility);
            assertThatThrownBy(() -> service.purchase(7L, 1L, "牛奶")).isInstanceOf(BizException.class);
        }
        wish.setVisibility("FAMILY");
        wish.setCategory("非购物清单");
        assertThatThrownBy(() -> service.purchase(7L, 1L, "牛奶")).isInstanceOf(BizException.class);
        wish.setCategory("购物清单");
        wish.setStatus(DictConst.WISH_ABANDONED);
        assertThatThrownBy(() -> service.purchase(7L, 1L, "牛奶")).isInstanceOf(BizException.class);
        verify(mapper, never()).updateById(any(Wish.class));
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
