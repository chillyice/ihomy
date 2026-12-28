package com.ihomy.mapper;

import org.apache.ibatis.annotations.Param;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;

public interface MealMapper {
    String find(@Param("family") long family, @Param("day") LocalDate day, @Param("slot") String slot);
    List<String> range(@Param("family") long family, @Param("start") LocalDate start, @Param("end") LocalDate end);
    int insert(@Param("family") long family, @Param("day") LocalDate day, @Param("slot") String slot,
               @Param("status") String status, @Param("data") String data, @Param("user") long user);
    int replace(@Param("family") long family, @Param("day") LocalDate day, @Param("slot") String slot,
                @Param("revision") long revision, @Param("status") String status,
                @Param("data") String data, @Param("user") long user);
    int restore(@Param("family") long family, @Param("id") long id, @Param("amount") BigDecimal amount);
}
