package com.ihomy.service;

import com.ihomy.common.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;

class AiCsvReportTest {
    private AiCsvReport read(String csv, boolean refunds, boolean line) {
        return AiCsvReport.read(new MockMultipartFile("file",csv.getBytes(StandardCharsets.UTF_8)),refunds,line);
    }

    @Test void refundsAndEmpty() {
        var csv="\ufeff日期,金额,备注\r\n2026-1-2,100,\"备注,隐私\"\r\n2026-01,200,x\n2026-01,-50,x\n2026-02,300,x\n2026-02,,x";
        var a=read(csv,true,false);
        assertTrue(a.summary().contains("2026-01　250.00"));
        assertTrue(a.summary().contains("2026-02　300.00　环比 20%"));
        assertTrue(a.summary().contains("排除空金额 1"));
        assertFalse(a.summary().contains("隐私"));
        var b=read(csv,false,true);
        assertTrue(b.summary().contains("2026-02　300.00　环比 0%"));
        assertTrue(b.summary().contains("排除退款 1"));
        assertNotEquals(a.png(),b.png());
        assertEquals((byte)0x89, Base64.getDecoder().decode(a.png())[0]);
    }

    @Test void zerosAndGaps() {
        var report=read("month,amount\n2025-12,0\n2026-01,0.10\n2026-01,0.20\n2026-03,\"1,000.50\"",true,true);
        assertTrue(report.summary().contains("0.30　环比 不可计算"));
        assertTrue(report.summary().contains("1000.50　环比 不可计算"));
    }

    @Test void rejectsBadData() {
        for (String csv : new String[]{"日期,金额\n2026-02-29,3", "日期,金额\n2026-01,=123", "日期,金额,金额\n2026-01,2,3",
                "日期,金额\n2026-01,1.005","日期,金额\n2026-01,","a,b\n1,2"}) {
            assertThrows(BizException.class,()->read(csv,true,false));
        }
    }

    @Test void rowBudget() {
        var csv="日期,金额\n"+"2026-01,100\n".repeat(50000);
        assertTrue(read(csv,true,false).summary().contains("5000000.00"));
        assertThrows(BizException.class,()->read(csv+"2026-01,10",true,false));
    }
}
