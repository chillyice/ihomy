package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.mapper.AlbumMapper;
import com.ihomy.mapper.BlogMapper;
import com.ihomy.mapper.CommentMapper;
import com.ihomy.mapper.PhotoMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
class ContentReportService {
    static final Set<String> TYPES = Set.of("BLOG", "PHOTO", "COMMENT");

    private final BlogMapper blogs;
    private final PhotoMapper photos;
    private final AlbumMapper albums;
    private final CommentMapper comments;
    private final ContentAccessService access;
    private final AudienceService audience;

    private static void visible(boolean ok) {
        if (!ok) throw new BizException(ResultCode.NOT_FOUND);
    }

    long author(String type, long id, ViewerScope viewer) {
        visible(id > 0 && viewer != null && !viewer.guest() && viewer.hasFamily());
        Long author;
        if ("COMMENT".equals(type)) {
            var comment = comments.selectById(id);
            visible(comment != null && comment.getContentId() != null);
            // Validate the parent even when the comment author belongs to the viewer's family.
            if ("blog".equals(comment.getContentType())) blog(comment.getContentId(), viewer);
            else if ("photo".equals(comment.getContentType())) photo(comment.getContentId(), viewer);
            else throw new BizException(ResultCode.NOT_FOUND);
            author = comment.getAuthorId();
        } else if ("BLOG".equals(type)) author = blog(id, viewer);
        else if ("PHOTO".equals(type)) author = photo(id, viewer);
        else throw new BizException(ResultCode.NOT_FOUND);
        visible(author != null && author > 0 && !author.equals(viewer.userId()));
        return author;
    }

    private Long blog(long id, ViewerScope viewer) {
        var b = blogs.selectById(id);
        visible(b != null && access.canView(ContentKind.BLOG, b.getFamilyId(), b.getAuthorId(),
                b.getVisibility(), viewer, audience.sharedTo(ContentKind.BLOG, id, viewer.familyId())));
        return b.getAuthorId();
    }

    private Long photo(long id, ViewerScope viewer) {
        var p = photos.selectById(id);
        visible(p != null && p.getAlbumId() != null);
        var album = albums.selectById(p.getAlbumId());
        visible(album != null && album.getFamilyId() != null && Objects.equals(album.getFamilyId(), p.getFamilyId()));
        boolean foreign = !viewer.familyId().equals(album.getFamilyId());
        if (foreign) visible(p.getVisibility() != null && !DictConst.VIS_PRIVATE.equals(p.getVisibility())
                && audience.sharedTo(ContentKind.ALBUM, p.getAlbumId(), viewer.familyId()));
        visible(access.canView(ContentKind.ALBUM, album.getFamilyId(), album.getCreatedBy(),
                AlbumVisibility.of(album), viewer, foreign));
        return p.getAuthorId();
    }
}
