package com.ihomy.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface AiTurnMapper {
    record Owner(long uid, long fid) {}
    record Turn(String id, String threadId, String title, String prompt, String reply, String status,
                String sourceImage, String outputImage) {
        @org.apache.ibatis.annotations.AutomapConstructor
        public Turn {}
        public Turn(String id,String threadId,String title,String prompt,String reply,String status) {
            this(id,threadId,title,prompt,reply,status,null,null);
        }
        public Turn state(String text,String phase) {
            return new Turn(id,threadId,title,prompt,text,phase,sourceImage,outputImage);
        }
    }
    int imagesUsed(@Param("o") Owner owner);
    boolean canView(@Param("o") Owner owner,@Param("thread") String thread,@Param("picture") String picture);
    List<Turn> recent(@Param("o") Owner owner);
    List<Turn> history(@Param("o") Owner owner, @Param("thread") String thread);
    Turn find(@Param("o") Owner owner, @Param("id") String id);
    int used(@Param("o") Owner owner);
    void insert(@Param("o") Owner owner, @Param("t") Turn turn);
    int finish(@Param("o") Owner owner, @Param("id") String id, @Param("reply") String reply, @Param("status") String status);
    int rename(@Param("o") Owner owner, @Param("thread") String thread, @Param("title") String title);
    int erase(@Param("o") Owner owner, @Param("thread") String thread);
    void purge();
}
