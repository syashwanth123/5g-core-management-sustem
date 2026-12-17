package com.yashwanth.nfmgmt.controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

@RestController
public class LiveController {
    private final AtomicBoolean busy=new AtomicBoolean();
    private static final String CLIENT="""
        import socket,sys,json
        with socket.socket(socket.AF_UNIX) as s:
            s.settimeout(450)
            s.connect(sys.argv[1])
            s.sendall(sys.argv[2].encode())
            d=json.loads(s.makefile('rb').read(4096))
            print(d.get('message') or d.get('error') or 'Unknown response')
            sys.exit(2 if 'error' in d else 0)
        """;
    @PostMapping(value="/api/live-amf/{mode:check|apply}/{port:38412|38413}",headers="X-Live-UI=1")
    public ResponseEntity<String> live(@PathVariable("mode") String mode,@PathVariable("port") String port,
            jakarta.servlet.http.HttpServletRequest req){
        String host=req.getHeader("Host");
        if(!("localhost:8080".equals(host)||"127.0.0.1:8080".equals(host))||
           !("http://"+host).equals(req.getHeader("Origin")))return ResponseEntity.status(403).body("Local dashboard required");
        if(!busy.compareAndSet(false,true))return ResponseEntity.status(409).body("Live operation in progress");
        Process p=null;
        try{
            var sock=Path.of(System.getProperty("user.home"),"5g-mgmt",".ue-recovery.sock");
            p=new ProcessBuilder("/usr/bin/python3","-I","-c",CLIENT,sock.toString(),"live-"+mode+"-"+port).start();
            if(p.waitFor(460,TimeUnit.SECONDS)){
                var msg=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
                if(!msg.isEmpty())return ResponseEntity.status(p.exitValue()==0?200:409).body(msg);
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(java.io.IOException ignored){}
        finally{if(p!=null&&p.isAlive())p.destroyForcibly();busy.set(false);}
        return ResponseEntity.status(503).body("Outcome unknown. Check launcher before retrying.");
    }
}
