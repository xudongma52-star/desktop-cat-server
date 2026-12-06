package com.desktopcat.server.fund;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Validates the evidence submitted by the research agent before publication. */
public final class FundReportValidator {
    private FundReportValidator() { }
    public static ObjectNode validate(JsonNode report) {
        if(!(report instanceof ObjectNode node)) throw bad("report 必须是结构化对象。");
        if(node.toString().length()>300000) throw bad("报告超过300000字符，请减少重复资料。");
        text(node,"fundName",120); text(node,"fundType",50); text(node,"summary",800); text(node,"coverage",250);
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
        LocalDate date=date(node,"reportDate");
        LocalDate holdingDate=date(node,"holdingsAsOf");
        LocalDate disclosed=date(node,"holdingsPublishedOn");
        if(date.isAfter(today) || holdingDate.isAfter(disclosed) || disclosed.isAfter(date)) throw bad("报告、持仓和披露日期顺序无效。");
        Instant cutoff;
        try { cutoff=Instant.parse(text(node,"dataCutoff",60)); }
        catch(DateTimeException e) { throw bad("dataCutoff 必须是包含时区的 ISO 时间，例如 2026-11-09T00:30:00Z。"); }
        if(cutoff.isAfter(Instant.now().plusSeconds(300)) || cutoff.atZone(ZoneId.of("Asia/Shanghai")).toLocalDate().isAfter(date)) throw bad("数据截止日期不能晚于报告日期或当前时间。");
        choice(node,"status",Set.of("COMPLETE","PARTIAL"));
        var sourceIds=new HashSet<String>();
        for(var source:array(node,"sources",1,80)) {
            String id=text(source,"id",80);
            if(!sourceIds.add(id)) throw bad("来源编号重复："+id);
            text(source,"title",250); text(source,"publisher",120);
            String link=text(source,"url",2500);
            try {
                URI uri=URI.create(link);
                if(!Set.of("https","http").contains(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null) throw new IllegalArgumentException();
            } catch(IllegalArgumentException e) { throw bad("来源链接必须是有效的 HTTP(S) 原文链接。"); }
            if(source.hasNonNull("publishedOn") && date(source,"publishedOn").isAfter(date)) throw bad("来源发布日期不能晚于报告日期。");
            if(source.hasNonNull("dataAsOf") && date(source,"dataAsOf").isAfter(date)) throw bad("来源数据日期不能晚于报告日期。");
        }
        var codes=new HashSet<String>();
        var positions=array(node,"holdings",0,200);
        for(var holding:positions) {
            String code=text(holding,"securityCode",40);
            if(!codes.add(code)) throw bad("持仓证券代码重复："+code);
            text(holding,"name",160);
            choice(holding,"market",Set.of("CN","HK","US","OTHER"));
            String relation=choice(holding,"relation",Set.of("DIRECT","INDIRECT","INDEX"));
            String scope=choice(holding,"weightScope",Set.of("FUND","TARGET_FUND","INDEX"));
            reference(holding,"sourceId",sourceIds,"持仓来源");
            if(holding.hasNonNull("weight")) {
                double weight=number(holding,"weight");
                if(weight<0 || weight>100) throw bad("持仓比例必须在0至100之间。");
            }
            if(relation.equals("INDIRECT")) {
                if(!holding.path("viaFundCode").isTextual() || holding.path("viaFundCode").asText().isBlank() || holding.path("viaFundCode").asText().length()>40 || !scope.equals("TARGET_FUND"))
                    throw bad("间接持仓必须提供 viaFundCode，且比例口径为 TARGET_FUND。");
            } else if(relation.equals("DIRECT") && !scope.equals("FUND")) throw bad("直接持仓比例口径必须为 FUND。");
            else if(relation.equals("INDEX") && !scope.equals("INDEX")) throw bad("指数关联比例口径必须为 INDEX。");
        }
        for(var holding:positions) if(holding.path("relation").asText().equals("INDIRECT")) {
            String parent=holding.path("viaFundCode").asText();
            boolean found=false;
            for(var target:positions) if(target.path("securityCode").asText().equals(parent) && target.path("relation").asText().equals("DIRECT")) found=true;
            if(!found) throw bad("间接持仓缺少已披露目标基金的直接持仓依据。");
        }
        var eventIds=new HashSet<String>();
        for(var event:array(node,"events",0,80)) {
            if(!eventIds.add(text(event,"id",80))) throw bad("事件编号重复。");
            text(event,"title",250); choice(event,"kind",Set.of("NEWS","EARNINGS","ANNOUNCEMENT"));
            choice(event,"attention",Set.of("IMPORTANT","WATCH","GENERAL"));
            if(date(event,"publishedOn").isAfter(date)) throw bad("事件发布日期不能晚于报告日期。");
            if(event.hasNonNull("eventOn")) date(event,"eventOn");
            for(var company:array(event,"companyCodes",1,30)) if(!company.isTextual() || !codes.contains(company.asText())) throw bad("事件关联公司不在已提供持仓中。");
            for(var source:array(event,"sourceIds",1,10)) if(!source.isTextual() || !sourceIds.contains(source.asText())) throw bad("事件引用了不存在的来源。");
            text(event,"facts",2500); text(event,"impact",1800); text(event,"uncertainty",1000);
            for(var metric:array(event,"metrics",0,15)) {
                text(metric,"label",80); number(metric,"value"); text(metric,"unit",40); text(metric,"period",80); text(metric,"basis",80);
                if(metric.hasNonNull("previousValue")) number(metric,"previousValue");
            }
        }
        strings(node,"observations",0,10,500); strings(node,"limitations",1,10,500);
        if(node.hasNonNull("navCurrency")) text(node,"navCurrency",20);
        var nav=array(node,"navHistory",0,1500);
        if(!nav.isEmpty()) reference(node,"navSourceId",sourceIds,"净值来源");
        LocalDate previous=null;
        int adjusted=0;
        for(var point:nav) {
            LocalDate pointDate=date(point,"date");
            if(pointDate.isAfter(date) || previous!=null && !pointDate.isAfter(previous)) throw bad("净值日期必须递增、不能重复或晚于报告日期。");
            if(number(point,"nav")<=0) throw bad("净值必须大于零。");
            if(point.hasNonNull("dailyChangePct") && number(point,"dailyChangePct") < -100) throw bad("日涨跌幅不能小于-100%。");
            if(point.hasNonNull("returnIndex")) {
                if(number(point,"returnIndex")<=0) throw bad("复权收益指数必须大于零。");
                adjusted++;
            }
            previous=pointDate;
        }
        if(adjusted>0) {
            if(adjusted!=nav.size()) throw bad("复权收益指数必须覆盖全部净值日期，不能混用复权与未复权序列。");
            reference(node,"returnSourceId",sourceIds,"复权收益来源 returnSourceId");
        }
        return node.deepCopy();
    }
    private static JsonNode array(JsonNode node,String key,int min,int max) {
        JsonNode value=node.path(key);
        if(!value.isArray() || value.size()<min || value.size()>max) throw bad(key+" 必须为 "+min+" 至 "+max+" 项的数组。");
        return value;
    }
    private static String text(JsonNode node,String key,int max) {
        JsonNode value=node.path(key);
        if(!value.isTextual() || value.asText().isBlank() || value.asText().length()>max) throw bad(key+" 必须为非空文本，最多 "+max+" 字符。");
        return value.asText();
    }
    private static LocalDate date(JsonNode node,String key) {
        try { return LocalDate.parse(text(node,key,10)); }
        catch(DateTimeException e) { throw bad(key+" 日期格式必须为 YYYY-MM-DD。"); }
    }
    private static String choice(JsonNode node,String key,Set<String> values) {
        String value=text(node,key,50);
        if(!values.contains(value)) throw bad(key+" 取值必须为 "+values);
        return value;
    }
    private static double number(JsonNode node,String key) {
        JsonNode value=node.path(key);
        if(!value.isNumber() || !Double.isFinite(value.asDouble())) throw bad(key+" 必须为有限数值。");
        return value.asDouble();
    }
    private static void reference(JsonNode node,String key,Set<String> ids,String label) {
        if(!ids.contains(text(node,key,80))) throw bad(label+"编号不存在。");
    }
    private static void strings(JsonNode node,String key,int min,int max,int length) {
        for(var value:array(node,key,min,max)) if(!value.isTextual() || value.asText().isBlank() || value.asText().length()>length) throw bad(key+" 各项必须为非空文本，最多 "+length+" 字符。");
    }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
}
