package com.yashwanth.nfmgmt.alarm;

import com.yashwanth.nfmgmt.controller.UeController;
import com.yashwanth.nfmgmt.service.*;
import java.util.*;
import org.bson.Document;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import static com.yashwanth.nfmgmt.alarm.AlarmService.Reading;

@Component
@EnableScheduling
public class AlarmScheduler {
    private final AlarmService alarms;
    private final MonitoringService metrics;
    private final Open5gsAdapter core;
    private final UeController ue;
    public AlarmScheduler(AlarmService alarms,MonitoringService metrics,Open5gsAdapter core,UeController ue){
        this.alarms=alarms;this.metrics=metrics;this.core=core;this.ue=ue;
    }
    static Double num(Object v){return v instanceof Number n && Double.isFinite(n.doubleValue())?n.doubleValue():null;}
    static Double metric(Map<String,Object> m,String nf,String key){
        return m.get(nf) instanceof Map<?,?> group?num(group.get(key)):null;
    }
    @Scheduled(initialDelay=30000,fixedDelay=15000)
    public void scan(){
        var checks=new LinkedHashMap<String,Reading>();
        for(String name:List.of("amf","smf","upf")){
            String status=core.getServiceStatus("open5gs-"+name+"d");
            String nf=name.toUpperCase(Locale.ROOT);
            checks.put(nf,new Reading("Critical",nf+" service stopped",
                "UNKNOWN".equals(status)?null:"STOPPED".equals(status)));
            checks.put(nf+"/status",new Reading("Warning",nf+" status unavailable","UNKNOWN".equals(status)));
        }
        var m=metrics.getMetrics();
        Double g=metric(m,"amf","gnbs"),a=metric(m,"amf","registeredSubscribers"),
            s=metric(m,"smf","activeSessions"),u=metric(m,"upf","activeSessions");
        checks.put("Metrics",new Reading("Warning","Core metrics incomplete",g==null||a==null||s==null||u==null));
        checks.put("gNB",new Reading("Critical","No connected gNB",g==null?null:g==0));
        checks.put("SMF/UPF",new Reading("Major","SMF and UPF session totals differ",s==null||u==null?null:!s.equals(u)));
        var d=Document.parse(ue.read().getBody());
        var rows=d.getList("rows",Document.class);
        boolean missing=rows==null||Boolean.TRUE.equals(d.get("truncated"));
        checks.put("Reader",new Reading("Warning","UE inventory unavailable or incomplete",missing));
        checks.put("Probe",new Reading("Warning","Optional internet test helper offline",
            d.get("helper") instanceof Boolean on?!on:null));
        String raw=ue.latestAlarmTest();
        var test=raw==null?new Document():Document.parse(raw);
        var tests=test.get("tests",Document.class);
        if(!missing){
            int reg=0,local=0;
            boolean known=true;
            for(var r:rows){
                if(r.get("rm")==null||num(r.get("count"))==null){known=false;break;}
                if("RM-REGISTERED".equals(r.get("rm")))reg++;
                local+=num(r.get("count")).intValue();
            }
            checks.put("Inventory",new Reading("Major","Local and core registration or session totals differ",
                !known||a==null||s==null||u==null?null:reg!=a||local!=s||local!=u));
            for(String id:List.of("001","002","003")){
                String key="UE "+id;
                var row=rows.stream().filter(r->id.equals(r.get("id"))).findFirst().orElse(null);
                checks.put(key+"/missing",new Reading("Major",key+" missing from simulator",row==null));
                if(row==null)continue;
                String rm=row.getString("rm"),state=row.getString("state");
                checks.put(key+"/registration",new Reading("Major",key+" deregistered",rm==null?null:!"RM-REGISTERED".equals(rm)));
                checks.put(key+"/session",new Reading("Major",key+" internet session inactive",state==null?null:!"PS-ACTIVE".equals(state)));
                checks.put(key+"/data",new Reading("Warning",key+" registration or PDU data incomplete",rm==null||state==null));
                if(tests==null)continue;
                var t=tests.get(id+"/"+row.get("sid"),Document.class);
                if(t==null||t.get("ip")==null||!t.get("ip").equals(row.get("ip")))continue;
                String quality=Alarm.quality(num(t.get("loss")),num(t.get("ms")));
                if(quality==null)continue;
                for(String type:List.of("Unreachable","Loss","Latency")){
                    String text=switch(type){
                        case "Unreachable" -> "no replies from 8.8.8.8";
                        case "Loss" -> "packet loss above 20%";
                        default -> "average RTT above 100 ms";
                    };
                    checks.put(key+"/ping/"+type,new Reading(type.equals("Latency")?"Minor":"Major",key+" "+text,
                        type.equals("Latency") ? (num(t.get("ms"))==null ? (Boolean)null : Boolean.valueOf(num(t.get("ms"))>100)) : Boolean.valueOf(type.equals(quality))));
                }
            }
        }
        alarms.sample(checks,tests==null?"":test.getString("time"));
        if(raw!=null)ue.consumeAlarmTest(raw);
    }
}
