package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.mapper.AiTurnMapper.Owner;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import org.springframework.mock.web.MockMultipartFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AiOfficeSyncTest {
    @TempDir Path temp;
    final Owner owner=new Owner(1,2);
    final String id=UUID.randomUUID().toString();
    final long expires=System.currentTimeMillis()+86400000;
    MockMultipartFile pack(String revision,boolean extra,long expiry) throws IOException {
        var versions=extra?List.of(Map.of("number",1,"base",0,"info",Map.of("txt",2))):List.of();
        var manifest=new tools.jackson.databind.ObjectMapper().writeValueAsBytes(Map.of("id",id,"name","月报.txt","format",1,
                "revision",revision,"size",2,"expires",expiry,"versions",versions));
        var b=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(b)) {
            out.writeInt(manifest.length);
            out.write(manifest);
            out.writeBytes(extra?"v0v1":"v0");
        }
        return new MockMultipartFile("file",b.toByteArray());
    }
    @Test void ownerOnlyAndRoundTrip() throws Exception {
        var sync=new AiOfficeSync(temp.toString());
        String r=UUID.randomUUID().toString();
        var upload=pack(r,false,expires);
        assertEquals("月报.txt",sync.publish(owner,id,"",upload).name());
        assertEquals(r,sync.publish(owner,id,"",pack(r,false,expires)).revision());
        for(var other:List.of(new Owner(1,3),new Owner(2,2))) {
            assertTrue(sync.list(other).isEmpty());
            assertThrows(BizException.class,()->sync.read(other,id,r));
            assertThrows(BizException.class,()->sync.delete(other,id,r));
        }
        try(var in=sync.read(owner,id,r).stream()){assertArrayEquals(upload.getInputStream().readAllBytes(),in.readAllBytes());}
        assertTrue(sync.delete(owner,id,r));
        assertTrue(sync.list(owner).isEmpty());
    }
    @Test void staleDevicesCannotOverwriteOrRemove() throws Exception {
        var sync=new AiOfficeSync(temp.toString());
        String a=UUID.randomUUID().toString(),b=UUID.randomUUID().toString();
        sync.publish(owner,id,"",pack(a,false,expires));
        assertEquals(1,sync.publish(owner,id,a,pack(b,true,expires)).versions());
        assertThrows(BizException.class,()->sync.publish(owner,id,a,pack(UUID.randomUUID().toString(),true,expires)));
        assertThrows(BizException.class,()->sync.delete(owner,id,a));
        assertThrows(BizException.class,()->sync.read(owner,id,a));
        assertEquals(b,sync.list(owner).getFirst().revision());
    }
    @Test void boundsAndCleanup() throws Exception {
        var sync=new AiOfficeSync(temp.toString());
        String rev=UUID.randomUUID().toString();
        assertThrows(BizException.class,()->sync.publish(owner,"../"+id,"",pack(rev,false,expires)));
        assertThrows(BizException.class,()->sync.publish(owner,id,"",pack(rev,false,1)));
        assertThrows(BizException.class,()->sync.publish(owner,id,"",new MockMultipartFile("file",new byte[24])));
        try(var paths=Files.walk(temp)){assertFalse(paths.anyMatch(Files::isRegularFile));}
        sync.publish(owner,id,"",pack(rev,false,expires));
        pack(rev,false,1).transferTo(temp.resolve(".ai-private/office/2/1/"+id+".pack"));
        sync.cleanup();
        assertTrue(sync.list(owner).isEmpty());
    }
}
