package com.yashwanth.nfmgmt.alarm;

import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/alarms")
public class AlarmController {
    private final AlarmService alarms;
    public AlarmController(AlarmService alarms){this.alarms=alarms;}

    @GetMapping
    public ResponseEntity<Map<String,Object>> list(){
        return ResponseEntity.ok().header("Cache-Control","no-store").body(alarms.overview());
    }

    @PostMapping(value="/{id}/ack",headers="X-Alarm-UI=1")
    public ResponseEntity<Void> acknowledge(@PathVariable("id") UUID id,HttpServletRequest req){
        String host=req.getHeader("Host");
        if(!("localhost:8080".equals(host)||"127.0.0.1:8080".equals(host)) ||
           !("http://"+host).equals(req.getHeader("Origin")) ||
           !Set.of("127.0.0.1","::1","0:0:0:0:0:0:0:1").contains(req.getRemoteAddr()))
            return ResponseEntity.status(403).build();
        return ResponseEntity.status(alarms.ack(id.toString())?204:409).build();
    }

    @GetMapping(value="/export.csv",produces="text/csv")
    public ResponseEntity<String> export(){
        var out=new StringBuilder("ID,Source,Severity,Condition,State,Opened UTC,Last seen UTC,Acknowledged UTC,Resolved UTC\r\n");
        for(var a:alarms.all()){
            var cells=new StringJoiner(",");
            for(String v:new String[]{a.id(),a.code(),a.severity(),a.message(),a.state(),a.opened(),a.lastSeen(),a.acknowledged(),a.resolved()}){
                String t=Objects.toString(v,"");
                if(t.matches("^[=+@-].*"))t="'"+t;
                cells.add("\""+t.replace("\"","\"\"")+"\"");
            }
            out.append(cells).append("\r\n");
        }
        return ResponseEntity.ok().header("Cache-Control","no-store")
            .header("Content-Disposition","attachment; filename=5g-alarms.csv").body(out.toString());
    }
}
