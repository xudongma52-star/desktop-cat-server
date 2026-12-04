package com.desktopcat.server.fund;

import com.desktopcat.server.fund.FundModels.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("postgres")
public class FundService {
    private final FundDao dao;
    private final ObjectMapper mapper;
    public FundService(FundDao dao,ObjectMapper mapper) { this.dao=dao; this.mapper=mapper; }
    public static String code(String value) {
        if(value==null || !value.matches("[0-9]{6}")) throw error(HttpStatus.BAD_REQUEST,"基金代码必须为6位数字，保留前导零。");
        return value;
    }
    public List<WatchRow> list(long user) { return dao.watches(user,null); }
    @Transactional
    public List<WatchRow> add(long user,AddWatch request) {
        if(request==null) throw error(HttpStatus.BAD_REQUEST,"请填写基金代码。");
        String code=code(request.fundCode());
        var existing=dao.watches(user,code);
        if(existing.isEmpty() && list(user).size()>=50) throw error(HttpStatus.BAD_REQUEST,"最多关注50只基金，请先移除不再关注的基金。");
        String name=request.name()==null || request.name().isBlank()?code:request.name().trim();
        if(name.length()>120) throw error(HttpStatus.BAD_REQUEST,"基金名称不能超过120个字符。");
        dao.ensureDefinition(code,name); dao.addWatch(user,code);
        return list(user);
    }
    public void toggle(long user,String code,Boolean enabled) {
        if(enabled==null) throw error(HttpStatus.BAD_REQUEST,"请指定是否启用分析。");
        if(dao.toggle(user,code(code),enabled)==0) throw missing();
    }
    public void remove(long user,String code) { if(dao.remove(user,code(code))==0) throw missing(); }
    public Map<String,Object> context(long user,String code,LocalDate date) {
        var watches=dao.watches(user,code(code));
        if(watches.isEmpty()) throw missing();
        var result=new LinkedHashMap<String,Object>();
        result.put("fund",watches.getFirst());
        var row=dao.report(user,code,date);
        result.put("report",row==null?null:read(row));
        result.put("dates",dao.dates(user,code));
        return result;
    }
    @Transactional
    public Map<String,Object> publish(long user,String code,int expectedVersion,String requestId,JsonNode report) {
        code=code(code);
        if(expectedVersion<0) throw error(HttpStatus.BAD_REQUEST,"版本不能为负数。");
        if(requestId==null || !requestId.matches("[A-Za-z0-9_.:-]{1,100}")) throw error(HttpStatus.BAD_REQUEST,"requestId 必须为1至100位字母、数字或 . _ : -。");
        var validated=FundReportValidator.validate(report);
        if(dao.lockWatch(user,code)==null) throw missing();
        LocalDate date=LocalDate.parse(validated.path("reportDate").asText());
        var old=dao.report(user,code,date);
        // A retry must match both request identity and content, before considering its stale expected version.
        if(old!=null && old.requestId().equals(requestId)) {
            if(!parse(old.payload()).equals(validated)) throw error(HttpStatus.CONFLICT,"同一 requestId 的内容不同，请重新读取报告版本。");
            return read(old);
        }
        if((old==null?0:old.version())!=expectedVersion) throw conflict();
        String payload=validated.toString();
        int changed=old==null?dao.insertReport(user,code,date,requestId,payload)
                :dao.updateReport(user,code,date,expectedVersion,requestId,payload);
        if(changed==0) throw conflict();
        dao.checked(user,code,null);
        return read(dao.report(user,code,date));
    }
    public void failure(long user,String code,String message) {
        if(message==null || message.isBlank() || message.length()>1000) throw error(HttpStatus.BAD_REQUEST,"请提供不超过1000字符的真实失败原因。");
        if(dao.checked(user,code(code),message.trim())==0) throw missing();
    }
    private Map<String,Object> read(ReportRow row) {
        return Map.of("fundCode",row.fundCode(),"reportDate",row.reportDate(),"version",row.version(),
                "updatedAt",row.updatedAt(),"data",parse(row.payload()));
    }
    private JsonNode parse(String raw) {
        try { return mapper.readTree(raw); }
        catch(JsonProcessingException e) { throw new IllegalStateException("基金分析 JSON 读取失败："+e.getOriginalMessage(),e); }
    }
    private static ResponseStatusException missing() { return error(HttpStatus.NOT_FOUND,"当前账号未关注该基金。"); }
    private static ResponseStatusException conflict() { return error(HttpStatus.CONFLICT,"分析版本已变化，请重新读取后合并提交。"); }
    private static ResponseStatusException error(HttpStatus status,String message) { return new ResponseStatusException(status,message); }
}
