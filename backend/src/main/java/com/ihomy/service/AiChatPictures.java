package com.ihomy.service;

import com.ihomy.common.*;
import com.ihomy.mapper.AiTurnMapper.Owner;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

@Slf4j
@Service
public class AiChatPictures {
    private final Path root;

    public AiChatPictures(@Value("${file.upload-dir}") String directory) {
        this.root = Path.of(directory).toAbsolutePath().normalize().resolve(".ai-private");
    }

    private Path path(Owner o, String id, boolean small) {
        if (id == null || !id.matches("[0-9a-f-]{36}")) throw new BizException(ResultCode.NOT_FOUND);
        return root.resolve(Long.toString(o.fid())).resolve(Long.toString(o.uid())).resolve(id+(small?".thumb":".image"));
    }

    String upload(Owner owner, MultipartFile file) {
        if (file.isEmpty() || file.getSize()>10*1024*1024)
            throw new BizException(ResultCode.BAD_REQUEST,"请选择 10 MB 以内的一张图片");
        String id = UUID.randomUUID().toString();
        try {
            Path tmp = Files.createTempFile("ai-input-",".tmp");
            try {
                file.transferTo(tmp);
                save(owner,id,tmp,1600);
                return id;
            } finally { Files.deleteIfExists(tmp); }
        } catch (IOException | RuntimeException e) {
            remove(owner,id);
            throw new BizException(ResultCode.BAD_REQUEST,"图片读取失败，请使用静态 JPEG 或 PNG");
        }
    }

    void generated(Owner owner,String id,Map<String,Object> image) throws IOException {
        Path tmp;
        if (image.get("b64_json") instanceof String data && !data.isBlank()) {
            byte[] decoded = RemoteImage.decodeBase64(data);
            tmp = Files.createTempFile("ai-output-",".tmp");
            try { Files.write(tmp,decoded); }
            catch (IOException e) { Files.deleteIfExists(tmp); throw e; }
        } else if (image.get("url") instanceof String url && url.startsWith("https://")) {
            tmp = RemoteImage.fetchToTemp(url);
        } else throw new IOException("missing generated image");
        try { save(owner,id,tmp,2048); }
        finally { Files.deleteIfExists(tmp); }
    }

    private void save(Owner owner,String id,Path tmp,int size) throws IOException {
        Path full = path(owner,id,false);
        Files.createDirectories(full.getParent());
        for (boolean small : new boolean[]{false,true}) {
            try (var stream = ImageIO.createImageInputStream(tmp.toFile())) {
                var image = PhotoThumbnail.chatImage(stream,small ? 360 : size);
                if (image == null || image.bytes().length>5*1024*1024) throw new IOException("unsupported picture");
                Files.write(path(owner,id,small),image.bytes(),StandardOpenOption.CREATE_NEW);
            }
        }
    }

    String data(Owner owner,String id,boolean preview) {
        try {
            var bytes = Files.readAllBytes(path(owner,id,preview));
            if (bytes.length==0) throw new IOException();
            return (bytes[0]==(byte)0x89 ? "data:image/png;base64," : "data:image/jpeg;base64,")
                    + Base64.getEncoder().encodeToString(bytes);
        } catch (IOException e) {
            throw new BizException(ResultCode.NOT_FOUND,"图片已失效");
        }
    }

    void remove(Owner owner,String id) {
        if (id==null) return;
        for (boolean small : new boolean[]{true,false}) {
            try { Files.deleteIfExists(path(owner,id,small)); }
            catch (IOException e) { log.warn("移除 AI 会话图片失败",e); }
        }
    }
}
