package com.desktopcat.server.wiki;

import com.desktopcat.server.record.dto.*;
import com.desktopcat.server.record.service.PersonalRecordService;
import com.desktopcat.server.wiki.WikiModels.Access;
import com.desktopcat.server.wiki.WikiOrganizationModels.*;
import jakarta.annotation.PreDestroy;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Both executors submit the same bounded, source-versioned compilation contract. */
@Service
@Profile("postgres")
public class WikiOrganizationService {
    private final WikiOrganizationDao tasks;
    private final WikiDao wiki;
    private final PersonalRecordService records;
    private final WikiOrganizationCompiler compiler;
    private final TransactionTemplate transaction;
    private final Set<String> active = ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(4),
            runnable -> { var thread = new Thread(runnable,"wiki-organization"); thread.setDaemon(true); return thread; });
    private static final Set<String> ACTIVE = Set.of("WAITING_LOCAL","QUEUED","RUNNING");
    private static final Set<String> KINDS = Set.of("OVERVIEW","TOPIC","DECISION","STATUS");
    private static final Pattern SOURCE_LINK = Pattern.compile("\\]\\(/knowledge\\?doc=(\\d+)\\)");

    public WikiOrganizationService(WikiOrganizationDao tasks, WikiDao wiki, PersonalRecordService records,
            WikiOrganizationCompiler compiler, TransactionTemplate transaction) {
        this.tasks=tasks; this.wiki=wiki; this.records=records; this.compiler=compiler; this.transaction=transaction;
    }

    public List<SourceOption> options(long userId, String type) { return tasks.options(userId,type); }

    /** MCP can select the same bounded workflow without first visiting the website. */
    public TaskDetail createLocal(Access access,String recordType,String topic,List<Long> sourceIds,Long targetId) {
        requireLocalWrite(access);
        return create(access.userId(),new Request("LOCAL",recordType,topic,sourceIds,targetId));
    }

    public TaskDetail create(long userId, Request request) {
        if (request == null || !Set.of("LOCAL","SERVER").contains(Objects.toString(request.mode(),""))) throw bad("请选择本机 Codex 或服务器豆包。");
        if (request.topic()==null || request.topic().isBlank() || request.topic().length()>120) throw bad("专题名称为1至120个字符。");
        if (request.recordType()==null || request.recordType().isBlank() || request.recordType().length()>20) throw bad("请选择一个已有文章分组。");
        if (request.sourceIds()==null || request.sourceIds().isEmpty() || request.sourceIds().size()>12
                || request.sourceIds().stream().anyMatch(id -> id==null || id<=0)) throw bad("每批请选择1至12篇原文章。");
        var ids = new TreeSet<>(request.sourceIds());
        Integer targetVersion = null;
        if (request.targetId()!=null) {
            var target = requireTarget(userId,request.targetId(),request.recordType());
            targetVersion = target.version();
            for (var source : wiki.sources(userId,request.targetId())) {
                if (!source.available()) throw bad("现有专题有已停用来源，请先修复来源或新建专题。");
                ids.add(source.recordId());
            }
        }
        if (ids.size()>12) throw bad("现有专题与新增来源合计超过12篇，请拆分专题。");
        var snapshots = new ArrayList<SourceSnapshot>();
        int characters=0;
        for (long id : ids) {
            var source = original(userId,id,request.recordType());
            characters += source.content().length();
            snapshots.add(new SourceSnapshot(id,source.version()));
        }
        if (characters>30000) throw bad("本批原文合计超过30000字符，请减少所选文章；系统不会截断原文。");
        String id=UUID.randomUUID().toString();
        var task = new Task(id,userId,request.mode(),request.recordType(),request.topic().trim(),
                "LOCAL".equals(request.mode())?"WAITING_LOCAL":"QUEUED",request.targetId(),targetVersion,null,Instant.now(),Instant.now());
        try {
            transaction.executeWithoutResult(status -> {
                tasks.insert(task);
                for (var source:snapshots) tasks.addSource(userId,id,source.recordId(),source.version());
            });
        } catch (DuplicateKeyException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"已有待处理的整理任务，请先完成或取消。",conflict);
        }
        if ("SERVER".equals(task.mode())) {
            active.add(id);
            try { workers.execute(() -> runServer(userId,id)); }
            catch (RejectedExecutionException busy) { active.remove(id); tasks.status(userId,id,"FAILED","整理队列已满，请稍后重新创建任务。"); }
        }
        return detail(userId,id);
    }

    public List<TaskDetail> recent(long userId) {
        return tasks.recent(userId).stream().map(task -> detail(userId,task.taskId())).toList();
    }

    public TaskDetail detail(long userId,String taskId) {
        var task=require(userId,taskId,false);
        if ("SERVER".equals(task.mode()) && Set.of("QUEUED","RUNNING").contains(task.status()) && !active.contains(taskId)) {
            tasks.status(userId,taskId,"FAILED","服务器重启中断了本次整理。未自动重试，避免重复模型费用；请重新创建任务。");
            task=require(userId,taskId,false);
        }
        return new TaskDetail(task,tasks.sources(userId,taskId),tasks.results(userId,taskId),instruction(task),
                Objects.requireNonNullElse(tasks.usageInfo(userId,taskId),Map.of()));
    }

    public Map<String,Object> source(long userId,String taskId,long recordId,int offset,int limit) {
        var task=require(userId,taskId,false);
        if (!ACTIVE.contains(task.status())) throw conflict("此任务已结束，请查看结果或重新创建任务。");
        var snapshot=tasks.sources(userId,taskId).stream().filter(s -> s.recordId()==recordId).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"该文章不在任务授权的来源中。"));
        var record=currentSource(task,snapshot);
        if (offset<0 || offset>record.content().length() || limit<1 || limit>12000) throw bad("正文分页范围无效，每次最多12000字符。");
        int end=Math.min(offset+limit,record.content().length());
        var result=new LinkedHashMap<String,Object>();
        result.put("recordId",recordId); result.put("title",record.title()); result.put("version",record.version());
        result.put("content",record.content().substring(offset,end)); result.put("totalCharacters",record.content().length());
        result.put("nextOffset",end<record.content().length()?end:null);
        return result;
    }

    public Map<String,Object> target(long userId,String taskId) {
        var task=require(userId,taskId,false);
        if (task.targetId()==null) return Map.of();
        var page=requireTarget(userId,task.targetId(),task.recordType());
        if (page.version()!=task.targetVersion()) throw conflict("专题版本已变化，请重新创建任务。");
        return Map.of("recordId",page.recordId(),"version",page.version(),"title",page.title(),"content",page.content());
    }

    public TaskDetail cancel(long userId,String id) {
        transaction.executeWithoutResult(status -> {
            var task=require(userId,id,true);
            if (ACTIVE.contains(task.status())) tasks.status(userId,id,"CANCELLED",null);
        });
        return detail(userId,id);
    }

    public TaskDetail complete(Access access,String id,Completion completion) {
        requireLocalWrite(access);
        var task=require(access.userId(),id,false);
        if (!"LOCAL".equals(task.mode())) throw conflict("服务器任务不能通过本机接口回传。");
        publish(access.userId(),id,completion);
        return detail(access.userId(),id);
    }

    public TaskDetail cancelLocal(Access access,String id) {
        requireLocalWrite(access);
        var task=require(access.userId(),id,false);
        if (!"LOCAL".equals(task.mode())) throw conflict("服务器任务不能通过本机接口取消。");
        return cancel(access.userId(),id);
    }

    private static void requireLocalWrite(Access access) {
        if (!access.libraryWide() || !access.writable()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "本机整理需要知识库范围的可写凭证。");
    }

    private void runServer(long userId,String id) {
        try {
            boolean claimed=Boolean.TRUE.equals(transaction.execute(status -> {
                var task=require(userId,id,true);
                if (!"QUEUED".equals(task.status())) return false;
                tasks.status(userId,id,"RUNNING",null); return true;
            }));
            if (!claimed) return;
            var task=require(userId,id,false);
            var sources=tasks.sources(userId,id).stream().map(s -> {
                var record=currentSource(task,s);
                return new Source(record.recordId(),Objects.toString(record.title(),"未命名文章"),record.version(),record.content());
            }).toList();
            Source existing=null;
            if (task.targetId()!=null) {
                var page=requireTarget(userId,task.targetId(),task.recordType());
                if (page.version()!=task.targetVersion()) throw conflict("专题版本已变化，请重新创建任务。");
                existing=new Source(page.recordId(),page.title(),page.version(),page.content());
            }
            var result=compiler.compile(new Input(task.topic(),task.recordType(),sources,existing));
            tasks.usage(userId,id,result.model(),result.usage()==null?null:result.usage().get("inputTokens"),
                    result.usage()==null?null:result.usage().get("outputTokens"));
            publish(userId,id,new Completion(result.pages()));
        } catch (Exception error) {
            String reason=error instanceof ResponseStatusException response ? response.getReason() : error.getMessage();
            transaction.executeWithoutResult(status -> {
                var task=require(userId,id,true);
                if (ACTIVE.contains(task.status())) tasks.status(userId,id,"FAILED",Objects.toString(reason,error.getClass().getSimpleName()));
            });
        } finally { active.remove(id); }
    }

    private void publish(long userId,String id,Completion completion) {
        transaction.executeWithoutResult(status -> {
            var task=require(userId,id,true);
            if ("COMPLETED".equals(task.status())) return; // Retried MCP delivery is idempotent.
            if (!Set.of("WAITING_LOCAL","RUNNING").contains(task.status())) throw conflict("任务已取消或结束，不能回传。");
            var snapshots=tasks.sources(userId,id);
            var ids=new TreeSet<Long>(); snapshots.forEach(s -> ids.add(s.recordId()));
            if (task.targetId()!=null) ids.add(task.targetId());
            tasks.lockRecords(userId,new ArrayList<>(ids));
            for (var snapshot:snapshots) currentSource(task,snapshot);
            if (task.targetId()!=null && requireTarget(userId,task.targetId(),task.recordType()).version()!=task.targetVersion())
                throw conflict("专题版本已变化，未覆盖新内容。请重新创建任务。");
            validateCompletion(task,snapshots,completion);
            for (var draft:completion.pages()) {
                long recordId;
                String body=draft.content().split("<!-- wiki-sources -->",2)[0].trim()+"\n\n<!-- wiki-sources -->\n## 来源\n";
                for (long sourceId:new TreeSet<>(draft.sourceIds())) body+="\n- [来源 "+sourceId+"](/knowledge?doc="+sourceId+")";
                if (body.length()>12000) throw bad("正文连同来源链接超过12000字符，请精简或拆分知识页面。");
                if (draft.recordId()==null) {
                    var saved=records.createRecord(userId,new PersonalRecordCreateDto(task.recordType(),draft.title().trim(),body,
                            LocalDate.now(ZoneId.of("Asia/Shanghai")),null,false,true,null,null,"PRIVATE"));
                    recordId=saved.recordId();
                    wiki.insertPage(userId,recordId,"desktop-cat","topics/"+recordId,draft.kind());
                } else {
                    recordId=draft.recordId();
                    var current=records.getRecord(userId,recordId);
                    records.updateRecord(userId,recordId,new PersonalRecordUpdateDto(current.recordType(),draft.title().trim(),body,
                            current.recordDate(),current.mood(),current.recallEnabled(),current.ragEnabled(),draft.version(),
                            current.coverImageKey(),current.homeExcerpt(),current.visibility()));
                    var page=wiki.page(userId,recordId);
                    wiki.updateMetadata(userId,recordId,page.slug(),draft.kind());
                    wiki.deleteSources(userId,recordId);
                }
                tasks.markCompiled(userId,recordId);
                for (var snapshot:snapshots) if (draft.sourceIds().contains(snapshot.recordId()))
                    wiki.addSource(userId,recordId,snapshot.recordId(),snapshot.version());
                tasks.addResult(userId,id,recordId);
            }
            tasks.status(userId,id,"COMPLETED",null);
        });
    }

    private void validateCompletion(Task task,List<SourceSnapshot> snapshots,Completion completion) {
        if (completion==null || completion.pages()==null || completion.pages().isEmpty() || completion.pages().size()>3) throw bad("每批回传1至3个知识页面。");
        if (task.targetId()!=null && completion.pages().size()!=1) throw bad("更新专题时只允许回传该专题的完整新版本。");
        var allowed=new HashSet<Long>(); snapshots.forEach(s -> allowed.add(s.recordId()));
        var covered=new HashSet<Long>();
        for (var page:completion.pages()) {
            if (!Objects.equals(task.targetId(),page.recordId()) || !Objects.equals(task.targetVersion(),page.version())) throw bad("回传目标或版本与任务不一致。");
            if (page.title()==null || page.title().isBlank() || page.title().length()>120 || page.content()==null || page.content().isBlank()
                    || page.content().length()>12000 || !KINDS.contains(Objects.toString(page.kind(),""))) throw bad("页面标题、正文或用途无效；单页正文最多12000字符。");
            if (page.sourceIds()==null || page.sourceIds().isEmpty() || !allowed.containsAll(page.sourceIds())) throw bad("页面引用了不在本任务中的来源。");
            boolean cited=false;
            var links=SOURCE_LINK.matcher(page.content());
            while (links.find()) {
                long linked;
                try { linked=Long.parseLong(links.group(1)); } catch (NumberFormatException invalid) { throw bad("来源链接ID无效。"); }
                if (!page.sourceIds().contains(linked)) throw bad("正文引用必须列入该页面的sourceIds。");
                cited=true;
            }
            if (!cited) throw bad("正文需要使用 [来源ID](/knowledge?doc=ID) 标注结论依据。");
            covered.addAll(page.sourceIds());
        }
        if (!covered.containsAll(allowed)) throw bad("本批有来源未被整理结果覆盖，请补充或缩小任务范围。");
    }

    private PersonalRecordDetailDto currentSource(Task task,SourceSnapshot snapshot) {
        var source=original(task.userId(),snapshot.recordId(),task.recordType());
        if (source.version()!=snapshot.version()) throw conflict("来源文章版本已变化，未保存过期整理结果。请重新创建任务。");
        return source;
    }
    private PersonalRecordDetailDto original(long userId,long id,String type) {
        var record=records.getRecord(userId,id);
        var page=wiki.page(userId,id);
        if (!record.ragEnabled() || !type.equals(record.recordType()) || (page!=null && page.compiled())) throw bad("来源必须是当前分组中已允许知识检索的原文章。");
        return record;
    }
    private WikiModels.PageRow requireTarget(long userId,long id,String type) {
        var page=wiki.page(userId,id);
        if (page==null || !page.compiled() || !page.recordType().equals(type) || !page.shared()) throw bad("目标必须是当前分组的可检索专题。");
        if (page.content().length()>12000) throw bad("现有专题超过12000字符，请先拆分专题。");
        return page;
    }
    private Task require(long userId,String id,boolean lock) {
        try { UUID.fromString(id); } catch (Exception invalid) { throw bad("任务编号无效。"); }
        var task=tasks.task(userId,id,lock);
        if (task==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"整理任务不存在或不属于当前用户。");
        return task;
    }
    private String instruction(Task task) {
        return "请使用 corner_wiki 的 get_organization_task 读取任务 "+task.taskId()+"。只处理该任务选定的来源，"
                +"使用 get_organization_source 分页读完每篇正文；如有targetId，使用get_organization_target读取现有专题。"
                +"将资料整合为1至3个专题页面，合并重复内容，区分历史与现状、结论与待验证事项，保留冲突，不编造事实。"
                +"重要结论用[来源ID](/knowledge?doc=ID)引用，每页sourceIds必须对应正文依据，覆盖任务全部来源。"
                +"更新已有专题时只回传一个完整页面，recordId与version必须匹配任务；新建时二者省略。"
                +"kind使用OVERVIEW/TOPIC/DECISION/STATUS，单页正文不超过12000字符。"
                +"用complete_organization_task回传pages（title、kind、content、sourceIds及可选recordId、version），"
                +"保存成功后报告返回的结果ID。不要调用服务器豆包整理，不修改原文章或新建分组。";
    }
    @PreDestroy public void stop() { workers.shutdownNow(); }
    private static ResponseStatusException bad(String reason) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,reason); }
    private static ResponseStatusException conflict(String reason) { return new ResponseStatusException(HttpStatus.CONFLICT,reason); }
}
