package com.yashwanth.nfmgmt.controller;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/monitoring/ues")
public class UeController {
    private long nextProbe;
    private long nextRead;
    private String cached;

    @GetMapping(produces="application/json")
    public synchronized ResponseEntity<String> read() {
        if (cached != null && System.nanoTime() < nextRead) return response(200,cached);
        return run("read");
    }

    @PostMapping(value="/probe", headers="X-UE-UI=1", produces="application/json")
    public synchronized ResponseEntity<String> probe() {
        long now=System.nanoTime();
        if (now < nextProbe) return response(429,"{\"error\":\"Wait 15 seconds before testing again.\"}");
        nextProbe=now+TimeUnit.SECONDS.toNanos(15);
        cached=null;
        var result=run("probe");
        String data=result.getBody();
        if(data!=null && data.contains("\"tests\"")) pendingTest.set(data);
        return result;
    }

    private final java.util.concurrent.atomic.AtomicBoolean working = new java.util.concurrent.atomic.AtomicBoolean();
    @PostMapping(value="/{mode:restart|recover}/{id:00[123]}", headers="X-UE-UI=1", produces="application/json")
    public ResponseEntity<String> control(@PathVariable("mode") String mode,
            @PathVariable("id") String id, jakarta.servlet.http.HttpServletRequest req) {
        String host=req.getHeader("Host");
        if (!("127.0.0.1:8080".equals(host)||"localhost:8080".equals(host))
            || !("http://"+host).equals(req.getHeader("Origin"))
            || !java.util.Set.of("127.0.0.1","::1","0:0:0:0:0:0:0:1").contains(req.getRemoteAddr()))
            return response(403,"{\"error\":\"Use the local dashboard on port 8080.\"}");
        if(!working.compareAndSet(false,true))return response(409,"{\"error\":\"Recovery busy.\"}");
        try {return run(mode+"-"+id);}
        finally {synchronized(this){cached=null;} working.set(false);}
    }

    private ResponseEntity<String> response(int code,String body) {
        return ResponseEntity.status(code).header("Content-Type","application/json")
            .header("Cache-Control","no-store").body(body);
    }

    private ResponseEntity<String> run(String action) {
        Process p=null;
        try {
            var script=Path.of(System.getProperty("user.home"),"5g-mgmt","ue-reader.py");
            var builder=new ProcessBuilder("/usr/bin/python3","-I",script.toString(),action);
            builder.environment().clear();
            builder.environment().put("PATH","/usr/bin:/bin");
            builder.redirectError(ProcessBuilder.Redirect.INHERIT);
            p=builder.start();
            if (p.waitFor(action.contains("-") ? 90 : 17,TimeUnit.SECONDS) && p.exitValue()==0) {
                String body=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
                if (action.equals("read")) {
                    cached=body;
                    nextRead=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
                }
                return response(200,body);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (java.io.IOException ex) {
            System.err.println("UE monitor: "+ex.getMessage());
        } finally {
            if (p!=null && p.isAlive()) p.destroyForcibly();
        }
        return response(503,"{\"error\":\"UE reader unavailable. Check the Spring Boot terminal.\"}");
    }

    private final java.util.concurrent.atomic.AtomicReference<String> pendingTest =
        new java.util.concurrent.atomic.AtomicReference<>();
    public String latestAlarmTest(){return pendingTest.get();}
    public void consumeAlarmTest(String raw){pendingTest.compareAndSet(raw,null);}
}
