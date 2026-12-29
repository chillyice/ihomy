package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.mapper.AiTurnMapper.Owner;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

import java.io.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;

/** Only the bounded manifest is parsed. The original and outputs are opaque bytes. */
@Service
@Slf4j
public class AiOfficeSync {
    private static final long MB = 1024L * 1024;
    private static final long LIFE = Duration.ofDays(30).toMillis();
    private static final Pattern ID = Pattern.compile("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}");
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Path root;

    public record Entry(String id, String revision, String name, long expires, long size, int versions, long updated) {}
    public record Download(InputStream stream,long length) {}

    public AiOfficeSync(@Value("${file.upload-dir}") String directory) {
        root=Path.of(directory).toAbsolutePath().normalize().resolve(".ai-private/office");
    }

    private Path folder(Owner o) {
        return root.resolve(Long.toString(o.fid())).resolve(Long.toString(o.uid()));
    }

    private Path path(Owner o,String id) {
        if (!ID.matcher(id).matches()) throw new BizException(ResultCode.NOT_FOUND);
        return folder(o).resolve(id+".pack");
    }

    private static void require(boolean ok) {
        if(!ok) throw new BizException(ResultCode.BAD_REQUEST,"文件包损坏或超过同步限制");
    }

    private static Entry header(Path file,String id) throws IOException {
        long size=Files.size(file);
        require(size>4 && size<=24*MB);
        try(var in=new DataInputStream(Files.newInputStream(file))) {
            int n=in.readInt();
            require(n>0 && n<=65536 && n+4<size);
            var meta=JSON.readTree(in.readNBytes(n));
            String revision=meta.path("revision").asString("");
            String name=meta.path("name").asString("");
            long expires=meta.path("expires").asLong(0);
            long bytes=meta.path("size").asLong(0);
            require(meta.path("format").asInt(0)==1 && id.equals(meta.path("id").asString(""))
                    && ID.matcher(revision).matches() && !name.isBlank() && name.length()<=255
                    && name.matches("(?i)[^/\\\\\\p{Cntrl}]+\\.(csv|docx|xlsx|pdf|txt|md)")
                    && bytes>0 && bytes<=8*MB && expires>0 && expires<=System.currentTimeMillis()+LIFE+300000);
            var versions=meta.path("versions");
            require(versions.isArray() && versions.size()<=100);
            int i=0;
            for(var version:versions) {
                i++;
                var info=version.path("info");
                require(version.path("number").asInt(0)==i && version.path("base").asInt(-1)>=0
                        && version.path("base").asInt(-1)<i && info.isObject() && info.size()>0 && info.size()<=3);
                for(String ext:info.propertyNames()) {
                    long length=info.path(ext).asLong(0);
                    require(Set.of("docx","png","xlsx","txt","md").contains(ext) && length>0 && length<=8*MB);
                    bytes+=length;
                }
            }
            require(bytes+n+4==size);
            return new Entry(id,revision,name,expires,size,i,Files.getLastModifiedTime(file).toMillis());
        } catch(tools.jackson.core.JacksonException | EOFException e) {
            throw new BizException(ResultCode.BAD_REQUEST,"无法读取同步文件");
        }
    }

    private Entry current(Path path,String id) throws IOException {
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) return null;
        var item=header(path,id);
        if(item.expires()>System.currentTimeMillis()) return item;
        Files.deleteIfExists(path);
        return null;
    }

    public synchronized List<Entry> list(Owner o) throws IOException {
        var result=new ArrayList<Entry>();
        if(!Files.isDirectory(folder(o))) return result;
        try(var files=Files.newDirectoryStream(folder(o),"*.pack")) {
            for(var file:files) {
                var name=file.getFileName().toString();
                var item=current(file,name.substring(0,name.length()-5));
                if(item!=null) result.add(item);
            }
        }
        result.sort(Comparator.comparingLong(Entry::updated).reversed());
        return result;
    }

    private static void match(Entry existing,String expected) {
        if(!(existing==null?"":existing.revision()).equals(expected))
            throw new BizException(ResultCode.BAD_REQUEST,"同步版本已变化，请刷新后保留两份");
    }

    public Entry publish(Owner o,String id,String expected,MultipartFile file) throws IOException {
        var dest=path(o,id);
        require(file.getSize()>4 && file.getSize()<=24*MB);
        Files.createDirectories(dest.getParent());
        var temp=Files.createTempFile(dest.getParent(),"incoming-",".tmp");
        try {
            file.transferTo(temp);
            var next=header(temp,id);
            require(next.expires()>System.currentTimeMillis());
            synchronized(this) {
                var existing=current(dest,id);
                if(existing!=null && next.revision().equals(existing.revision())) {
                    require(Files.mismatch(temp,dest)==-1);
                    return existing;
                }
                match(existing,expected);
                if(existing!=null) require(next.expires()==existing.expires() && next.versions()>existing.versions());
                var all=list(o);
                long total=all.stream().filter(e->!e.id().equals(id)).mapToLong(Entry::size).sum()+next.size();
                if(total>128*MB || existing==null && all.size()>=60)
                    throw new BizException(ResultCode.BAD_REQUEST,"同步空间不足，请先移除旧文件");
                Files.move(temp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                return next;
            }
        } finally { Files.deleteIfExists(temp); }
    }

    public synchronized Download read(Owner o,String id,String revision) throws IOException {
        var file=path(o,id);
        var item=current(file,id);
        if(item==null) throw new BizException(ResultCode.NOT_FOUND);
        match(item,revision);
        return new Download(Files.newInputStream(file),item.size());
    }

    public synchronized boolean delete(Owner o,String id,String revision) throws IOException {
        var file=path(o,id);
        var item=current(file,id);
        if(item==null) throw new BizException(ResultCode.NOT_FOUND);
        match(item,revision);
        return Files.deleteIfExists(file);
    }

    @Scheduled(fixedDelay=3600000,initialDelay=300000)
    public void cleanup() {
        if(!Files.isDirectory(root)) return;
        try(var files=Files.walk(root,3)) {
            files.filter(f->Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)).forEach(f->{
                String name=f.getFileName().toString();
                try {
                    synchronized(this) {
                        if(name.endsWith(".pack")) current(f,name.substring(0,name.length()-5));
                        else if(name.endsWith(".tmp") && Files.getLastModifiedTime(f).toMillis()<System.currentTimeMillis()-3600000)
                            Files.deleteIfExists(f);
                    }
                } catch(Exception e) { log.warn("清理过期工作台文件失败",e); }
            });
        } catch(IOException | UncheckedIOException e) { log.warn("扫描工作台目录失败",e); }
    }
}
