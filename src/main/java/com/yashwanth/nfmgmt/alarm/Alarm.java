package com.yashwanth.nfmgmt.alarm;

import java.util.UUID;

@org.springframework.data.mongodb.core.mapping.Document(collection="lab_alarms")
public record Alarm(String id, String code, String severity, String message,
                    String opened, String lastSeen, String acknowledged, String resolved) {
    public String state() {
        return resolved!=null ? "Resolved" : acknowledged!=null ? "Acknowledged" : "Active";
    }
    public Alarm ack(String now) {
        return acknowledged!=null || resolved!=null ? this :
            new Alarm(id,code,severity,message,opened,lastSeen,now,null);
    }
    public static Alarm observe(Alarm a,String key,String level,String text,Boolean fault,String now) {
        if (fault==null) return a;
        if (!fault) return a==null || a.resolved!=null ? a :
            new Alarm(a.id,a.code,a.severity,a.message,a.opened,a.lastSeen,a.acknowledged,now);
        if (a==null || a.resolved!=null)
            return new Alarm(UUID.randomUUID().toString(),key,level,text,now,now,null,null);
        return new Alarm(a.id,key,level,text,a.opened,now,a.acknowledged,null);
    }
    public static String quality(Double loss,Double ms) {
        if(loss==null || !Double.isFinite(loss) || loss<0 || loss>100)return null;
        if(loss==100)return "Unreachable";
        if(loss>20)return "Loss";
        if(ms==null || !Double.isFinite(ms) || ms<0)return null;
        return ms>100?"Latency":"OK";
    }
}
