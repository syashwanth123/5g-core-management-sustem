package com.yashwanth.nfmgmt.alarm;

import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class AlarmService {
    public record Reading(String level,String text,Boolean fault){}
    private final AlarmRepository db;
    private final Set<String> pending=new HashSet<>();
    private String checked="",probe="";
    public AlarmService(AlarmRepository db){this.db=db;}
    public synchronized void sample(Map<String,Reading> readings,String testTime){
        var open=new HashMap<String,Alarm>();
        for(var a:db.findByResolvedIsNullOrderByOpenedDesc())open.put(a.code(),a);
        String now=Instant.now().toString();
        pending.retainAll(readings.keySet());
        for(var e:readings.entrySet()){
            var key=e.getKey();
            var r=e.getValue();
            var a=open.get(key);
            if(!Boolean.TRUE.equals(r.fault()))pending.remove(key);
            else if(a==null && !key.contains("/ping/") && pending.add(key))continue;
            var next=Alarm.observe(a,key,r.level(),r.text(),r.fault(),now);
            if(next!=null && next!=a)db.save(next);
        }
        checked=now;
        if(!testTime.isBlank())probe=testTime;
    }
    public synchronized boolean ack(String id){
        var a=db.findById(id).orElse(null);
        if(a==null||a.resolved()!=null)return false;
        if(a.acknowledged()==null)db.save(a.ack(Instant.now().toString()));
        return true;
    }
    public synchronized Map<String,Object> overview(){
        var rows=new ArrayList<>(db.findByResolvedIsNullOrderByOpenedDesc());
        rows.addAll(db.findTop200ByResolvedIsNotNullOrderByResolvedDesc());
        return Map.of("rows",rows,"checked",checked,"probe",probe);
    }
    public synchronized List<Alarm> all(){return db.findAll();}
}
