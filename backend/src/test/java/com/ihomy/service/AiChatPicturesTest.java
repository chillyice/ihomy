package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.mapper.AiTurnMapper;
import com.ihomy.mapper.AiTurnMapper.Owner;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiChatPicturesTest {
    @TempDir Path temp;
    final Owner o=new Owner(1,2);
    static byte[] example() throws Exception {
        var out=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(600,300,BufferedImage.TYPE_INT_RGB),"png",out);
        return out.toByteArray();
    }
    @Test void ownerOnlyAndDeletion() throws Exception {
        var p=new AiChatPictures(temp.toString());
        String id=p.upload(o,new MockMultipartFile("file",example()));
        assertTrue(p.data(o,id,false).startsWith("data:image/"));
        assertNotEquals(p.data(o,id,false),p.data(o,id,true));
        assertThrows(BizException.class,()->p.data(new Owner(3,2),id,false));
        assertThrows(BizException.class,()->p.upload(o,new MockMultipartFile("file","not a picture".getBytes())));
        var mapper=mock(AiTurnMapper.class);
        var sut=new AiWorkspaceService(mapper,null,null,p);
        assertThrows(BizException.class,()->sut.picture(o,"other",id,true));
        when(mapper.canView(o,"here",id)).thenReturn(true);
        assertEquals(p.data(o,id,true),sut.picture(o,"here",id,true).get("dataUrl"));
        when(mapper.history(o,"here")).thenReturn(List.of(new AiTurnMapper.Turn("id","here","title","q","a","DONE",id,null)));
        sut.change(o,"here",null);
        assertThrows(BizException.class,()->p.data(o,id,false));
        assertThrows(BizException.class,()->p.data(o,id,true));
    }

    @Test void visionFormats() {
        for(String protocol: List.of("CHAT","RESPONSES","ANTHROPIC","QWEN","DEEPSEEK")) {
            var c=mock(FamilyAiConfigService.AiConfig.class);
            when(c.chatProtocol()).thenReturn(protocol);
            var messages=List.of(Map.of("role","user","content","q"),Map.of("role","assistant","content","a"),
                    Map.of("role","user","content","which color?"));
            var body=AiChatProtocol.request(c,messages);
            AiChatProtocol.attach(body,c,messages,"data:image/jpeg;base64,QUJD");
            var json=new tools.jackson.databind.ObjectMapper().valueToTree(body);
            var rows=json.path(protocol.equals("RESPONSES")?"input":"messages");
            assertEquals(3,rows.size());
            assertEquals("a",rows.get(1).path("content").asString());
            assertEquals("which color?",rows.at("/2/content/0/text").asString());
            assertEquals(switch(protocol) { case "RESPONSES" -> "input_image"; case "ANTHROPIC" -> "image"; default -> "image_url"; },
                    rows.at("/2/content/1/type").asString());
        }
    }

    @Test void generationAndQuota() throws Exception {
        var p=new AiChatPictures(temp.toString());
        var mapper=mock(AiTurnMapper.class);
        var configs=mock(FamilyAiConfigService.class);
        var ai=mock(AiService.class);
        var c=new FamilyAiConfigService.AiConfig("https://example.invalid","secret","model",30000,"IMAGE","OPENAI",null);
        when(configs.resolveForFeature(2L,"IMAGE")).thenReturn(c);
        when(ai.privatePicture(2L,c,"blue",null)).thenReturn(Map.of("b64_json",Base64.getEncoder().encodeToString(example())));
        var sut=new AiWorkspaceService(mapper,configs,ai,p);
        var t=sut.send(o,"a",null,"blue",null,null,null,true);
        verify(mapper,timeout(15000)).finish(o,"a","","DONE");
        assertTrue(p.data(o,t.outputImage(),false).startsWith("data:image/"));
        var done=t.state("","DONE");
        when(mapper.find(o,"a")).thenReturn(done);
        assertThrows(BizException.class,()->sut.send(o,"a",null,"blue",null,null,null,false));
        when(mapper.history(o,"a")).thenReturn(List.of(done));
        assertThrows(BizException.class,()->sut.send(o,"e","a","edit",null,null,t.outputImage(),true));
        when(mapper.canView(o,"a",t.outputImage())).thenReturn(true);
        var ref = p.data(o,t.outputImage(),false);
        when(ai.privatePicture(2L,c,"edit",ref)).thenReturn(Map.of("b64_json",Base64.getEncoder().encodeToString(example())));
        var edit=sut.send(o,"e","a","edit",null,null,t.outputImage(),true);
        verify(mapper,timeout(15000)).finish(o,"e","","DONE");
        assertNotEquals(t.outputImage(),edit.outputImage());
        assertEquals(t.outputImage(),edit.sourceImage());
        verify(ai).privatePicture(2L,c,"edit",ref);
        when(mapper.imagesUsed(o)).thenReturn(3);
        assertThrows(BizException.class,()->sut.send(o,"b",null,"blue",null,null,null,true));
        verify(ai,times(1)).privatePicture(2L,c,"blue",null);
    }
}
