package com.ihomy.service;

import com.ihomy.common.*;
import com.ihomy.mapper.AiTurnMapper;
import com.ihomy.mapper.AiTurnMapper.Owner;
import com.ihomy.mapper.AiTurnMapper.Turn;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.*;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
@Slf4j
@RequiredArgsConstructor
public class AiWorkspaceService {
    private final AiTurnMapper turns;
    private final FamilyAiConfigService configs;
    private final AiService ai;
    private final AiChatPictures pictures;
    private static final int DAILY_IMAGES=3;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int DAILY = 20;
    // Single production instance. Only one upstream generation may occupy the small heap.
    private Job active;
    private boolean probing;

    private static final class Job {
        final Owner owner;
        final Turn turn;
        final StringBuffer text = new StringBuffer();
        final long started = System.currentTimeMillis();
        volatile HttpURLConnection connection;
        volatile boolean cancelled;
        Job(Owner owner, Turn turn) { this.owner = owner; this.turn = turn; }
        void cancel() {
            cancelled = true;
            var c = connection;
            if (c != null) Thread.startVirtualThread(c::disconnect);
        }
    }

    public record Inbox(List<Turn> threads, int remaining, String provider, int imageRemaining, String imageProvider) {}

    public synchronized Inbox inbox(Owner owner) {
        var config = configs.resolveForFeature(owner.fid(), AiConst.FEATURE_CHAT);
        String host = config == null || config.baseUrl() == null ? "" : java.net.URI.create(config.baseUrl()).getHost();
        var image = configs.resolveForFeature(owner.fid(),AiConst.FEATURE_IMAGE);
        String imageHost = image==null || image.baseUrl()==null || image.apiKey()==null ? "" : java.net.URI.create(image.baseUrl()).getHost();
        return new Inbox(turns.recent(owner).stream().map(t -> snapshot(owner,t)).toList(),
                Math.max(0, DAILY - turns.used(owner)), host == null ? "" : host,
                Math.max(0,DAILY_IMAGES-turns.imagesUsed(owner)),imageHost==null ? "" : imageHost);
    }

    public synchronized List<Turn> history(Owner owner, String thread) {
        return turns.history(owner,thread).reversed().stream().map(t -> snapshot(owner,t)).toList();
    }

    public synchronized Turn live(Owner owner, String id) {
        if (active != null && !active.cancelled && active.owner.equals(owner) && active.turn.id().equals(id))
            return snapshot(owner,active.turn);
        return get(owner,id);
    }

    public synchronized Turn get(Owner owner, String id) {
        Turn t = turns.find(owner,id);
        if (t == null) throw new BizException(ResultCode.NOT_FOUND);
        return snapshot(owner,t);
    }

    private Turn snapshot(Owner o, Turn t) {
        if (!"RUNNING".equals(t.status())) return t;
        if (active != null && active.owner.equals(o) && active.turn.id().equals(t.id())) {
            return t.state(active.text.toString(),"RUNNING");
        }
        // A previous JVM died. Never replay a possibly billed request on restart.
        turns.finish(o,t.id(),t.reply(),"FAILED");
        return t.state(t.reply(),"FAILED");
    }

    public Turn send(Owner o, String id, String thread, String prompt, String retryOf) {
        return send(o,id,thread,prompt,retryOf,null,null,false);
    }

    public Map<String,String> picture(Owner owner,String thread,String picture,boolean preview) {
        if (!turns.canView(owner,thread,picture)) throw new BizException(ResultCode.NOT_FOUND);
        return Map.of("dataUrl",pictures.data(owner,picture,preview));
    }

    public synchronized Turn send(Owner o, String id, String thread, String prompt, String retryOf,
                                  org.springframework.web.multipart.MultipartFile upload,String source,boolean draw) {
        var existing = turns.find(o,id);
        if (existing != null) {
            if (!existing.prompt().equals(prompt) || !existing.threadId().equals(thread == null ? id : thread)
                    || draw != (existing.outputImage()!=null)
                    || (upload!=null && existing.sourceImage()==null)
                    || (upload==null && retryOf==null && !java.util.Objects.equals(source,existing.sourceImage())))
                throw new BizException(ResultCode.BAD_REQUEST);
            return snapshot(o,existing);
        }
        if (active != null || probing) throw new BizException(ResultCode.BAD_REQUEST, "AI 正在生成，请稍后再试");
        if (turns.used(o) >= DAILY) throw new BizException(ResultCode.BAD_REQUEST, "今日聊天额度已用完");
        if (draw && turns.imagesUsed(o)>=DAILY_IMAGES) throw new BizException(ResultCode.BAD_REQUEST,"今日生图额度已用完");
        var config = configs.resolveForFeature(o.fid(),draw ? AiConst.FEATURE_IMAGE : AiConst.FEATURE_CHAT);
        if (config == null || config.apiKey() == null || config.apiKey().isBlank() || config.baseUrl() == null)
            throw new BizException(ResultCode.BAD_REQUEST, draw ? "请先配置家庭绘图模型" : "请先配置家庭聊天模型");
        List<Turn> previous = thread == null ? List.of() : turns.history(o,thread);
        if (thread != null && previous.isEmpty()) throw new BizException(ResultCode.NOT_FOUND);
        if (previous.size() >= 100) throw new BizException(ResultCode.BAD_REQUEST, "会话已满，请新建对话");
        if (retryOf != null && (previous.isEmpty() || !previous.getFirst().id().equals(retryOf)
                || !previous.getFirst().prompt().equals(prompt))) throw new BizException(ResultCode.BAD_REQUEST);
        String title = previous.isEmpty() ? prompt.replaceAll("\\s+", " ") : previous.getFirst().title();
        title = title.substring(0,title.offsetByCodePoints(0,Math.min(32,title.codePointCount(0,title.length()))));
        if (retryOf != null) {
            var original = previous.getFirst();
            if (original.outputImage()!=null || upload!=null || draw) throw new BizException(ResultCode.BAD_REQUEST);
            source = original.sourceImage();
        }
        if (source!=null && (upload!=null || thread==null || !turns.canView(o,thread,source)))
            throw new BizException(ResultCode.NOT_FOUND);
        String output = draw ? UUID.randomUUID().toString() : null;
        ai.requireConsent(o.fid(), draw ? AiConst.FEATURE_IMAGE : AiConst.FEATURE_CHAT, config);
        if (upload!=null) source=pictures.upload(o,upload);
        Turn t = new Turn(id,thread == null ? id : thread,title,prompt,"","RUNNING",source,output);
        try {
            turns.insert(o,t);
        } catch (RuntimeException e) {
            if (upload!=null) pictures.remove(o,source);
            throw e;
        }
        Job job = new Job(o,t);
        active = job;
        var trace = MDC.getCopyOfContextMap();
        Thread.startVirtualThread(() -> AiConsentService.runFor(o.uid(), o.fid(),
                () -> generate(job,config,previous,retryOf!=null,trace)));
        return t;
    }

    static List<Map<String,String>> context(List<Turn> history, String prompt, boolean retry) {
        return context(history,prompt,retry,6);
    }

    static List<Map<String,String>> context(List<Turn> history, String prompt, boolean retry, int rounds) {
        var messages = new LinkedList<Map<String,String>>();
        int left = 24000;
        String last = retry ? prompt : null;
        for (var t : history) {
            if (!"DONE".equals(t.status()) || t.outputImage()!=null || t.prompt().equals(last)) continue;
            left -= t.prompt().length()+t.reply().length();
            if (left < 0 || messages.size() >= rounds * 2) break;
            messages.addFirst(Map.of("role","assistant","content",t.reply()));
            messages.addFirst(Map.of("role","user","content",t.prompt()));
            last = t.prompt();
        }
        messages.add(Map.of("role","user","content",prompt));
        return messages;
    }

    private void generate(Job j, FamilyAiConfigService.AiConfig c, List<Turn> previous, boolean retry, Map<String,String> trace) {
        if (trace != null) MDC.setContextMap(trace);
        boolean ok = false;
        try {
            if(j.cancelled) return;
            String source = j.turn.sourceImage()==null ? null : pictures.data(j.owner,j.turn.sourceImage(),false);
            if(j.cancelled) return;
            if (j.turn.outputImage()!=null) {
                var image = ai.privatePicture(j.owner.fid(),c,j.turn.prompt(),source);
                if (!j.cancelled) {
                    pictures.generated(j.owner,j.turn.outputImage(),image);
                    ok=true;
                }
            } else {
                int rounds = c.chatRounds()==null ? 6 : Math.clamp(c.chatRounds(),0,12);
                var messages = context(previous,j.turn.prompt(),retry,rounds);
                var request = AiChatProtocol.request(c,messages);
                if(source!=null) AiChatProtocol.attach(request,c,messages,source);
                byte[] body = JSON.writeValueAsBytes(request);
                ai.requireConsent(j.owner.fid(), AiConst.FEATURE_CHAT, c);
                invoke(c,body,120000,
                        conn -> { j.connection = conn; if (j.cancelled) throw new java.util.concurrent.CancellationException(); },
                        input -> read(input,j.text,() -> j.cancelled));
                ok = !j.text.isEmpty() && !j.cancelled;
            }
        } catch (Exception ex) {
            if (!j.cancelled) log.warn("Chat interrupted id={} type={}",j.turn.id(),ex.getClass().getSimpleName());
        } finally {
            synchronized (this) {
                try {
                    if (!j.cancelled) turns.finish(j.owner,j.turn.id(),j.text.toString(),ok ? "DONE" : "FAILED");
                } finally { active = null; }
            }
            if(j.turn.outputImage()!=null && (!ok || j.cancelled)) pictures.remove(j.owner,j.turn.outputImage());
            if(j.turn.outputImage()==null) ai.logCall(j.owner.fid(),AiConst.FEATURE_CHAT,c,ok ? "SUCCESS" : "FAIL",
                    (int)(System.currentTimeMillis()-j.started),ok ? null : "interrupted");
            MDC.clear();
        }
    }

    private void invoke(FamilyAiConfigService.AiConfig c, byte[] body, int cap,
                        java.util.function.Consumer<HttpURLConnection> connected,
                        ThirdPartyHttp.StreamReader consume) throws IOException {
        var headers = AiChatProtocol.headers(c,ai.decryptIfEnc(c.apiKey()));
        ThirdPartyHttp.aiStream(AiChatProtocol.endpoint(c),headers,body,
                c.timeoutMs() == null ? cap : Math.clamp(c.timeoutMs(),1000,cap),connected,consume);
    }

    public Map<String,Object> probe(Long family, Long id) {
        var c = configs.probeConfig(family,id);
        var body = JSON.writeValueAsBytes(AiChatProtocol.request(c,
                List.of(Map.of("role","user","content","Reply with OK only."))));
        synchronized (this) {
            if (probing || active != null) throw new BizException(ResultCode.BAD_REQUEST,"AI 忙，请稍后再试");
            probing = true;
        }
        long start = System.nanoTime();
        var connection = new java.util.concurrent.atomic.AtomicReference<HttpURLConnection>();
        var timer = Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(25000);
                var current = connection.get();
                if (current != null) current.disconnect();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            var out = new StringBuffer();
            invoke(c,body,20000,connection::set,input -> read(input,out,() -> false));
            if (out.toString().isBlank()) throw new IOException("empty response");
            return Map.of("elapsedMs",(System.nanoTime()-start)/1_000_000);
        } catch (Exception e) {
            log.warn("AI probe model={} failure={}",id,e.getClass().getSimpleName());
            String message = e instanceof java.net.SocketTimeoutException ? "模型响应超时" :
                    e instanceof IOException && e.getMessage()!=null && e.getMessage().matches("AI HTTP [0-9]{3}")
                            ? e.getMessage() : "请检查服务地址、协议、模型和密钥";
            throw new BizException(ResultCode.BAD_REQUEST,"连接测试失败，" + message);
        } finally {
            timer.interrupt();
            synchronized (this) { probing = false; }
        }
    }

    private static void appendText(StringBuffer out, String text) throws IOException {
        if (out.length()+text.length()>48000) throw new IOException("output limit");
        out.append(text);
    }

    static void read(InputStream input, StringBuffer out, java.util.function.BooleanSupplier stopped) throws IOException {
        var reader = new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8));
        String line;
        boolean finished = false;
        while (!stopped.getAsBoolean() && (line=reader.readLine()) != null) {
            if (line.isBlank() || line.startsWith(":")) continue;
            boolean stream = line.startsWith("data:");
            if (!stream && !line.startsWith("{")) continue;
            String value = stream ? line.substring(5).strip() : line;
            if (value.isBlank()) continue;
            if ("[DONE]".equals(value)) return;
            var root = JSON.readTree(value);
            String type = root.path("type").asString("");
            if (root.hasNonNull("error") || type.equals("error") || type.equals("response.failed")
                    || type.equals("response.incomplete")) throw new IOException("upstream error");
            if (type.equals("response.completed") || type.equals("message_stop")) return;
            if (type.equals("content_block_start") && "text".equals(root.at("/content_block/type").asString(""))) {
                appendText(out,root.at("/content_block/text").asString(""));
                continue;
            }
            if (type.equals("response.output_text.delta")) {
                appendText(out,root.path("delta").asString(""));
                continue;
            }
            if (type.equals("content_block_delta") && root.path("delta").path("type").asString("").equals("text_delta")) {
                appendText(out,root.path("delta").path("text").asString(""));
                continue;
            }
            if (!stream && (root.has("output") || root.has("content"))) {
                for (var item : root.path("output"))
                    for (var part : item.path("content"))
                        if ("output_text".equals(part.path("type").asString(""))) appendText(out,part.path("text").asString(""));
                for (var part : root.path("content"))
                    if ("text".equals(part.path("type").asString(""))) appendText(out,part.path("text").asString(""));
                return;
            }
            var choice = root.path("choices").path(0);
            String delta = choice.path(stream ? "delta" : "message").path("content").asString("");
            appendText(out,delta);
            if (!stream) return;
            finished |= choice.path("finish_reason").isString();
        }
        if (!finished) throw new EOFException();
    }

    public synchronized Turn stop(Owner o,String id) {
        Turn t = get(o,id);
        if ("RUNNING".equals(t.status())) {
            active.cancel();
            turns.finish(o,id,t.reply(),"STOPPED");
        }
        return get(o,id);
    }

    public synchronized boolean change(Owner o,String thread,String title) {
        var history=turns.history(o,thread);
        if (history.isEmpty()) throw new BizException(ResultCode.NOT_FOUND);
        if (title == null) {
            if (active != null && active.owner.equals(o) && active.turn.threadId().equals(thread)) active.cancel();
            turns.erase(o,thread);
            var ids = new HashSet<String>();
            for (var turn : history) {
                ids.add(turn.sourceImage());
                ids.add(turn.outputImage());
            }
            ids.forEach(id -> pictures.remove(o,id));
        } else turns.rename(o,thread,title);
        return true;
    }

    @Scheduled(fixedDelay=10000)
    public synchronized void expire() {
        if (active != null && !active.cancelled && System.currentTimeMillis()-active.started>150000)
            stop(active.owner,active.turn.id());
    }

    @Scheduled(cron="0 15 3 * * *")
    public void purge() { turns.purge(); }
}
