package com.ihomy.mapper;

import com.ihomy.entity.TouchTag;
import org.apache.ibatis.annotations.Param;
import java.util.List;

public interface TouchTagMapper {
    List<TouchTag> mine(@Param("family") long family, @Param("owner") long owner,
                        @Param("before") Long before, @Param("query") String query);
    TouchTag find(@Param("family") long family, @Param("code") String code);
    int create(@Param("row") TouchTag row);
    int replace(@Param("row") TouchTag row);
    int visit(@Param("family") long family, @Param("code") String code, @Param("revision") long revision);
}
